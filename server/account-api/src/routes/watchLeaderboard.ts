import type { FastifyInstance } from "fastify";
import { z } from "zod";
import { requireAuth } from "../lib/authMiddleware.js";
import { optionalViewer } from "../lib/optionalAuth.js";
import { createRateLimiter } from "../lib/rateLimit.js";
import { pool } from "../db/pool.js";
import {
  getLeaderboardOptOut,
  getViewerStanding,
  getWatchLeaderboard,
  recomputeWatchTotals,
  setLeaderboardOptOut,
  type WatchBoard,
} from "../services/community/watchLeaderboard.js";

const boardSchema = z.object({ board: z.enum(["time", "streak"]).default("time") });
const optOutSchema = z.object({ optOut: z.boolean() });
const refreshSchema = z.object({
  /** Device-local epoch day, so a streak that is still alive is not judged by the server's clock. */
  today: z.number().int().optional(),
});

/**
 * Community watch leaderboards: total watch time and longest streak.
 *
 * Both boards read a materialised `user_watch_totals` row rather than aggregating `sync_records`
 * on every request — a leaderboard query over every synced day row would grow without bound.
 * The totals are recomputed when a client finishes a sync push, and can be forced by the owner.
 */
export async function watchLeaderboardRoutes(app: FastifyInstance): Promise<void> {
  const readLimit = createRateLimiter(60, 60_000);
  const refreshLimit = createRateLimiter(10, 60_000);

  /** Public board; the caller (when signed in) gets their own row flagged and their standing. */
  app.get("/api/v1/community/leaderboard/watch", { preHandler: readLimit }, async (request, reply) => {
    const parsed = boardSchema.safeParse(request.query ?? {});
    if (!parsed.success) return reply.code(400).send({ error: "validation_error" });
    const board: WatchBoard = parsed.data.board;

    const viewerId = await optionalViewer(request);
    const entries = await getWatchLeaderboard(board, viewerId);
    const standing = viewerId ? await getViewerStanding(board, viewerId) : null;

    return {
      board,
      entries,
      standing,
      updatedAt: new Date().toISOString(),
    };
  });

  /** Recomputes the caller's totals from their synced days; called after a sync push settles. */
  app.post(
    "/api/v1/community/leaderboard/watch/refresh",
    { preHandler: [refreshLimit, requireAuth] },
    async (request, reply) => {
      const parsed = refreshSchema.safeParse(request.body ?? {});
      if (!parsed.success) return reply.code(400).send({ error: "validation_error" });
      await recomputeWatchTotals(request.auth!.userId);
      const [time, streak] = await Promise.all([
        getViewerStanding("time", request.auth!.userId),
        getViewerStanding("streak", request.auth!.userId),
      ]);
      return { time, streak };
    }
  );

  /** Whether the caller is hidden from the boards. */
  app.get("/api/v1/community/leaderboard/watch/settings", { preHandler: requireAuth }, async (request) => {
    return { optOut: await getLeaderboardOptOut(request.auth!.userId) };
  });

  /** Hides or shows the caller on both boards. */
  app.post(
    "/api/v1/community/leaderboard/watch/settings",
    { preHandler: [refreshLimit, requireAuth] },
    async (request, reply) => {
      const parsed = optOutSchema.safeParse(request.body ?? {});
      if (!parsed.success) return reply.code(400).send({ error: "validation_error" });
      await setLeaderboardOptOut(request.auth!.userId, parsed.data.optOut);
      return { optOut: parsed.data.optOut };
    }
  );
}

/** Exposed for the integration tests: the raw table read, bypassing the ranking. */
export async function readTotals(userId: string): Promise<{ totalWatchMs: number; bestStreak: number } | null> {
  const { rows } = await pool.query<{ total_watch_ms: string; best_streak: number }>(
    `SELECT total_watch_ms, best_streak FROM user_watch_totals WHERE user_id = $1`,
    [userId]
  );
  const row = rows[0];
  if (!row) return null;
  return { totalWatchMs: Number(row.total_watch_ms), bestStreak: row.best_streak };
}
