import type { FastifyInstance } from "fastify";
import { z } from "zod";
import { pool } from "../db/pool.js";
import { buildLeaderboard, periodStart, TRAKTEER_PAGE_URL, type LeaderboardRow } from "../lib/trakteer.js";
import { LEADERBOARD_SYNC_INTERVAL_MS, readCreatorRow, syncTrakteerOnce } from "../lib/trakteerSync.js";

const leaderboardQuerySchema = z.object({
  period: z.enum(["all", "month", "week"]).default("all"),
  limit: z.coerce.number().int().min(1).max(50).default(10),
});

/**
 * Public Trakteer leaderboard for the app. Reads the cached rows in Postgres (kept fresh by the background sync);
 * the first request after a deploy, or a read after the cache went stale, kicks off a sync itself.
 */
export async function donateRoutes(app: FastifyInstance) {
  app.get("/api/v1/donate/leaderboard", async (request, reply) => {
    const parsed = leaderboardQuerySchema.safeParse(request.query ?? {});
    if (!parsed.success) return reply.code(400).send({ error: "invalid_query" });
    const { period, limit } = parsed.data;

    try {
      let creator = await readCreatorRow(pool);
      if (!creator) {
        await syncTrakteerOnce(pool).catch((err) => request.log.warn({ err }, "Leaderboard initial sync failed"));
        creator = await readCreatorRow(pool);
      }
      if (!creator) return reply.code(503).send({ error: "leaderboard_unavailable" });

      if (Date.now() - creator.updatedAt.getTime() > LEADERBOARD_SYNC_INTERVAL_MS) {
        void syncTrakteerOnce(pool).catch((err) => request.log.warn({ err }, "Leaderboard refresh failed"));
      }

      const start = periodStart(period, Date.now());
      const res = await pool.query(
        `SELECT supporter_name, quantity, unit_price, created_at
         FROM trakteer_supports
         WHERE ($1::timestamptz IS NULL OR created_at >= $1)
         ORDER BY created_at DESC`,
        [start === null ? null : new Date(start).toISOString()]
      );
      const rows: LeaderboardRow[] = res.rows.map((row) => ({
        supporterName: row.supporter_name,
        quantity: row.quantity,
        unitPrice: row.unit_price,
        createdAt: new Date(row.created_at).getTime(),
      }));
      const leaderboard = buildLeaderboard(rows, { periodStart: start, limit });

      reply.header("Cache-Control", "public, max-age=60");
      return {
        period,
        pageUrl: TRAKTEER_PAGE_URL,
        creator: { name: creator.name, username: creator.username },
        unit: { name: creator.unitName, price: creator.unitPrice },
        goal: creator.goalTitle && creator.goalTarget
          ? { title: creator.goalTitle, collected: creator.goalCollected ?? 0, target: creator.goalTarget }
          : null,
        total: leaderboard.total,
        donors: leaderboard.donors,
        updatedAt: creator.updatedAt.toISOString(),
      };
    } catch (err) {
      request.log.error({ err }, "Leaderboard request failed");
      return reply.code(500).send({ error: "leaderboard_failed" });
    }
  });
}
