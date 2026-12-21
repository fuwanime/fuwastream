import type { FastifyInstance, FastifyRequest } from "fastify";
import { z } from "zod";
import { pool } from "../db/pool.js";
import { requireAuth } from "../lib/authMiddleware.js";
import { createRateLimiter } from "../lib/rateLimit.js";
import { usernameNextChangeAt } from "../lib/username.js";
import {
  generateRecoveryCode,
  generateRefreshToken,
  hashPassword,
  hashToken,
  normalizeRecoveryCode,
  signAccessToken,
  verifyPassword,
} from "../lib/crypto.js";

const REFRESH_TTL_DAYS = 30;

function extractIdentifier(request: FastifyRequest): string | null {
  const body = request.body as { identifier?: unknown } | undefined;
  if (typeof body?.identifier === "string" && body.identifier.trim().length > 0) {
    return `id:${body.identifier.trim().toLowerCase()}`;
  }
  return null;
}

const usernameSchema = z
  .string()
  .trim()
  .min(3)
  .max(32)
  .regex(/^[a-zA-Z0-9_.-]+$/);

const registerSchema = z.object({
  username: usernameSchema,
  email: z.union([z.string().trim().email().max(255), z.literal("")]).optional().nullable(),
  password: z.string().min(8).max(128),
  deviceName: z.string().trim().min(1).max(80).optional(),
});

const changeUsernameSchema = z.object({
  username: usernameSchema,
});

interface UserRow {
  id: string;
  username: string;
  email: string | null;
  created_at: Date;
  username_changed_at: Date | null;
}

function userJson(u: UserRow) {
  return {
    id: u.id,
    username: u.username,
    email: u.email,
    createdAt: u.created_at.getTime(),
    usernameNextChangeAt: usernameNextChangeAt(u.username_changed_at),
  };
}

const loginSchema = z.object({
  identifier: z.string().trim().min(1).max(255),
  password: z.string().min(1).max(128),
  deviceName: z.string().trim().min(1).max(80).optional(),
});

const refreshSchema = z.object({
  refreshToken: z.string().min(16),
});

const changePasswordSchema = z.object({
  currentPassword: z.string().min(1).max(128),
  newPassword: z.string().min(8).max(128),
});

const passwordConfirmSchema = z.object({
  password: z.string().min(1).max(128),
});

const resetPasswordSchema = z.object({
  identifier: z.string().trim().min(1).max(255),
  recoveryCode: z.string().trim().min(16).max(64),
  newPassword: z.string().min(8).max(128),
});

async function createSession(userId: string, deviceName: string) {
  const refreshToken = generateRefreshToken();
  const tokenHash = hashToken(refreshToken);
  const expiresAt = new Date(Date.now() + REFRESH_TTL_DAYS * 86_400_000);

  const { rows } = await pool.query<{ id: string }>(
    `INSERT INTO user_sessions (user_id, token_hash, device_name, expires_at)
     VALUES ($1, $2, $3, $4)
     RETURNING id`,
    [userId, tokenHash, deviceName, expiresAt]
  );

  const sessionId = rows[0].id;
  const accessToken = await signAccessToken(userId, sessionId);
  return { sessionId, accessToken, refreshToken };
}

async function upsertRecoveryCode(userId: string): Promise<string> {
  const code = generateRecoveryCode();
  const codeHash = await hashPassword(normalizeRecoveryCode(code));
  await pool.query(
    `INSERT INTO user_recovery_codes (user_id, code_hash, created_at)
     VALUES ($1, $2, now())
     ON CONFLICT (user_id) DO UPDATE SET code_hash = EXCLUDED.code_hash, created_at = now()`,
    [userId, codeHash]
  );
  return code;
}

export async function authRoutes(app: FastifyInstance): Promise<void> {
  const authRateLimit = createRateLimiter(15, 60_000);
  const loginIdentifierLimit = createRateLimiter(10, 60_000, extractIdentifier);
  const resetIpLimit = createRateLimiter(5, 15 * 60_000);
  const resetIdentifierLimit = createRateLimiter(5, 15 * 60_000, extractIdentifier);
  // Rename attempts get their own bucket: the 7-day cooldown is the real guard, this only stops loops.
  const usernameChangeLimit = createRateLimiter(30, 60_000);

  app.post("/api/v1/auth/register", { preHandler: authRateLimit }, async (request, reply) => {
    const parsed = registerSchema.safeParse(request.body);
    if (!parsed.success) {
      return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
    }

    const { username, email, password, deviceName } = parsed.data;
    const normalizedEmail = email && email.length > 0 ? email.toLowerCase() : null;
    const passwordHash = await hashPassword(password);

    try {
      const { rows } = await pool.query<UserRow>(
        `INSERT INTO users (username, email, password_hash)
         VALUES ($1, $2, $3)
         RETURNING id, username, email, created_at, username_changed_at`,
        [username, normalizedEmail, passwordHash]
      );
      const user = rows[0];
      const [tokens, recoveryCode] = await Promise.all([
        createSession(user.id, deviceName ?? "Android"),
        upsertRecoveryCode(user.id),
      ]);
      return reply.code(201).send({
        user: userJson(user),
        accessToken: tokens.accessToken,
        refreshToken: tokens.refreshToken,
        recoveryCode,
      });
    } catch (err: unknown) {
      const pgErr = err as { code?: string };
      if (pgErr.code === "23505") {
        return reply.code(409).send({ error: "conflict", message: "Username or email already exists" });
      }
      throw err;
    }
  });

  app.post(
    "/api/v1/auth/login",
    { preHandler: [authRateLimit, loginIdentifierLimit] },
    async (request, reply) => {
      const parsed = loginSchema.safeParse(request.body);
      if (!parsed.success) {
        return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
      }

      const { identifier, password, deviceName } = parsed.data;
      const normalized = identifier.toLowerCase();

      const { rows } = await pool.query<{
        id: string;
        username: string;
        email: string | null;
        password_hash: string | null;
        created_at: Date;
        username_changed_at: Date | null;
      }>(
        `SELECT id, username, email, password_hash, created_at, username_changed_at
         FROM users
         WHERE (email IS NOT NULL AND LOWER(email) = $1) OR LOWER(username) = $1
         LIMIT 1`,
        [normalized]
      );

      const user = rows[0];
      if (!user || !user.password_hash || !(await verifyPassword(password, user.password_hash))) {
        return reply.code(401).send({ error: "invalid_credentials", message: "Invalid credentials" });
      }

      const tokens = await createSession(user.id, deviceName ?? "Android");
      return {
        user: userJson(user),
        accessToken: tokens.accessToken,
        refreshToken: tokens.refreshToken,
      };
    }
  );

  app.post("/api/v1/auth/refresh", { preHandler: authRateLimit }, async (request, reply) => {
    const parsed = refreshSchema.safeParse(request.body);
    if (!parsed.success) {
      return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
    }

    const oldHash = hashToken(parsed.data.refreshToken);
    const newRefreshToken = generateRefreshToken();
    const newHash = hashToken(newRefreshToken);
    const newExpires = new Date(Date.now() + REFRESH_TTL_DAYS * 86_400_000);

    const { rows } = await pool.query<{ id: string; user_id: string }>(
      `UPDATE user_sessions
       SET token_hash = $1, last_active_at = now(), expires_at = $2
       WHERE token_hash = $3 AND revoked_at IS NULL AND expires_at > now()
       RETURNING id, user_id`,
      [newHash, newExpires, oldHash]
    );

    if (rows.length === 0) {
      return reply.code(401).send({ error: "invalid_refresh_token", message: "Refresh token expired or revoked" });
    }

    const session = rows[0];
    const accessToken = await signAccessToken(session.user_id, session.id);
    return { accessToken, refreshToken: newRefreshToken };
  });

  app.post("/api/v1/auth/logout", async (request, reply) => {
    const parsed = refreshSchema.safeParse(request.body);
    if (!parsed.success) {
      return reply.code(400).send({ error: "validation_error" });
    }
    const tokenHash = hashToken(parsed.data.refreshToken);
    await pool.query(
      `UPDATE user_sessions SET revoked_at = now() WHERE token_hash = $1 AND revoked_at IS NULL`,
      [tokenHash]
    );
    return { ok: true };
  });

  app.get("/api/v1/auth/me", { preHandler: requireAuth }, async (request, reply) => {
    const { rows } = await pool.query<UserRow>(
      `SELECT id, username, email, created_at, username_changed_at FROM users WHERE id = $1`,
      [request.auth!.userId]
    );
    if (rows.length === 0) {
      return reply.code(404).send({ error: "not_found" });
    }
    return userJson(rows[0]);
  });

  // Renames are allowed once every USERNAME_COOLDOWN_DAYS to stop display-name spam.
  // POST like the other auth endpoints: the edge proxy only passes GET/POST/DELETE.
  app.post("/api/v1/auth/username", { preHandler: [usernameChangeLimit, requireAuth] }, async (request, reply) => {
    const parsed = changeUsernameSchema.safeParse(request.body);
    if (!parsed.success) {
      return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
    }
    const wanted = parsed.data.username;
    const client = await pool.connect();
    try {
      await client.query("BEGIN");
      const { rows } = await client.query<UserRow>(
        `SELECT id, username, email, created_at, username_changed_at FROM users WHERE id = $1 FOR UPDATE`,
        [request.auth!.userId]
      );
      const current = rows[0];
      if (!current) {
        await client.query("ROLLBACK");
        return reply.code(404).send({ error: "not_found" });
      }
      if (current.username === wanted) {
        await client.query("ROLLBACK");
        return reply.code(400).send({ error: "username_unchanged", message: "That is already your username" });
      }
      const nextChangeAt = usernameNextChangeAt(current.username_changed_at);
      if (nextChangeAt !== null && Date.now() < nextChangeAt) {
        await client.query("ROLLBACK");
        return reply.code(429).send({
          error: "username_cooldown",
          nextChangeAt,
          retryAfterSeconds: Math.ceil((nextChangeAt - Date.now()) / 1000),
          message: "Username can only be changed once every 7 days",
        });
      }
      const taken = await client.query(`SELECT 1 FROM users WHERE LOWER(username) = LOWER($1) AND id <> $2`, [
        wanted,
        current.id,
      ]);
      if ((taken.rowCount ?? 0) > 0) {
        await client.query("ROLLBACK");
        return reply.code(409).send({ error: "username_taken", message: "Username already taken" });
      }
      try {
        const updated = await client.query<UserRow>(
          `UPDATE users SET username = $1, username_changed_at = now() WHERE id = $2
           RETURNING id, username, email, created_at, username_changed_at`,
          [wanted, current.id]
        );
        await client.query("COMMIT");
        return { user: userJson(updated.rows[0]) };
      } catch (err: unknown) {
        await client.query("ROLLBACK");
        const pgErr = err as { code?: string };
        if (pgErr.code === "23505") {
          return reply.code(409).send({ error: "username_taken", message: "Username already taken" });
        }
        throw err;
      }
    } catch (err) {
      await client.query("ROLLBACK").catch(() => {});
      throw err;
    } finally {
      client.release();
    }
  });

  app.get("/api/v1/auth/sessions", { preHandler: requireAuth }, async (request) => {
    const { rows } = await pool.query<{
      id: string;
      device_name: string;
      last_active_at: Date;
      created_at: Date;
    }>(
      `SELECT id, device_name, last_active_at, created_at
       FROM user_sessions
       WHERE user_id = $1 AND revoked_at IS NULL AND expires_at > now()
       ORDER BY last_active_at DESC`,
      [request.auth!.userId]
    );
    return {
      sessions: rows.map((r) => ({
        id: r.id,
        deviceName: r.device_name,
        lastActiveAt: r.last_active_at.getTime(),
        createdAt: r.created_at.getTime(),
        current: r.id === request.auth!.sessionId,
      })),
    };
  });

  app.delete("/api/v1/auth/sessions/:id", { preHandler: requireAuth }, async (request, reply) => {
    const { id } = request.params as { id: string };
    const res = await pool.query(
      `UPDATE user_sessions SET revoked_at = now() WHERE id = $1 AND user_id = $2 AND revoked_at IS NULL`,
      [id, request.auth!.userId]
    );
    if (res.rowCount === 0) {
      return reply.code(404).send({ error: "not_found" });
    }
    return { ok: true };
  });

  app.post(
    "/api/v1/auth/change-password",
    { preHandler: [authRateLimit, requireAuth] },
    async (request, reply) => {
      const parsed = changePasswordSchema.safeParse(request.body);
      if (!parsed.success) {
        return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
      }
      const { currentPassword, newPassword } = parsed.data;
      const { rows } = await pool.query<{ password_hash: string | null }>(
        `SELECT password_hash FROM users WHERE id = $1`,
        [request.auth!.userId]
      );
      if (rows.length === 0 || !rows[0].password_hash || !(await verifyPassword(currentPassword, rows[0].password_hash))) {
        return reply.code(401).send({ error: "invalid_credentials", message: "Current password is incorrect" });
      }

      const newHash = await hashPassword(newPassword);
      await pool.query(`UPDATE users SET password_hash = $1 WHERE id = $2`, [newHash, request.auth!.userId]);
      // Revoke all other devices; keep the current session active.
      await pool.query(
        `UPDATE user_sessions SET revoked_at = now()
         WHERE user_id = $1 AND id <> $2 AND revoked_at IS NULL`,
        [request.auth!.userId, request.auth!.sessionId]
      );
      return { ok: true };
    }
  );

  app.post(
    "/api/v1/auth/recovery-code/regenerate",
    { preHandler: [authRateLimit, requireAuth] },
    async (request, reply) => {
      const parsed = passwordConfirmSchema.safeParse(request.body);
      if (!parsed.success) {
        return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
      }
      const { rows } = await pool.query<{ password_hash: string | null }>(
        `SELECT password_hash FROM users WHERE id = $1`,
        [request.auth!.userId]
      );
      if (rows.length === 0 || !rows[0].password_hash || !(await verifyPassword(parsed.data.password, rows[0].password_hash))) {
        return reply.code(401).send({ error: "invalid_credentials", message: "Password is incorrect" });
      }
      const recoveryCode = await upsertRecoveryCode(request.auth!.userId);
      return { recoveryCode };
    }
  );

  app.post(
    "/api/v1/auth/reset-password",
    { preHandler: [resetIpLimit, resetIdentifierLimit] },
    async (request, reply) => {
      const parsed = resetPasswordSchema.safeParse(request.body);
      if (!parsed.success) {
        return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
      }
      const { identifier, recoveryCode, newPassword } = parsed.data;
      const normalizedId = identifier.toLowerCase();
      const normalizedCode = normalizeRecoveryCode(recoveryCode);

      const { rows } = await pool.query<{ id: string; code_hash: string | null }>(
        `SELECT u.id, rc.code_hash
         FROM users u
         LEFT JOIN user_recovery_codes rc ON rc.user_id = u.id
         WHERE (u.email IS NOT NULL AND LOWER(u.email) = $1) OR LOWER(u.username) = $1
         LIMIT 1`,
        [normalizedId]
      );

      const user = rows[0];
      if (!user || !user.code_hash || !(await verifyPassword(normalizedCode, user.code_hash))) {
        return reply.code(401).send({ error: "invalid_recovery_code", message: "Invalid identifier or recovery code" });
      }

      const newPasswordHash = await hashPassword(newPassword);
      const nextRecoveryCode = generateRecoveryCode();
      const nextCodeHash = await hashPassword(normalizeRecoveryCode(nextRecoveryCode));

      const client = await pool.connect();
      try {
        await client.query("BEGIN");
        await client.query(`UPDATE users SET password_hash = $1 WHERE id = $2`, [newPasswordHash, user.id]);
        await client.query(
          `UPDATE user_sessions SET revoked_at = now() WHERE user_id = $1 AND revoked_at IS NULL`,
          [user.id]
        );
        await client.query(
          `UPDATE user_recovery_codes SET code_hash = $1, created_at = now() WHERE user_id = $2`,
          [nextCodeHash, user.id]
        );
        await client.query("COMMIT");
      } catch (err) {
        await client.query("ROLLBACK");
        throw err;
      } finally {
        client.release();
      }

      return { ok: true, recoveryCode: nextRecoveryCode };
    }
  );

  app.delete(
    "/api/v1/auth/account",
    { preHandler: [authRateLimit, requireAuth] },
    async (request, reply) => {
      const parsed = passwordConfirmSchema.safeParse(request.body);
      if (!parsed.success) {
        return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
      }
      const { rows } = await pool.query<{ password_hash: string | null }>(
        `SELECT password_hash FROM users WHERE id = $1`,
        [request.auth!.userId]
      );
      if (rows.length === 0 || !rows[0].password_hash || !(await verifyPassword(parsed.data.password, rows[0].password_hash))) {
        return reply.code(401).send({ error: "invalid_credentials", message: "Password is incorrect" });
      }
      await pool.query(`DELETE FROM users WHERE id = $1`, [request.auth!.userId]);
      return { ok: true };
    }
  );
}
