import crypto from "node:crypto";
import type { FastifyInstance } from "fastify";
import { z } from "zod";
import { pool } from "../db/pool.js";
import { signAccessToken, generateRefreshToken, hashToken } from "../lib/crypto.js";
import { createRateLimiter } from "../lib/rateLimit.js";
import { usernameNextChangeAt } from "../lib/username.js";
import { isAdminEmail, isAdminUser } from "../services/community/moderation.js";

const REFRESH_TTL_DAYS = 30;
const STATE_TTL_MS = 10 * 60_000;
const EXCHANGE_TTL_MS = 3 * 60_000;
const MAX_PENDING = 2000;

interface PendingState {
  platform: "android" | "desktop" | "web";
  port?: number;
  deviceName: string;
  expiresAt: number;
  /** Web flow only: admin login restricts the callback to ADMIN_EMAILS and redirects to /admin. */
  adminOnly?: boolean;
}

interface PendingExchange {
  userId: string;
  deviceName: string;
  expiresAt: number;
  adminOnly?: boolean;
}

const pendingStates = new Map<string, PendingState>();
const exchangeCodes = new Map<string, PendingExchange>();

function pruneExpired<T extends { expiresAt: number }>(map: Map<string, T>) {
  const now = Date.now();
  for (const [k, v] of map) {
    if (v.expiresAt <= now) map.delete(k);
  }
  while (map.size >= MAX_PENDING) {
    const first = map.keys().next().value;
    if (first === undefined) break;
    map.delete(first);
  }
}

function googleConfig() {
  const clientId = process.env.GOOGLE_CLIENT_ID?.trim() ?? "";
  const clientSecret = process.env.GOOGLE_CLIENT_SECRET?.trim() ?? "";
  const redirectUri =
    process.env.GOOGLE_REDIRECT_URI?.trim() || "https://api.fuwanime.cyou/api/v1/auth/google/callback";
  if (!clientId || !clientSecret) return null;
  return { clientId, clientSecret, redirectUri };
}

function sanitizeUsernameBase(raw: string): string {
  const cleaned = raw
    .toLowerCase()
    .replace(/[^a-z0-9_.-]+/g, "_")
    .replace(/^[_.-]+|[_.-]+$/g, "")
    .slice(0, 22);
  return cleaned.length >= 3 ? cleaned : "fuwa_user";
}

async function createOrLinkGoogleUser(sub: string, email: string | null, emailVerified: boolean, displayName: string) {
  const existingSub = await pool.query<{
    id: string;
    username: string;
    email: string | null;
    created_at: Date;
    username_changed_at: Date | null;
  }>(`SELECT id, username, email, created_at, username_changed_at FROM users WHERE google_sub = $1 LIMIT 1`, [sub]);
  if (existingSub.rows[0]) return existingSub.rows[0];

  const normalizedEmail = email && email.trim().length > 0 ? email.trim().toLowerCase() : null;
  if (normalizedEmail && emailVerified) {
    const existingEmail = await pool.query<{
      id: string;
      username: string;
      email: string | null;
      created_at: Date;
      username_changed_at: Date | null;
    }>(`SELECT id, username, email, created_at, username_changed_at FROM users WHERE email IS NOT NULL AND LOWER(email) = $1 LIMIT 1`, [
      normalizedEmail,
    ]);
    if (existingEmail.rows[0]) {
      await pool.query(`UPDATE users SET google_sub = $1 WHERE id = $2`, [sub, existingEmail.rows[0].id]);
      return existingEmail.rows[0];
    }
  }

  const base = sanitizeUsernameBase(displayName || normalizedEmail?.split("@")[0] || "fuwa");
  for (let attempt = 0; attempt < 8; attempt++) {
    const candidate =
      attempt === 0 ? base : `${base.slice(0, 20)}_${crypto.randomInt(1000, 9999)}`;
    try {
      const inserted = await pool.query<{
        id: string;
        username: string;
        email: string | null;
        created_at: Date;
        username_changed_at: Date | null;
      }>(
        `INSERT INTO users (username, email, password_hash, google_sub)
         VALUES ($1, $2, NULL, $3)
         RETURNING id, username, email, created_at, username_changed_at`,
        [candidate, normalizedEmail, sub]
      );
      return inserted.rows[0];
    } catch (err: unknown) {
      const pgErr = err as { code?: string };
      if (pgErr.code === "23505") continue;
      throw err;
    }
  }
  throw new Error("Could not allocate unique username");
}

function escapeHtml(s: string): string {
  return s.replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c] ?? c));
}

function androidRedirectPage(deepLink: string): string {
  const safe = escapeHtml(deepLink);
  return `<!doctype html>
<html lang="id">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width,initial-scale=1">
  <title>FuwaStream Login</title>
  <style>
    body { margin:0; min-height:100vh; display:flex; align-items:center; justify-content:center;
           background:#0B0A0F; color:#F5F3F8; font-family:system-ui,-apple-system,sans-serif; padding:24px; }
    .card { max-width:380px; width:100%; background:#14121B; border:1px solid #282436; border-radius:16px; padding:24px; text-align:center; }
    h1 { font-size:20px; margin:0 0 10px; }
    p { font-size:14px; color:#B8B0C6; margin:0 0 20px; line-height:1.5; }
    a { display:inline-block; background:#D4BBFF; color:#171126; text-decoration:none; font-weight:700;
        padding:12px 22px; border-radius:10px; font-size:14px; }
  </style>
</head>
<body>
  <div class="card">
    <h1>Login Google berhasil</h1>
    <p>Mengembalikan kamu ke aplikasi FuwaStream. Kalau tidak terbuka otomatis, tekan tombol di bawah.</p>
    <a href="${safe}">Buka FuwaStream</a>
  </div>
  <script>window.location.replace(${JSON.stringify(deepLink)});</script>
</body>
</html>`;
}

const exchangeSchema = z.object({
  code: z.string().trim().min(16).max(256),
  deviceName: z.string().trim().min(1).max(80).optional(),
});

export async function googleAuthRoutes(app: FastifyInstance): Promise<void> {
  const oauthLimit = createRateLimiter(20, 60_000);

  app.get("/api/v1/auth/google/start", { preHandler: oauthLimit }, async (request, reply) => {
    const cfg = googleConfig();
    if (!cfg) {
      return reply.code(503).send({ error: "google_not_configured", message: "Google login is not configured" });
    }

    const q = request.query as { platform?: string; port?: string; deviceName?: string; mode?: string };
    const platform =
      q.platform === "desktop" ? "desktop" : q.platform === "android" ? "android" : q.platform === "web" ? "web" : null;
    if (!platform) {
      return reply.code(400).send({ error: "invalid_platform", message: "platform must be android, desktop or web" });
    }
    const adminOnly = platform === "web" && q.mode === "admin";

    let port: number | undefined;
    if (platform === "desktop") {
      const parsedPort = Number(q.port);
      if (!Number.isInteger(parsedPort) || parsedPort < 1024 || parsedPort > 65535) {
        return reply.code(400).send({ error: "invalid_port", message: "desktop requires port 1024..65535" });
      }
      port = parsedPort;
    }

    const fallbackDevice =
      platform === "desktop" ? "FuwaStream Desktop" : platform === "web" ? (adminOnly ? "FuwaStream Admin Web" : "FuwaStream Web") : "Android";
    const deviceName = (q.deviceName ?? fallbackDevice).trim().slice(0, 80);
    pruneExpired(pendingStates);
    const state = crypto.randomBytes(32).toString("hex");
    pendingStates.set(state, { platform, port, deviceName, adminOnly, expiresAt: Date.now() + STATE_TTL_MS });

    const params = new URLSearchParams({
      client_id: cfg.clientId,
      redirect_uri: cfg.redirectUri,
      response_type: "code",
      scope: "openid email profile",
      state,
      prompt: "select_account",
    });

    return reply.redirect(`https://accounts.google.com/o/oauth2/v2/auth?${params.toString()}`);
  });

  app.get("/api/v1/auth/google/callback", { preHandler: oauthLimit }, async (request, reply) => {
    const cfg = googleConfig();
    if (!cfg) {
      return reply.code(503).type("text/plain").send("Google login is not configured.");
    }

    const q = request.query as { code?: string; state?: string; error?: string };
    if (q.error) {
      return reply.code(400).type("text/plain").send(`Google sign-in cancelled: ${q.error}`);
    }
    if (!q.code || !q.state) {
      return reply.code(400).type("text/plain").send("Missing code or state.");
    }

    const pending = pendingStates.get(q.state);
    pendingStates.delete(q.state);
    if (!pending || pending.expiresAt <= Date.now()) {
      return reply.code(400).type("text/plain").send("Login session expired. Please try again from FuwaStream.");
    }

    const tokenResp = await fetch("https://oauth2.googleapis.com/token", {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: new URLSearchParams({
        code: q.code,
        client_id: cfg.clientId,
        client_secret: cfg.clientSecret,
        redirect_uri: cfg.redirectUri,
        grant_type: "authorization_code",
      }),
    });

    if (!tokenResp.ok) {
      request.log.warn({ status: tokenResp.status }, "google token exchange failed");
      return reply.code(502).type("text/plain").send("Failed to verify Google login. Please try again.");
    }

    const tokenJson = (await tokenResp.json()) as { access_token?: string };
    if (!tokenJson.access_token) {
      return reply.code(502).type("text/plain").send("Google did not return an access token.");
    }

    const userResp = await fetch("https://openidconnect.googleapis.com/v1/userinfo", {
      headers: { Authorization: `Bearer ${tokenJson.access_token}` },
    });
    if (!userResp.ok) {
      request.log.warn({ status: userResp.status }, "google userinfo failed");
      return reply.code(502).type("text/plain").send("Failed to read Google profile.");
    }

    const profile = (await userResp.json()) as {
      sub?: string;
      email?: string;
      email_verified?: boolean;
      name?: string;
    };
    if (!profile.sub) {
      return reply.code(502).type("text/plain").send("Google profile missing subject id.");
    }

    // Web login: admin mode is Google-only + allowlisted email (/admin); normal mode signs into the web client (/akun).
    if (pending.platform === "web") {
      const webBase = (process.env.WEB_BASE_URL?.trim() || "https://stream.fuwanime.cyou").replace(/\/+$/, "");
      const email = profile.email?.trim().toLowerCase() ?? "";
      if (pending.adminOnly) {
        if (!profile.email_verified || !isAdminEmail(email)) {
          return reply.redirect(`${webBase}/admin?error=not_admin`);
        }
        const adminUser = await createOrLinkGoogleUser(profile.sub, email, true, profile.name ?? "");
        pruneExpired(exchangeCodes);
        const adminCode = crypto.randomBytes(32).toString("hex");
        exchangeCodes.set(adminCode, {
          userId: adminUser.id,
          deviceName: "FuwaStream Admin Web",
          expiresAt: Date.now() + EXCHANGE_TTL_MS,
          adminOnly: true,
        });
        return reply.redirect(`${webBase}/admin?code=${encodeURIComponent(adminCode)}`);
      }
      if (!profile.email_verified || !email) {
        return reply.redirect(`${webBase}/akun?error=google_email`);
      }
      const webUser = await createOrLinkGoogleUser(profile.sub, email, true, profile.name ?? "");
      pruneExpired(exchangeCodes);
      const webCode = crypto.randomBytes(32).toString("hex");
      exchangeCodes.set(webCode, {
        userId: webUser.id,
        deviceName: pending.deviceName,
        expiresAt: Date.now() + EXCHANGE_TTL_MS,
      });
      return reply.redirect(`${webBase}/akun?code=${encodeURIComponent(webCode)}`);
    }

    const user = await createOrLinkGoogleUser(
      profile.sub,
      profile.email ?? null,
      Boolean(profile.email_verified),
      profile.name ?? ""
    );

    pruneExpired(exchangeCodes);
    const exchangeCode = crypto.randomBytes(32).toString("hex");
    exchangeCodes.set(exchangeCode, {
      userId: user.id,
      deviceName: pending.deviceName,
      expiresAt: Date.now() + EXCHANGE_TTL_MS,
    });

    if (pending.platform === "desktop" && pending.port) {
      return reply.redirect(`http://127.0.0.1:${pending.port}/callback?code=${encodeURIComponent(exchangeCode)}`);
    }

    const deepLink = `fuwastream://auth/google?code=${encodeURIComponent(exchangeCode)}`;
    return reply.type("text/html; charset=utf-8").send(androidRedirectPage(deepLink));
  });

  app.post("/api/v1/auth/google/exchange", { preHandler: oauthLimit }, async (request, reply) => {
    const parsed = exchangeSchema.safeParse(request.body);
    if (!parsed.success) {
      return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
    }

    const entry = exchangeCodes.get(parsed.data.code);
    exchangeCodes.delete(parsed.data.code);
    if (!entry || entry.expiresAt <= Date.now()) {
      return reply.code(401).send({ error: "invalid_code", message: "Google login code expired or invalid" });
    }

    const { rows } = await pool.query<{
      id: string;
      username: string;
      email: string | null;
      created_at: Date;
      username_changed_at: Date | null;
    }>(`SELECT id, username, email, created_at, username_changed_at FROM users WHERE id = $1 LIMIT 1`, [
      entry.userId,
    ]);
    const user = rows[0];
    if (!user) {
      return reply.code(401).send({ error: "invalid_user", message: "Account not found" });
    }
    if (entry.adminOnly && !(await isAdminUser(user.id))) {
      return reply.code(403).send({ error: "forbidden", message: "Admin access requires a Google-authenticated allowlisted account" });
    }

    const refreshToken = generateRefreshToken();
    const tokenHash = hashToken(refreshToken);
    const expiresAt = new Date(Date.now() + REFRESH_TTL_DAYS * 86_400_000);
    const deviceName = parsed.data.deviceName ?? entry.deviceName;
    const sess = await pool.query<{ id: string }>(
      `INSERT INTO user_sessions (user_id, token_hash, device_name, expires_at)
       VALUES ($1, $2, $3, $4)
       RETURNING id`,
      [user.id, tokenHash, deviceName, expiresAt]
    );
    const accessToken = await signAccessToken(user.id, sess.rows[0].id);

    return {
      user: {
        id: user.id,
        username: user.username,
        email: user.email,
        createdAt: user.created_at.getTime(),
        usernameNextChangeAt: usernameNextChangeAt(user.username_changed_at),
      },
      accessToken,
      refreshToken,
    };
  });
}
