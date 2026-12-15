import type { FastifyInstance } from "fastify";
import { z } from "zod";
import { pool } from "../db/pool.js";
import { requireAuth } from "../lib/authMiddleware.js";
import { createRateLimiter } from "../lib/rateLimit.js";
import {
  generateRefreshToken,
  hashPassword,
  hashToken,
  signAccessToken,
  verifyPassword,
} from "../lib/crypto.js";

const REFRESH_TTL_DAYS = 30;
const authRateLimit = createRateLimiter(15, 60_000);

const registerSchema = z.object({
  username: z
    .string()
    .trim()
    .min(3)
    .max(32)
    .regex(/^[a-zA-Z0-9_.-]+$/),
  email: z.string().trim().email().max(255),
  password: z.string().min(8).max(128),
  deviceName: z.string().trim().min(1).max(80).optional(),
});

const loginSchema = z.object({
  identifier: z.string().trim().min(1).max(255),
  password: z.string().min(1).max(128),
  deviceName: z.string().trim().min(1).max(80).optional(),
});

const refreshSchema = z.object({
  refreshToken: z.string().min(16),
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

export async function authRoutes(app: FastifyInstance): Promise<void> {
  app.post("/api/v1/auth/register", { preHandler: authRateLimit }, async (request, reply) => {
    const parsed = registerSchema.safeParse(request.body);
    if (!parsed.success) {
      return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
    }

    const { username, email, password, deviceName } = parsed.data;
    const normalizedEmail = email.toLowerCase();
    const passwordHash = await hashPassword(password);

    try {
      const { rows } = await pool.query<{ id: string; username: string; email: string; created_at: Date }>(
        `INSERT INTO users (username, email, password_hash)
         VALUES ($1, $2, $3)
         RETURNING id, username, email, created_at`,
        [username, normalizedEmail, passwordHash]
      );
      const user = rows[0];
      const tokens = await createSession(user.id, deviceName ?? "Android");
      return reply.code(201).send({
        user: {
          id: user.id,
          username: user.username,
          email: user.email,
          createdAt: user.created_at.getTime(),
        },
        accessToken: tokens.accessToken,
        refreshToken: tokens.refreshToken,
      });
    } catch (err: unknown) {
      const pgErr = err as { code?: string };
      if (pgErr.code === "23505") {
        return reply.code(409).send({ error: "conflict", message: "Username or email already exists" });
      }
      throw err;
    }
  });

  app.post("/api/v1/auth/login", { preHandler: authRateLimit }, async (request, reply) => {
    const parsed = loginSchema.safeParse(request.body);
    if (!parsed.success) {
      return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
    }

    const { identifier, password, deviceName } = parsed.data;
    const normalized = identifier.toLowerCase();

    const { rows } = await pool.query<{
      id: string;
      username: string;
      email: string;
      password_hash: string;
      created_at: Date;
    }>(
      `SELECT id, username, email, password_hash, created_at
       FROM users
       WHERE LOWER(email) = $1 OR LOWER(username) = $1
       LIMIT 1`,
      [normalized]
    );

    const user = rows[0];
    if (!user || !(await verifyPassword(password, user.password_hash))) {
      return reply.code(401).send({ error: "invalid_credentials", message: "Invalid credentials" });
    }

    const tokens = await createSession(user.id, deviceName ?? "Android");
    return {
      user: {
        id: user.id,
        username: user.username,
        email: user.email,
        createdAt: user.created_at.getTime(),
      },
      accessToken: tokens.accessToken,
      refreshToken: tokens.refreshToken,
    };
  });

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
    const { rows } = await pool.query<{ id: string; username: string; email: string; created_at: Date }>(
      `SELECT id, username, email, created_at FROM users WHERE id = $1`,
      [request.auth!.userId]
    );
    if (rows.length === 0) {
      return reply.code(404).send({ error: "not_found" });
    }
    const u = rows[0];
    return {
      id: u.id,
      username: u.username,
      email: u.email,
      createdAt: u.created_at.getTime(),
    };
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

  app.delete("/api/v1/auth/account", { preHandler: requireAuth }, async (request) => {
    await pool.query(`DELETE FROM users WHERE id = $1`, [request.auth!.userId]);
    return { ok: true };
  });
}

