import type { FastifyInstance, FastifyRequest } from "fastify";
import { z } from "zod";
import { pool } from "../db/pool.js";
import { requireAuth } from "../lib/authMiddleware.js";
import { verifyAccessToken } from "../lib/crypto.js";
import { avatarPath } from "../lib/avatar.js";

/** Thread targets: one thread per series, episode, manga or chapter. */
export const COMMENT_KINDS = ["anime_series", "anime_episode", "manga_series", "manga_chapter"] as const;

/** Short gap between two comments from the same account. */
export const COMMENT_MIN_INTERVAL_MS = 5_000;
/** Comments one account may post in a rolling hour. */
export const COMMENT_HOURLY_MAX = 20;

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

const listQuerySchema = z.object({
  kind: z.enum(COMMENT_KINDS),
  key: z.string().trim().min(1).max(160),
  limit: z.coerce.number().int().min(1).max(50).default(30),
  cursor: z.string().max(140).optional(),
});

const postSchema = z.object({
  kind: z.enum(COMMENT_KINDS),
  key: z.string().trim().min(1).max(160),
  body: z.string().max(1000),
  parentId: z.string().uuid().optional(),
});

const reportSchema = z.object({ reason: z.string().trim().max(200).optional() });

/** Canonical thread key: trimmed, lower-cased, inner whitespace collapsed. */
export function normalizeCommentKey(key: string): string {
  return key.trim().toLowerCase().replace(/\s+/g, " ");
}

/** Clean comment text: trim, drop NUL characters, keep the author's newlines. */
export function cleanCommentBody(body: string): string {
  return body.replace(/\u0000/g, "").trim();
}

/** Overridable in tests so several comments from one account do not need real-time pauses. */
function minIntervalMs(): number {
  const raw = process.env.COMMENTS_MIN_INTERVAL_MS;
  if (raw === undefined) return COMMENT_MIN_INTERVAL_MS;
  const n = Number(raw);
  return Number.isFinite(n) && n >= 0 ? n : COMMENT_MIN_INTERVAL_MS;
}

function parseCursor(cursor: string): { ts: string; id: string } | null {
  const sep = cursor.lastIndexOf("|");
  if (sep <= 0) return null;
  const ts = cursor.slice(0, sep);
  const id = cursor.slice(sep + 1);
  if (!UUID_RE.test(id) || Number.isNaN(Date.parse(ts))) return null;
  return { ts, id };
}

/** Like requireAuth but never rejects: lets guests read while still marking the viewer's own comments. */
async function optionalViewer(request: FastifyRequest): Promise<string | null> {
  const header = request.headers.authorization;
  if (!header || !header.startsWith("Bearer ")) return null;
  try {
    const claims = await verifyAccessToken(header.slice("Bearer ".length).trim());
    const { rowCount } = await pool.query(
      `SELECT 1 FROM user_sessions WHERE id = $1 AND user_id = $2 AND revoked_at IS NULL AND expires_at > now()`,
      [claims.sid, claims.sub]
    );
    return rowCount ? claims.sub : null;
  } catch {
    return null;
  }
}

interface CommentRow {
  id: string;
  parent_id: string | null;
  body: string;
  user_id: string;
  username: string;
  display_name: string | null;
  deleted: boolean;
  created_ms: string;
  cursor_ts: string;
  avatar_updated_at: Date | null;
}

export async function commentRoutes(app: FastifyInstance): Promise<void> {
  /** Public list of one thread, newest first, cursor-paginated. Guests allowed; `mine` needs a bearer token. */
  app.get("/api/v1/comments", async (request, reply) => {
    const parsed = listQuerySchema.safeParse(request.query ?? {});
    if (!parsed.success) return reply.code(400).send({ error: "invalid_query" });
    let cursor: { ts: string; id: string } | null = null;
    if (parsed.data.cursor) {
      cursor = parseCursor(parsed.data.cursor);
      if (!cursor) return reply.code(400).send({ error: "invalid_query" });
    }
    const kind = parsed.data.kind;
    const key = normalizeCommentKey(parsed.data.key);
    const limit = parsed.data.limit;
    const viewer = await optionalViewer(request);

    const { rows } = await pool.query<CommentRow>(
      `SELECT c.id, c.parent_id, c.body, c.user_id, u.username,
              NULLIF(sr.payload->>'name', '') AS display_name,
              av.updated_at AS avatar_updated_at,
              (c.deleted_at IS NOT NULL) AS deleted,
              ROUND(EXTRACT(EPOCH FROM c.created_at) * 1000)::bigint AS created_ms,
              c.created_at::text AS cursor_ts
         FROM comments c
         JOIN users u ON u.id = c.user_id
         LEFT JOIN sync_records sr
           ON sr.user_id = c.user_id AND sr.entity_type = 'user_profile' AND sr.entity_key = 'profile'
         LEFT JOIN user_avatars av ON av.user_id = c.user_id
        WHERE c.target_kind = $1 AND c.target_key = $2
          AND ($3::timestamptz IS NULL OR (c.created_at, c.id) < ($3::timestamptz, $4::uuid))
        ORDER BY c.created_at DESC, c.id DESC
        LIMIT $5`,
      [kind, key, cursor?.ts ?? null, cursor?.id ?? null, limit + 1]
    );

    const hasMore = rows.length > limit;
    const page = rows.slice(0, limit);
    const last = page.at(-1);
    return {
      items: page.map((r) => ({
        id: r.id,
        parentId: r.parent_id,
        body: r.deleted ? "" : r.body,
        createdAt: Number(r.created_ms),
        deleted: r.deleted,
        mine: !r.deleted && viewer !== null && r.user_id === viewer,
        user: r.deleted ? null : { username: r.username, name: r.display_name, avatarUrl: avatarPath(r.user_id, r.avatar_updated_at) },
      })),
      hasMore,
      nextCursor: hasMore && last ? `${last.cursor_ts}|${last.id}` : null,
    };
  });

  /** Post a comment or a one-level reply. Requires a signed-in account; rate limited per account. */
  app.post("/api/v1/comments", { preHandler: requireAuth }, async (request, reply) => {
    const parsed = postSchema.safeParse(request.body ?? {});
    if (!parsed.success) return reply.code(400).send({ error: "invalid_payload" });
    const body = cleanCommentBody(parsed.data.body);
    if (body.length === 0) return reply.code(400).send({ error: "invalid_payload" });
    const kind = parsed.data.kind;
    const key = normalizeCommentKey(parsed.data.key);
    const userId = request.auth!.userId;

    const recent = await pool.query<{ hourly: number; since_last_ms: string }>(
      `SELECT COUNT(*)::int AS hourly,
              COALESCE(EXTRACT(EPOCH FROM (now() - MAX(created_at))) * 1000, 999999999) AS since_last_ms
         FROM comments
        WHERE user_id = $1 AND created_at > now() - interval '1 hour'`,
      [userId]
    );
    const hourly = Number(recent.rows[0]?.hourly ?? 0);
    const sinceLast = Number(recent.rows[0]?.since_last_ms ?? Number.MAX_SAFE_INTEGER);
    if (hourly >= COMMENT_HOURLY_MAX || sinceLast < minIntervalMs()) {
      return reply.code(429).send({ error: "rate_limited" });
    }

    const parentId = parsed.data.parentId ?? null;
    if (parentId) {
      const parent = await pool.query<{ target_kind: string; target_key: string; parent_id: string | null; deleted: boolean }>(
        `SELECT target_kind, target_key, parent_id, (deleted_at IS NOT NULL) AS deleted FROM comments WHERE id = $1`,
        [parentId]
      );
      const p = parent.rows[0];
      if (!p || p.deleted) return reply.code(404).send({ error: "parent_not_found" });
      if (p.target_kind !== kind || p.target_key !== key) return reply.code(400).send({ error: "parent_mismatch" });
      if (p.parent_id) return reply.code(400).send({ error: "nesting_too_deep" });
    }

    const inserted = await pool.query<{ id: string; parent_id: string | null; body: string; created_ms: string }>(
      `INSERT INTO comments (user_id, target_kind, target_key, parent_id, body)
       VALUES ($1, $2, $3, $4, $5)
       RETURNING id, parent_id, body, ROUND(EXTRACT(EPOCH FROM created_at) * 1000)::bigint AS created_ms`,
      [userId, kind, key, parentId, body]
    );
    const row = inserted.rows[0];
    const profile = await pool.query<{ username: string; display_name: string | null; avatar_updated_at: Date | null }>(
      `SELECT u.username, NULLIF(sr.payload->>'name', '') AS display_name, av.updated_at AS avatar_updated_at
         FROM users u
         LEFT JOIN sync_records sr
           ON sr.user_id = u.id AND sr.entity_type = 'user_profile' AND sr.entity_key = 'profile'
         LEFT JOIN user_avatars av ON av.user_id = u.id
        WHERE u.id = $1`,
      [userId]
    );
    return reply.code(201).send({
      id: row.id,
      parentId: row.parent_id,
      body: row.body,
      createdAt: Number(row.created_ms),
      deleted: false,
      mine: true,
      user: {
        username: profile.rows[0]?.username ?? "",
        name: profile.rows[0]?.display_name ?? null,
        avatarUrl: avatarPath(userId, profile.rows[0]?.avatar_updated_at ?? null),
      },
    });
  });

  /** Soft-deletes the caller's own comment; the row stays so replies keep their place. */
  app.delete("/api/v1/comments/:id", { preHandler: requireAuth }, async (request, reply) => {
    const id = (request.params as { id?: string }).id ?? "";
    if (!UUID_RE.test(id)) return reply.code(400).send({ error: "invalid_id" });
    const res = await pool.query(
      `UPDATE comments SET deleted_at = now(), updated_at = now(), body = ''
        WHERE id = $1 AND user_id = $2 AND deleted_at IS NULL`,
      [id, request.auth!.userId]
    );
    if (!res.rowCount) return reply.code(404).send({ error: "not_found" });
    return { ok: true };
  });

  /** Reports a comment for moderation; one report per account and comment. */
  app.post("/api/v1/comments/:id/report", { preHandler: requireAuth }, async (request, reply) => {
    const id = (request.params as { id?: string }).id ?? "";
    if (!UUID_RE.test(id)) return reply.code(400).send({ error: "invalid_id" });
    const parsed = reportSchema.safeParse(request.body ?? {});
    if (!parsed.success) return reply.code(400).send({ error: "invalid_payload" });
    const exists = await pool.query(`SELECT 1 FROM comments WHERE id = $1 AND deleted_at IS NULL`, [id]);
    if (!exists.rowCount) return reply.code(404).send({ error: "not_found" });
    await pool.query(
      `INSERT INTO comment_reports (comment_id, user_id, reason)
       VALUES ($1, $2, $3)
       ON CONFLICT (comment_id, user_id) DO NOTHING`,
      [id, request.auth!.userId, parsed.data.reason?.trim() || null]
    );
    return { ok: true };
  });
}
