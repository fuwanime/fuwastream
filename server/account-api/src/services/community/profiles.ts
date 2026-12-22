import { pool } from "../../db/pool.js";
import { avatarPath } from "../../lib/avatar.js";
import type { PublicProfileUpdateInput } from "../../schemas/community.js";
import { deleteFollowActivity, insertActivity } from "./activities.js";
import { listCardsByIds, listPublicListsByOwner, type CreatorDto, type ListCardDto } from "./discovery.js";
import { withTransaction } from "./tx.js";

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export interface PublicProfileDto {
  user: CreatorDto;
  bio: string;
  isPublic: boolean;
  showFollowers: boolean;
  showActivity: boolean;
  followers: number | null;
  following: number | null;
  publicLists: number;
  isFollowing: boolean;
  isSelf: boolean;
  joinedAt: number;
  lists: ListCardDto[];
}

interface ProfileRow {
  id: string;
  username: string;
  display_name: string | null;
  avatar_updated_at: Date | null;
  created_at: Date;
  bio: string;
  is_public: boolean;
  show_followers: boolean;
  show_activity: boolean;
  followers: number;
  following: number;
  public_lists: number;
  is_following: boolean;
}

const PROFILE_SELECT = `
  SELECT u.id, u.username, NULLIF(sr.payload->>'name', '') AS display_name, av.updated_at AS avatar_updated_at,
         u.created_at,
         COALESCE(p.bio, '') AS bio,
         COALESCE(p.is_public, true) AS is_public,
         COALESCE(p.show_followers, true) AS show_followers,
         COALESCE(p.show_activity, true) AS show_activity,
         (SELECT COUNT(*)::int FROM user_follows f WHERE f.following_id = u.id) AS followers,
         (SELECT COUNT(*)::int FROM user_follows f WHERE f.follower_id = u.id) AS following,
         (SELECT COUNT(*)::int FROM community_lists l WHERE l.owner_id = u.id AND l.status = 'published' AND l.visibility = 'public') AS public_lists,
         ($2::uuid IS NOT NULL AND EXISTS (
             SELECT 1 FROM user_follows f WHERE f.follower_id = $2::uuid AND f.following_id = u.id
         )) AS is_following
    FROM users u
    LEFT JOIN sync_records sr
      ON sr.user_id = u.id AND sr.entity_type = 'user_profile' AND sr.entity_key = 'profile'
    LEFT JOIN user_avatars av ON av.user_id = u.id
    LEFT JOIN community_profiles p ON p.user_id = u.id`;

function toProfile(row: ProfileRow, viewerId: string | null, lists: ListCardDto[]): PublicProfileDto {
  const isSelf = viewerId === row.id;
  const showFollowers = row.show_followers || isSelf;
  return {
    user: {
      username: row.username,
      name: row.display_name,
      avatarUrl: avatarPath(row.id, row.avatar_updated_at),
    },
    bio: row.bio,
    isPublic: row.is_public,
    showFollowers: row.show_followers,
    showActivity: row.show_activity,
    followers: showFollowers ? Number(row.followers) : null,
    following: showFollowers ? Number(row.following) : null,
    publicLists: Number(row.public_lists),
    isFollowing: Boolean(row.is_following),
    isSelf,
    joinedAt: row.created_at.getTime(),
    lists,
  };
}

/** Public profile by username; hidden profiles (is_public=false) are 404 for everyone except the owner. */
export async function getPublicProfile(
  username: string,
  viewerId: string | null
): Promise<PublicProfileDto | null> {
  const { rows } = await pool.query<ProfileRow>(
    `${PROFILE_SELECT} WHERE LOWER(u.username) = LOWER($1) LIMIT 1`,
    [username, viewerId]
  );
  const row = rows[0];
  if (!row) return null;
  if (!row.is_public && viewerId !== row.id) return null;
  const lists = await listPublicListsByOwner(row.id, viewerId, 20);
  return toProfile(row, viewerId, lists);
}

export interface MyProfileSettingsDto {
  username: string;
  bio: string;
  isPublic: boolean;
  showFollowers: boolean;
  showActivity: boolean;
}

export async function getMyProfileSettings(userId: string): Promise<MyProfileSettingsDto | null> {
  const { rows } = await pool.query<{
    username: string;
    bio: string;
    is_public: boolean;
    show_followers: boolean;
    show_activity: boolean;
  }>(
    `SELECT u.username, COALESCE(p.bio, '') AS bio, COALESCE(p.is_public, true) AS is_public,
            COALESCE(p.show_followers, true) AS show_followers, COALESCE(p.show_activity, true) AS show_activity
       FROM users u LEFT JOIN community_profiles p ON p.user_id = u.id
      WHERE u.id = $1 LIMIT 1`,
    [userId]
  );
  const row = rows[0];
  if (!row) return null;
  return {
    username: row.username,
    bio: row.bio,
    isPublic: row.is_public,
    showFollowers: row.show_followers,
    showActivity: row.show_activity,
  };
}

export async function updateMyProfileSettings(
  userId: string,
  input: PublicProfileUpdateInput
): Promise<MyProfileSettingsDto | null> {
  await pool.query(
    `INSERT INTO community_profiles (user_id, bio, is_public, show_followers, show_activity, updated_at)
     VALUES ($1, $2, $3, $4, $5, now())
     ON CONFLICT (user_id) DO UPDATE
       SET bio = $2, is_public = $3, show_followers = $4, show_activity = $5, updated_at = now()`,
    [
      userId,
      input.bio ?? "",
      input.isPublic ?? true,
      input.showFollowers ?? true,
      input.showActivity ?? true,
    ]
  );
  return getMyProfileSettings(userId);
}

/** Reads current settings so omitted fields keep their existing values instead of resetting to defaults. */
export async function patchMyProfileSettings(
  userId: string,
  input: PublicProfileUpdateInput
): Promise<MyProfileSettingsDto | null> {
  const current = await getMyProfileSettings(userId);
  if (!current) return null;
  return updateMyProfileSettings(userId, {
    bio: input.bio !== undefined ? input.bio : current.bio,
    isPublic: input.isPublic !== undefined ? input.isPublic : current.isPublic,
    showFollowers: input.showFollowers !== undefined ? input.showFollowers : current.showFollowers,
    showActivity: input.showActivity !== undefined ? input.showActivity : current.showActivity,
  });
}

export type FollowResult =
  | { ok: true; following: boolean; followers: number }
  | { ok: false; error: "not_found" | "cannot_follow_self" };

/** Idempotent follow/unfollow with explicit followed_user activity bookkeeping. */
export async function setFollow(
  viewerId: string,
  username: string,
  follow: boolean
): Promise<FollowResult> {
  const target = await pool.query<{ id: string; is_public: boolean }>(
    `SELECT u.id, COALESCE(p.is_public, true) AS is_public
       FROM users u LEFT JOIN community_profiles p ON p.user_id = u.id
      WHERE LOWER(u.username) = LOWER($1) LIMIT 1`,
    [username]
  );
  const row = target.rows[0];
  if (!row) return { ok: false, error: "not_found" };
  if (row.id === viewerId) return { ok: false, error: "cannot_follow_self" };
  if (!row.is_public) return { ok: false, error: "not_found" };

  return withTransaction(async (client) => {
    if (follow) {
      const inserted = await client.query(
        `INSERT INTO user_follows (follower_id, following_id) VALUES ($1, $2)
         ON CONFLICT (follower_id, following_id) DO NOTHING`,
        [viewerId, row.id]
      );
      if ((inserted.rowCount ?? 0) > 0) {
        await insertActivity(client, { actorId: viewerId, type: "followed_user", targetUserId: row.id });
      }
    } else {
      const removed = await client.query(
        `DELETE FROM user_follows WHERE follower_id = $1 AND following_id = $2`,
        [viewerId, row.id]
      );
      if ((removed.rowCount ?? 0) > 0) {
        await deleteFollowActivity(client, viewerId, row.id);
      }
    }
    const { rows } = await client.query<{ count: number }>(
      `SELECT COUNT(*)::int AS count FROM user_follows WHERE following_id = $1`,
      [row.id]
    );
    return { ok: true as const, following: follow, followers: Number(rows[0]?.count ?? 0) };
  });
}

export interface FollowUserDto {
  user: CreatorDto;
  followedAt: number;
  isFollowing: boolean;
}

export type FollowListResult =
  | { ok: true; items: FollowUserDto[]; hasMore: boolean; nextCursor: string | null }
  | { ok: false; error: "not_found" | "invalid_cursor" };

interface FollowRow {
  username: string;
  user_id: string;
  display_name: string | null;
  avatar_updated_at: Date | null;
  created_at: Date;
  created_at_ts: string;
  is_following: boolean;
}

export async function listFollows(options: {
  username: string;
  kind: "followers" | "following";
  viewerId: string | null;
  limit: number;
  cursor?: string;
}): Promise<FollowListResult> {
  const target = await pool.query<{ id: string; is_public: boolean; show_followers: boolean }>(
    `SELECT u.id, COALESCE(p.is_public, true) AS is_public, COALESCE(p.show_followers, true) AS show_followers
       FROM users u LEFT JOIN community_profiles p ON p.user_id = u.id
      WHERE LOWER(u.username) = LOWER($1) LIMIT 1`,
    [options.username]
  );
  const owner = target.rows[0];
  if (!owner) return { ok: false, error: "not_found" };
  const isSelf = options.viewerId === owner.id;
  if (!isSelf && (!owner.is_public || !owner.show_followers)) return { ok: false, error: "not_found" };

  let cursor: { ts: string; id: string } | null = null;
  if (options.cursor) {
    const sep = options.cursor.lastIndexOf("|");
    const ts = sep > 0 ? options.cursor.slice(0, sep) : "";
    const id = sep > 0 ? options.cursor.slice(sep + 1) : "";
    if (!UUID_RE.test(id) || Number.isNaN(Date.parse(ts))) return { ok: false, error: "invalid_cursor" };
    cursor = { ts, id };
  }

  const selfJoin = options.kind === "followers" ? "f.follower_id" : "f.following_id";
  const targetJoin = options.kind === "followers" ? "f.following_id" : "f.follower_id";
  const params: unknown[] = [owner.id, options.viewerId];
  let cursorSql = "";
  if (cursor) {
    params.push(cursor.ts, cursor.id);
    cursorSql = `AND (f.created_at, ${selfJoin}) < ($${params.length - 1}::timestamptz, $${params.length}::uuid)`;
  }
  params.push(options.limit + 1);
  const { rows } = await pool.query<FollowRow>(
    `SELECT u.username, u.id AS user_id, NULLIF(sr.payload->>'name', '') AS display_name, av.updated_at AS avatar_updated_at,
            f.created_at, f.created_at::text AS created_at_ts,
            ($2::uuid IS NOT NULL AND EXISTS (
               SELECT 1 FROM user_follows vf WHERE vf.follower_id = $2::uuid AND vf.following_id = u.id
            )) AS is_following
       FROM user_follows f
       JOIN users u ON u.id = ${selfJoin}
       LEFT JOIN sync_records sr ON sr.user_id = u.id AND sr.entity_type = 'user_profile' AND sr.entity_key = 'profile'
       LEFT JOIN user_avatars av ON av.user_id = u.id
      WHERE ${targetJoin} = $1 ${cursorSql}
      ORDER BY f.created_at DESC, ${selfJoin} DESC
      LIMIT $${params.length}`,
    params
  );
  const page = rows.slice(0, options.limit);
  const hasMore = rows.length > options.limit;
  const last = page[page.length - 1];
  return {
    ok: true,
    items: page.map((r) => ({
      user: { username: r.username, name: r.display_name, avatarUrl: avatarPath(r.user_id, r.avatar_updated_at) },
      followedAt: r.created_at.getTime(),
      isFollowing: Boolean(r.is_following),
    })),
    hasMore,
    nextCursor: hasMore && last ? `${last.created_at_ts}|${last.user_id}` : null,
  };
}

export type ActivityType = "published_collection" | "liked_collection" | "followed_user";

export interface ActivityDto {
  id: string;
  type: ActivityType;
  createdAt: number;
  actor: CreatorDto;
  list: ListCardDto | null;
  targetUser: CreatorDto | null;
}

export type ActivityFeedResult =
  | { ok: true; items: ActivityDto[]; hasMore: boolean; nextCursor: string | null }
  | { ok: false; error: "invalid_cursor" | "auth_required" };

interface ActivityRow {
  id: string;
  type: ActivityType;
  created_at: Date;
  created_at_ts: string;
  actor_id: string;
  actor_username: string;
  actor_display_name: string | null;
  actor_avatar_updated_at: Date | null;
  target_list_id: string | null;
  target_user_id: string | null;
  target_username: string | null;
  target_display_name: string | null;
  target_avatar_updated_at: Date | null;
}

/**
 * Chronological explicit-activity feed with privacy filtering:
 * hidden profiles/activity are excluded, list events only show while the list is public + published,
 * follow events hide when the followed account made its profile private.
 */
export async function listActivityFeed(options: {
  scope: "global" | "following";
  viewerId: string | null;
  limit: number;
  cursor?: string;
}): Promise<ActivityFeedResult> {
  if (options.scope === "following" && !options.viewerId) return { ok: false, error: "auth_required" };

  let cursor: { ts: string; id: string } | null = null;
  if (options.cursor) {
    const sep = options.cursor.lastIndexOf("|");
    const ts = sep > 0 ? options.cursor.slice(0, sep) : "";
    const id = sep > 0 ? options.cursor.slice(sep + 1) : "";
    if (!UUID_RE.test(id) || Number.isNaN(Date.parse(ts))) return { ok: false, error: "invalid_cursor" };
    cursor = { ts, id };
  }

  const params: unknown[] = [options.limit + 1];
  let extra = "";
  if (options.scope === "following") {
    params.push(options.viewerId);
    extra += ` AND a.actor_id IN (SELECT following_id FROM user_follows WHERE follower_id = $${params.length}::uuid)`;
  }
  if (cursor) {
    params.push(cursor.ts, cursor.id);
    extra += ` AND (a.created_at, a.id) < ($${params.length - 1}::timestamptz, $${params.length}::uuid)`;
  }
  const { rows } = await pool.query<ActivityRow>(
    `SELECT a.id, a.type, a.created_at, a.created_at::text AS created_at_ts,
            a.actor_id, au.username AS actor_username, NULLIF(ars.payload->>'name', '') AS actor_display_name,
            aav.updated_at AS actor_avatar_updated_at,
            a.target_list_id, a.target_user_id,
            tu.username AS target_username, NULLIF(turs.payload->>'name', '') AS target_display_name,
            tav.updated_at AS target_avatar_updated_at
       FROM community_activities a
       JOIN users au ON au.id = a.actor_id
       LEFT JOIN sync_records ars ON ars.user_id = a.actor_id AND ars.entity_type = 'user_profile' AND ars.entity_key = 'profile'
       LEFT JOIN user_avatars aav ON aav.user_id = a.actor_id
       LEFT JOIN community_profiles ap ON ap.user_id = a.actor_id
       LEFT JOIN community_lists l ON l.id = a.target_list_id
       LEFT JOIN users tu ON tu.id = a.target_user_id
       LEFT JOIN sync_records turs ON turs.user_id = a.target_user_id AND turs.entity_type = 'user_profile' AND turs.entity_key = 'profile'
       LEFT JOIN user_avatars tav ON tav.user_id = a.target_user_id
       LEFT JOIN community_profiles tp ON tp.user_id = a.target_user_id
      WHERE COALESCE(ap.is_public, true)
        AND COALESCE(ap.show_activity, true)
        AND (
          (a.type IN ('published_collection', 'liked_collection')
            AND l.id IS NOT NULL AND l.status = 'published' AND l.visibility = 'public')
          OR (a.type = 'followed_user' AND tu.id IS NOT NULL AND COALESCE(tp.is_public, true))
        )
        ${extra}
      ORDER BY a.created_at DESC, a.id DESC
      LIMIT $1`,
    params
  );
  const page = rows.slice(0, options.limit);
  const hasMore = rows.length > options.limit;
  const last = page[page.length - 1];
  const listIds = Array.from(
    new Set(page.map((r) => r.target_list_id).filter((id): id is string => typeof id === "string"))
  );
  const cards = await listCardsByIds(listIds, options.viewerId);
  const items: ActivityDto[] = [];
  for (const row of page) {
    if (row.type === "followed_user") {
      if (!row.target_username) continue;
      items.push({
        id: row.id,
        type: row.type,
        createdAt: row.created_at.getTime(),
        actor: {
          username: row.actor_username,
          name: row.actor_display_name,
          avatarUrl: avatarPath(row.actor_id, row.actor_avatar_updated_at),
        },
        list: null,
        targetUser: {
          username: row.target_username,
          name: row.target_display_name,
          avatarUrl: row.target_user_id ? avatarPath(row.target_user_id, row.target_avatar_updated_at) : null,
        },
      });
    } else {
      const list = row.target_list_id ? cards.get(row.target_list_id) : undefined;
      if (!list) continue;
      items.push({
        id: row.id,
        type: row.type,
        createdAt: row.created_at.getTime(),
        actor: {
          username: row.actor_username,
          name: row.actor_display_name,
          avatarUrl: avatarPath(row.actor_id, row.actor_avatar_updated_at),
        },
        list,
        targetUser: null,
      });
    }
  }
  return {
    ok: true,
    items,
    hasMore,
    nextCursor: hasMore && last ? `${last.created_at_ts}|${last.id}` : null,
  };
}
