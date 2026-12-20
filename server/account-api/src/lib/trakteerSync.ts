import type { Pool } from "pg";
import { TrakteerClient, type CreatorSummary } from "./trakteer.js";

/** How often the background job (and a stale read) refreshes the Trakteer data. */
export const LEADERBOARD_SYNC_INTERVAL_MS = 5 * 60 * 1000;
/** 10 tips per page in Trakteer's support history; the cap keeps one run bounded. */
const MAX_PAGES = 300;

export interface TrakteerSyncResult {
  creatorId: string;
  inserted: number;
  pages: number;
}

export interface CreatorRow {
  creatorId: string;
  username: string;
  name: string;
  avatar: string | null;
  unitName: string;
  unitPrice: number;
  unitIcon: string | null;
  goalTitle: string | null;
  goalTarget: number | null;
  goalCollected: number | null;
  historyComplete: boolean;
  updatedAt: Date;
}

export async function readCreatorRow(db: Pool): Promise<CreatorRow | null> {
  const res = await db.query(
    `SELECT creator_id, username, name, avatar, unit_name, unit_price, unit_icon,
            goal_title, goal_target, goal_collected, history_complete, updated_at
     FROM trakteer_creator WHERE id = 1`
  );
  const row = res.rows[0];
  if (!row) return null;
  return {
    creatorId: row.creator_id,
    username: row.username,
    name: row.name,
    avatar: row.avatar ?? null,
    unitName: row.unit_name,
    unitPrice: row.unit_price,
    unitIcon: row.unit_icon ?? null,
    goalTitle: row.goal_title ?? null,
    goalTarget: row.goal_target ?? null,
    goalCollected: row.goal_collected ?? null,
    historyComplete: row.history_complete === true,
    updatedAt: new Date(row.updated_at),
  };
}

async function upsertCreator(db: Pool, summary: CreatorSummary): Promise<void> {
  await db.query(
    `INSERT INTO trakteer_creator
       (id, creator_id, username, name, avatar, unit_name, unit_price, unit_icon, goal_title, goal_target, goal_collected, updated_at)
     VALUES (1, $1, $2, $3, $4, $5, $6, $7, $8, $9, $10, now())
     ON CONFLICT (id) DO UPDATE SET
       creator_id = EXCLUDED.creator_id, username = EXCLUDED.username, name = EXCLUDED.name, avatar = EXCLUDED.avatar,
       unit_name = EXCLUDED.unit_name, unit_price = EXCLUDED.unit_price, unit_icon = EXCLUDED.unit_icon,
       goal_title = EXCLUDED.goal_title, goal_target = EXCLUDED.goal_target, goal_collected = EXCLUDED.goal_collected,
       updated_at = now()`,
    [
      summary.creatorId,
      summary.username,
      summary.name,
      summary.avatar,
      summary.unitName,
      summary.unitPrice,
      summary.unitIcon,
      summary.goalTitle,
      summary.goalTarget,
      summary.goalCollected,
    ]
  );
}

/**
 * Pulls the creator summary and new tips from the public Trakteer API into Postgres. The first run walks the whole
 * support history; later runs stop once a page is already fully stored (tips are listed newest first).
 */
export async function syncTrakteer(db: Pool, client: TrakteerClient = new TrakteerClient()): Promise<TrakteerSyncResult> {
  const summary = await client.summary();
  await upsertCreator(db, summary);

  const existing = await readCreatorRow(db);
  const backfill = !(existing?.historyComplete ?? false);
  let inserted = 0;
  let pages = 0;
  let complete = !backfill;

  for (let page = 1; page <= MAX_PAGES; page++) {
    const { entries, hasMore } = await client.supports(summary.creatorId, page);
    pages = page;
    if (entries.length === 0) {
      complete = true;
      break;
    }

    const knownRes = await db.query<{ id: string }>(
      "SELECT id FROM trakteer_supports WHERE id = ANY($1::text[])",
      [entries.map((entry) => entry.id)]
    );
    const known = new Set(knownRes.rows.map((row) => row.id));
    const fresh = entries.filter((entry) => !known.has(entry.id));
    if (fresh.length > 0) {
      const res = await db.query(
        `INSERT INTO trakteer_supports (id, supporter_name, is_anonym, quantity, unit_name, unit_price, message, created_at)
         SELECT * FROM unnest($1::text[], $2::text[], $3::boolean[], $4::integer[], $5::text[], $6::integer[], $7::text[], $8::timestamptz[])
         ON CONFLICT (id) DO NOTHING`,
        [
          fresh.map((entry) => entry.id),
          fresh.map((entry) => entry.supporterName),
          fresh.map((entry) => entry.isAnonym),
          fresh.map((entry) => entry.quantity),
          fresh.map((entry) => entry.unitName || summary.unitName),
          fresh.map(() => summary.unitPrice),
          fresh.map((entry) => entry.message),
          fresh.map((entry) => new Date(entry.createdAt).toISOString()),
        ]
      );
      inserted += res.rowCount ?? 0;
    }

    // Incremental runs stop as soon as a page adds nothing: everything older is already stored.
    // A backfill keeps walking through the known pages until the oldest page is reached.
    if (!backfill && known.size === entries.length) {
      complete = true;
      break;
    }
    if (!hasMore) {
      complete = true;
      break;
    }
  }

  await db.query("UPDATE trakteer_creator SET history_complete = $1 WHERE id = 1", [complete]);
  return { creatorId: summary.creatorId, inserted, pages };
}

let inFlight: Promise<TrakteerSyncResult> | null = null;

/** At most one sync per process at a time; concurrent callers (route + timer) share the same run. */
export function syncTrakteerOnce(db: Pool, client?: TrakteerClient): Promise<TrakteerSyncResult> {
  if (!inFlight) {
    inFlight = syncTrakteer(db, client).finally(() => {
      inFlight = null;
    });
  }
  return inFlight;
}
