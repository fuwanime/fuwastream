import { pool } from "../../db/pool.js";
import { avatarPath } from "../../lib/avatar.js";

/** A single row of a community watch leaderboard. */
export interface WatchLeaderboardEntry {
  rank: number;
  username: string;
  displayName: string | null;
  avatarUrl: string | null;
  /** Milliseconds watched, only present on the watch-time board. */
  totalWatchMs?: number;
  /** Longest streak in days, only present on the streak board. */
  bestStreak?: number;
  /** True for the caller's own row so the client can highlight it without a second lookup. */
  isSelf?: boolean;
}

export type WatchBoard = "time" | "streak";

const TOP_N = 50;

/**
 * Recomputes one user's totals from their synced `watch_daily` rows.
 *
 * The device is the source of truth for watch time (it records it locally and pushes it), so the
 * server never estimates: it sums the synced day rows and derives both streaks from them. Days
 * with under 10 minutes do not count towards a streak — that threshold lives on the client
 * (`ProfileRules.STREAK_DAY_MIN_MS`), and this mirrors it so the two screens agree.
 */
export async function recomputeWatchTotals(userId: string): Promise<void> {
  const { rows } = await pool.query<{ payload: { day?: number; watchedMs?: number } }>(
    `SELECT payload FROM sync_records
     WHERE user_id = $1 AND entity_type = 'watch_daily' AND deleted_at IS NULL`,
    [userId]
  );

  const STREAK_MIN_MS = 10 * 60 * 1000;
  const byDay = new Map<number, number>();
  for (const row of rows) {
    const day = Number(row.payload?.day);
    const ms = Number(row.payload?.watchedMs ?? 0);
    if (!Number.isFinite(day) || !Number.isFinite(ms) || ms <= 0) continue;
    byDay.set(day, Math.max(byDay.get(day) ?? 0, ms));
  }

  const totalWatchMs = [...byDay.values()].reduce((a, b) => a + b, 0);
  const active = [...byDay.entries()]
    .filter(([, ms]) => ms >= STREAK_MIN_MS)
    .map(([day]) => day)
    .sort((a, b) => a - b);

  let best = 0;
  let run = 0;
  let prev: number | null = null;
  for (const day of active) {
    run = prev !== null && day === prev + 1 ? run + 1 : 1;
    if (run > best) best = run;
    prev = day;
  }

  // "Today" is the device's local day; the client sends its epoch day with the request so the
  // server never has to guess a timezone for a streak that is still alive.
  const lastDay = active.length > 0 ? active[active.length - 1] : null;

  await pool.query(
    `INSERT INTO user_watch_totals (user_id, total_watch_ms, best_streak, current_streak, streak_last_day, updated_at)
     VALUES ($1, $2, $3, $4, $5, now())
     ON CONFLICT (user_id) DO UPDATE
       SET total_watch_ms = EXCLUDED.total_watch_ms,
           best_streak = EXCLUDED.best_streak,
           current_streak = EXCLUDED.current_streak,
           streak_last_day = EXCLUDED.streak_last_day,
           updated_at = now()`,
    [userId, totalWatchMs, best, run, lastDay]
  );
}

/**
 * Reads one leaderboard.
 *
 * `streak` ranks the longest run ever achieved (the "don't break it" number), while `time` ranks
 * total milliseconds. Opted-out users are filtered in SQL so they never reach a response.
 */
export async function getWatchLeaderboard(board: WatchBoard, viewerId: string | null): Promise<WatchLeaderboardEntry[]> {
  const column = board === "time" ? "total_watch_ms" : "best_streak";
  const { rows } = await pool.query<{
    user_id: string;
    username: string;
    display_name: string | null;
    avatar_updated_at: Date | null;
    total_watch_ms: string;
    best_streak: number;
  }>(
    `SELECT u.id AS user_id, u.username,
            NULLIF(pr.payload->>'name', '') AS display_name,
            a.updated_at AS avatar_updated_at,
            t.total_watch_ms, t.best_streak
     FROM user_watch_totals t
     JOIN users u ON u.id = t.user_id
     LEFT JOIN user_avatars a ON a.user_id = t.user_id
     -- The display name lives in the synced profile row, not in a users column (same source the
     -- community profile uses), so profiles and this board cannot drift apart.
     LEFT JOIN sync_records pr
       ON pr.user_id = u.id AND pr.entity_type = 'user_profile' AND pr.deleted_at IS NULL
     WHERE u.leaderboard_opt_out = false AND t.${column} > 0
     ORDER BY t.${column} DESC, u.username ASC
     LIMIT $1`,
    [TOP_N]
  );

  return rows.map((r, i) => ({
    rank: i + 1,
    username: r.username,
    displayName: r.display_name,
    avatarUrl: avatarPath(r.user_id, r.avatar_updated_at),
    ...(board === "time"
      ? { totalWatchMs: Number(r.total_watch_ms) }
      : { bestStreak: r.best_streak }),
    isSelf: viewerId !== null && r.user_id === viewerId,
  }));
}

/** The caller's own standing, plus the values to show even when they are outside the top 50. */
export async function getViewerStanding(
  board: WatchBoard,
  viewerId: string
): Promise<{ rank: number | null; value: number; username: string | null }> {
  const column = board === "time" ? "total_watch_ms" : "best_streak";
  const { rows } = await pool.query<{ rank: string | null; value: string; username: string | null }>(
    `SELECT
       (SELECT count(*) + 1 FROM user_watch_totals t2
          JOIN users u2 ON u2.id = t2.user_id
         WHERE u2.leaderboard_opt_out = false AND t2.${column} > t.${column}) AS rank,
       t.${column} AS value,
       u.username
     FROM user_watch_totals t
     JOIN users u ON u.id = t.user_id
     WHERE t.user_id = $1`,
    [viewerId]
  );
  const row = rows[0];
  if (!row) return { rank: null, value: 0, username: null };
  return {
    rank: row.rank === null ? null : Number(row.rank),
    value: Number(row.value),
    username: row.username,
  };
}

/** Hides or shows the caller on both boards. */
export async function setLeaderboardOptOut(userId: string, optOut: boolean): Promise<void> {
  await pool.query(`UPDATE users SET leaderboard_opt_out = $1 WHERE id = $2`, [optOut, userId]);
}

export async function getLeaderboardOptOut(userId: string): Promise<boolean> {
  const { rows } = await pool.query<{ leaderboard_opt_out: boolean }>(
    `SELECT leaderboard_opt_out FROM users WHERE id = $1`,
    [userId]
  );
  return rows[0]?.leaderboard_opt_out ?? false;
}
