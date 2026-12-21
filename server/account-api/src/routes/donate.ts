import { timingSafeEqual } from "node:crypto";
import type { FastifyInstance } from "fastify";
import { z } from "zod";
import { pool } from "../db/pool.js";
import { buildLeaderboard, parseWebhookTip, periodStart, TRAKTEER_PAGE_URL, type LeaderboardRow } from "../lib/trakteer.js";
import { LEADERBOARD_SYNC_INTERVAL_MS, readCreatorRow, syncTrakteerOnce } from "../lib/trakteerSync.js";

const leaderboardQuerySchema = z.object({
  period: z.enum(["all", "month", "week"]).default("all"),
  limit: z.coerce.number().int().min(1).max(50).default(10),
});

const webhookBodySchema = z.object({ type: z.string().optional() }).passthrough();

const supporterQuerySchema = z.object({ name: z.string().trim().min(1).max(80) });

/** Constant-time comparison of the dashboard webhook token sent as `X-Webhook-Token`. */
function webhookTokenMatches(provided: string | string[] | undefined, expected: string): boolean {
  const token = Array.isArray(provided) ? provided[0] : provided;
  if (!token || !expected) return false;
  const a = Buffer.from(token);
  const b = Buffer.from(expected);
  return a.length === b.length && timingSafeEqual(a, b);
}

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

  /**
   * Whether a supporter name (as shown on Trakteer, case-insensitive) has tipped at least once: lets the app unlock
   * the Supporter profile border for people who supported FuwaStream. Only aggregates public support-history rows.
   */
  app.get("/api/v1/donate/supporter", async (request, reply) => {
    const parsed = supporterQuerySchema.safeParse(request.query ?? {});
    if (!parsed.success) return reply.code(400).send({ error: "invalid_query" });
    try {
      const res = await pool.query(
        `SELECT COALESCE(SUM(quantity * unit_price), 0)::bigint AS amount, COUNT(*)::int AS supports
         FROM trakteer_supports
         WHERE lower(supporter_name) = lower($1)`,
        [parsed.data.name]
      );
      const row = res.rows[0];
      const eligible = Number(row?.supports ?? 0) > 0;
      reply.header("Cache-Control", "public, max-age=60");
      return { name: parsed.data.name, eligible, amount: eligible ? Number(row.amount) : 0 };
    } catch (err) {
      request.log.error({ err }, "Supporter check failed");
      return reply.code(500).send({ error: "supporter_check_failed" });
    }
  });

  /**
   * Official Trakteer dashboard webhook (Integrasi -> Webhook). Trakteer sends the configured token in
   * `X-Webhook-Token`; a finished tip is stored once by its transaction id, so the periodic public-API sync and the
   * webhook can both see the same rows. Event types other than "new-tip-success" are acknowledged and ignored.
   */
  app.post("/api/v1/donate/trakteer-webhook", async (request, reply) => {
    const expected = process.env.TRAKTEER_WEBHOOK_TOKEN ?? "";
    if (!expected) return reply.code(503).send({ error: "webhook_not_configured" });
    if (!webhookTokenMatches(request.headers["x-webhook-token"], expected)) {
      return reply.code(401).send({ error: "unauthorized" });
    }
    const parsed = webhookBodySchema.safeParse(request.body ?? {});
    if (!parsed.success) return reply.code(400).send({ error: "invalid_payload" });
    if (parsed.data.type && parsed.data.type !== "new-tip-success") {
      return { ok: true, ignored: true };
    }
    const tip = parseWebhookTip(request.body, Date.now());
    if (!tip) return reply.code(400).send({ error: "invalid_payload" });

    try {
      const creator = tip.unitPrice > 0 ? null : await readCreatorRow(pool);
      const res = await pool.query(
        `INSERT INTO trakteer_supports (id, supporter_name, is_anonym, quantity, unit_name, unit_price, message, created_at)
         VALUES ($1, $2, FALSE, $3, $4, $5, $6, $7)
         ON CONFLICT (id) DO NOTHING`,
        [
          tip.id,
          tip.supporterName,
          tip.quantity,
          tip.unitName || creator?.unitName || "unit",
          tip.unitPrice > 0 ? tip.unitPrice : creator?.unitPrice ?? 0,
          tip.message,
          new Date(tip.createdAt).toISOString(),
        ]
      );
      return { ok: true, inserted: res.rowCount ?? 0 };
    } catch (err) {
      request.log.error({ err }, "Trakteer webhook failed");
      return reply.code(500).send({ error: "webhook_failed" });
    }
  });
}
