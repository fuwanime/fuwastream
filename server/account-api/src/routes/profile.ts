import type { FastifyInstance } from "fastify";
import { z } from "zod";
import { pool } from "../db/pool.js";
import { requireAuth } from "../lib/authMiddleware.js";
import { createRateLimiter } from "../lib/rateLimit.js";
import { ALLOWED_AVATAR_TYPES, avatarPath, decodeAvatar } from "../lib/avatar.js";

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

const uploadSchema = z.object({
  mime: z.enum(ALLOWED_AVATAR_TYPES),
  // 400 KiB decoded is at most ~546 KiB of base64.
  data: z.string().min(64).max(600_000),
});

export async function profileRoutes(app: FastifyInstance): Promise<void> {
  const uploadLimit = createRateLimiter(10, 60_000);

  /** Uploads or replaces the caller's public avatar; comments pick it up on the next load. */
  app.post("/api/v1/profile/avatar", { preHandler: [uploadLimit, requireAuth] }, async (request, reply) => {
    const parsed = uploadSchema.safeParse(request.body ?? {});
    if (!parsed.success) return reply.code(400).send({ error: "invalid_payload" });
    const decoded = decodeAvatar(parsed.data.mime, parsed.data.data);
    if (!decoded.ok) return reply.code(400).send({ error: decoded.error });
    const userId = request.auth!.userId;
    const { rows } = await pool.query<{ updated_at: Date }>(
      `INSERT INTO user_avatars (user_id, content_type, bytes, updated_at)
       VALUES ($1, $2, $3, now())
       ON CONFLICT (user_id) DO UPDATE
         SET content_type = EXCLUDED.content_type, bytes = EXCLUDED.bytes, updated_at = now()
       RETURNING updated_at`,
      [userId, decoded.contentType, decoded.bytes]
    );
    return { avatarUrl: avatarPath(userId, rows[0].updated_at) };
  });

  /** Removes the caller's avatar so comments fall back to the initials circle. */
  app.delete("/api/v1/profile/avatar", { preHandler: requireAuth }, async (request) => {
    await pool.query(`DELETE FROM user_avatars WHERE user_id = $1`, [request.auth!.userId]);
    return { ok: true };
  });

  /** Public avatar bytes; the ?v= suffix busts caches when the picture changes. */
  app.get("/api/v1/avatars/:userId", async (request, reply) => {
    const userId = (request.params as { userId?: string }).userId ?? "";
    if (!UUID_RE.test(userId)) return reply.code(404).send({ error: "not_found" });
    const { rows } = await pool.query<{ content_type: string; bytes: Buffer; updated_at: Date }>(
      `SELECT content_type, bytes, updated_at FROM user_avatars WHERE user_id = $1`,
      [userId]
    );
    const row = rows[0];
    if (!row) return reply.code(404).send({ error: "not_found" });
    return reply
      .header("Content-Type", row.content_type)
      .header("Cache-Control", "public, max-age=86400")
      .header("ETag", `"${row.updated_at.getTime()}-${row.bytes.length}"`)
      .send(row.bytes);
  });
}
