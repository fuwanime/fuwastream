import type { FastifyInstance } from "fastify";
import { z } from "zod";
import { pool } from "../db/pool.js";
import { requireAuth } from "../lib/authMiddleware.js";
import { recomputeWatchTotals } from "../services/community/watchLeaderboard.js";

export const SYNCABLE_ENTITIES = [
  "favorites",
  "watch_history",
  "watch_daily",
  "manga_favorite",
  "manga_history",
  "content_preferences",
  "user_profile",
  "quest_progress",
  "counted_items",
  "unlocked_borders",
  "collection_lists",
  "collection_items",
  "saved_search_filters",
  "playback_bookmarks",
  "novel_progress",
  "settings",
] as const;

const APPEND_ONLY_ENTITIES = new Set<string>(["counted_items", "unlocked_borders"]);

const syncItemSchema = z.object({
  entityType: z.enum(SYNCABLE_ENTITIES),
  entityKey: z.string().min(1).max(255),
  payload: z.record(z.unknown()),
  clientUpdatedAt: z.number().int().nonnegative(),
  deletedAt: z.number().int().nonnegative().nullable().optional(),
});

const pushSchema = z.object({
  items: z.array(syncItemSchema).max(1000),
});

const pullQuerySchema = z.object({
  since: z.coerce.number().int().nonnegative().default(0),
  limit: z.coerce.number().int().min(1).max(2000).default(500),
});

export async function syncRoutes(app: FastifyInstance): Promise<void> {
  app.post("/api/v1/sync/push", { preHandler: requireAuth }, async (request, reply) => {
    const parsed = pushSchema.safeParse(request.body);
    if (!parsed.success) {
      return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
    }

    const userId = request.auth!.userId;
    const serverTime = Date.now();
    const items = parsed.data.items;

    if (items.length === 0) {
      return { serverTime, acceptedCount: 0 };
    }

    const client = await pool.connect();
    let acceptedCount = 0;
    try {
      await client.query("BEGIN");
      for (const item of items) {
        const deletedAt = APPEND_ONLY_ENTITIES.has(item.entityType) ? null : (item.deletedAt ?? null);
        const res = await client.query(
          `INSERT INTO sync_records (user_id, entity_type, entity_key, payload, client_updated_at, server_updated_at, deleted_at)
           VALUES ($1, $2, $3, $4::jsonb, $5, $6, $7)
           ON CONFLICT (user_id, entity_type, entity_key) DO UPDATE
             SET payload = EXCLUDED.payload,
                 client_updated_at = EXCLUDED.client_updated_at,
                 server_updated_at = EXCLUDED.server_updated_at,
                 deleted_at = EXCLUDED.deleted_at
             WHERE sync_records.client_updated_at <= EXCLUDED.client_updated_at
               AND (sync_records.payload, sync_records.deleted_at) IS DISTINCT FROM (EXCLUDED.payload, EXCLUDED.deleted_at)`,
          [
            userId,
            item.entityType,
            item.entityKey,
            JSON.stringify(item.payload),
            item.clientUpdatedAt,
            serverTime,
            deletedAt,
          ]
        );
        if ((res.rowCount ?? 0) > 0) acceptedCount++;
      }
      await client.query("COMMIT");
    } catch (err) {
      await client.query("ROLLBACK");
      throw err;
    } finally {
      client.release();
    }

    // The watch leaderboard is derived from these rows, so a push that actually changed something
    // refreshes the caller's totals. Fire-and-forget: the push response must not wait on it.
    if (acceptedCount > 0) {
      void recomputeWatchTotals(userId).catch(() => {});
    }

    return { serverTime, acceptedCount };
  });

  app.get("/api/v1/sync/pull", { preHandler: requireAuth }, async (request, reply) => {
    const parsed = pullQuerySchema.safeParse(request.query);
    if (!parsed.success) {
      return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
    }

    const { since, limit } = parsed.data;
    const userId = request.auth!.userId;
    const serverTime = Date.now();

    const { rows } = await pool.query<{
      entity_type: string;
      entity_key: string;
      payload: Record<string, unknown>;
      client_updated_at: string;
      server_updated_at: string;
      deleted_at: string | null;
    }>(
      `WITH cut AS (
         SELECT server_updated_at AS ts FROM sync_records
         WHERE user_id = $1 AND server_updated_at > $2
         ORDER BY server_updated_at ASC OFFSET $3 LIMIT 1
       )
       SELECT entity_type, entity_key, payload, client_updated_at, server_updated_at, deleted_at
       FROM sync_records
       WHERE user_id = $1 AND server_updated_at > $2
         AND server_updated_at <= COALESCE((SELECT ts FROM cut), 9223372036854775807)
       ORDER BY server_updated_at ASC`,
      [userId, since, limit - 1]
    );

    const sliced = rows;
    const last = rows.at(-1);
    const hasMore = last
      ? ((
          await pool.query(`SELECT 1 FROM sync_records WHERE user_id = $1 AND server_updated_at > $2 LIMIT 1`, [
            userId,
            last.server_updated_at,
          ])
        ).rowCount ?? 0) > 0
      : false;

    return {
      serverTime,
      hasMore,
      items: sliced.map((r) => ({
        entityType: r.entity_type,
        entityKey: r.entity_key,
        payload: r.payload,
        clientUpdatedAt: Number(r.client_updated_at),
        serverUpdatedAt: Number(r.server_updated_at),
        deletedAt: r.deleted_at !== null ? Number(r.deleted_at) : null,
      })),
    };
  });
}

