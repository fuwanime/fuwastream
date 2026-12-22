import { pool } from "../../db/pool.js";
import { isAdminUser } from "./moderation.js";

/** Records one share-page visit (daily aggregate only; no IP, user agent or per-visitor rows). */
export async function recordShareVisit(slug: string): Promise<boolean> {
  const list = await pool.query<{ id: string }>(
    `SELECT id FROM community_lists
      WHERE slug = $1 AND status = 'published' AND visibility IN ('public', 'unlisted')
      LIMIT 1`,
    [slug]
  );
  const row = list.rows[0];
  if (!row) return false;
  await pool.query(
    `INSERT INTO community_share_visits (list_id, day, visits)
     VALUES ($1, (now() AT TIME ZONE 'UTC')::date, 1)
     ON CONFLICT (list_id, day) DO UPDATE SET visits = community_share_visits.visits + 1`,
    [row.id]
  );
  return true;
}

export interface ListAnalyticsDto {
  totalVisits: number;
  visits7d: number;
  visits30d: number;
  daily: { day: string; visits: number }[];
}

/** Owner/admin analytics for one list; null when the list doesn't exist or the caller may neither own nor moderate it. */
export async function getListAnalytics(
  viewerId: string,
  listId: string
): Promise<ListAnalyticsDto | null> {
  const owned = await pool.query<{ owner_id: string }>(
    `SELECT owner_id FROM community_lists WHERE id = $1 LIMIT 1`,
    [listId]
  );
  const row = owned.rows[0];
  if (!row) return null;
  if (row.owner_id !== viewerId && !(await isAdminUser(viewerId))) return null;

  const today = `(now() AT TIME ZONE 'UTC')::date`;
  const totals = await pool.query<{ total: number; d7: number; d30: number }>(
    `SELECT COALESCE(SUM(visits), 0)::int AS total,
            COALESCE(SUM(visits) FILTER (WHERE day >= ${today} - 6), 0)::int AS d7,
            COALESCE(SUM(visits) FILTER (WHERE day >= ${today} - 29), 0)::int AS d30
       FROM community_share_visits WHERE list_id = $1`,
    [listId]
  );
  const daily = await pool.query<{ day: string; visits: number }>(
    `SELECT day::text AS day, visits FROM community_share_visits
      WHERE list_id = $1 AND day >= ${today} - 13
      ORDER BY day ASC`,
    [listId]
  );
  const t = totals.rows[0];
  return {
    totalVisits: Number(t?.total ?? 0),
    visits7d: Number(t?.d7 ?? 0),
    visits30d: Number(t?.d30 ?? 0),
    daily: daily.rows.map((r) => ({ day: r.day, visits: Number(r.visits) })),
  };
}

export interface AdminOverviewDto {
  metrics: {
    pendingReports: number;
    publicLists: number;
    newLists7d: number;
    wecu: number;
    likes7d: number;
    saves7d: number;
    follows7d: number;
    visitsTotal: number;
    visits7d: number;
  };
  topLists: {
    id: string;
    slug: string;
    title: string;
    ownerUsername: string;
    visibility: string;
    status: string;
    likeCount: number;
    saveCount: number;
    visitsTotal: number;
    visits7d: number;
  }[];
}

/** Admin dashboard metrics (PRD §13: WECU + supporting metrics + external preview visits). */
export async function getAdminOverview(): Promise<AdminOverviewDto> {
  const today = `(now() AT TIME ZONE 'UTC')::date`;
  const { rows } = await pool.query<{
    pending_reports: number;
    public_lists: number;
    new_lists_7d: number;
    wecu: number;
    likes_7d: number;
    saves_7d: number;
    follows_7d: number;
    visits_total: number;
    visits_7d: number;
  }>(
    `SELECT
       (SELECT COUNT(*)::int FROM community_reports WHERE status = 'pending') AS pending_reports,
       (SELECT COUNT(*)::int FROM community_lists WHERE status = 'published' AND visibility = 'public') AS public_lists,
       (SELECT COUNT(*)::int FROM community_lists
         WHERE status = 'published' AND visibility = 'public' AND created_at >= now() - interval '7 days') AS new_lists_7d,
       (SELECT COUNT(DISTINCT actor_id)::int FROM (
          SELECT owner_id AS actor_id FROM community_lists
            WHERE status = 'published' AND visibility = 'public' AND created_at >= now() - interval '7 days'
          UNION
          SELECT user_id FROM community_list_likes WHERE liked_at >= now() - interval '7 days'
          UNION
          SELECT user_id FROM community_list_saves WHERE saved_at >= now() - interval '7 days'
          UNION
          SELECT follower_id FROM user_follows WHERE created_at >= now() - interval '7 days'
        ) acts) AS wecu,
       (SELECT COUNT(*)::int FROM community_list_likes WHERE liked_at >= now() - interval '7 days') AS likes_7d,
       (SELECT COUNT(*)::int FROM community_list_saves WHERE saved_at >= now() - interval '7 days') AS saves_7d,
       (SELECT COUNT(*)::int FROM user_follows WHERE created_at >= now() - interval '7 days') AS follows_7d,
       (SELECT COALESCE(SUM(visits), 0)::int FROM community_share_visits) AS visits_total,
       (SELECT COALESCE(SUM(visits), 0)::int FROM community_share_visits WHERE day >= ${today} - 6) AS visits_7d`
  );
  const m = rows[0];
  const top = await pool.query<{
    id: string;
    slug: string;
    title: string;
    owner_username: string;
    visibility: string;
    status: string;
    like_count: number;
    save_count: number;
    visits_total: number;
    visits_7d: number;
  }>(
    `SELECT l.id, l.slug, l.title, u.username AS owner_username, l.visibility, l.status, l.like_count, l.save_count,
            COALESCE(v.total, 0)::int AS visits_total, COALESCE(v.d7, 0)::int AS visits_7d
       FROM community_lists l
       JOIN users u ON u.id = l.owner_id
       LEFT JOIN (
         SELECT list_id, SUM(visits) AS total, SUM(visits) FILTER (WHERE day >= ${today} - 6) AS d7
           FROM community_share_visits GROUP BY list_id
       ) v ON v.list_id = l.id
      WHERE l.status = 'published' AND l.visibility = 'public'
      ORDER BY (COALESCE(v.total, 0) + l.like_count * 2 + l.save_count * 3) DESC, l.updated_at DESC
      LIMIT 10`
  );
  return {
    metrics: {
      pendingReports: Number(m?.pending_reports ?? 0),
      publicLists: Number(m?.public_lists ?? 0),
      newLists7d: Number(m?.new_lists_7d ?? 0),
      wecu: Number(m?.wecu ?? 0),
      likes7d: Number(m?.likes_7d ?? 0),
      saves7d: Number(m?.saves_7d ?? 0),
      follows7d: Number(m?.follows_7d ?? 0),
      visitsTotal: Number(m?.visits_total ?? 0),
      visits7d: Number(m?.visits_7d ?? 0),
    },
    topLists: top.rows.map((r) => ({
      id: r.id,
      slug: r.slug,
      title: r.title,
      ownerUsername: r.owner_username,
      visibility: r.visibility,
      status: r.status,
      likeCount: Number(r.like_count),
      saveCount: Number(r.save_count),
      visitsTotal: Number(r.visits_total),
      visits7d: Number(r.visits_7d),
    })),
  };
}
