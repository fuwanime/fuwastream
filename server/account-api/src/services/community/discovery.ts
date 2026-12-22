import { pool } from "../../db/pool.js";
import { avatarPath } from "../../lib/avatar.js";
import type { ListSort } from "../../schemas/community.js";

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export interface CreatorDto {
  username: string;
  name: string | null;
  avatarUrl: string | null;
}

export interface ListCardDto {
  id: string;
  slug: string;
  title: string;
  description: string;
  category: string;
  itemCount: number;
  previewPosters: string[];
  mediaTypes: string[];
  likeCount: number;
  saveCount: number;
  liked: boolean;
  saved: boolean;
  creator: CreatorDto;
  publishedAt: number;
  updatedAt: number;
}

export interface ListItemDto {
  id: string;
  mediaType: string;
  canonicalKey: string;
  title: string;
  sourceKey: string | null;
  sourceId: string | null;
  posterUrl: string | null;
  note: string | null;
  position: number;
}

export interface ListDetailDto extends ListCardDto {
  visibility: string;
  status: string;
  version?: number;
  items: ListItemDto[];
}

export interface ListCardRow {
  id: string;
  owner_id: string;
  slug: string;
  title: string;
  description: string;
  category: string;
  visibility: string;
  status: string;
  version: number;
  like_count: number;
  save_count: number;
  published_at: Date;
  updated_at: Date;
  username: string;
  display_name: string | null;
  avatar_updated_at: Date | null;
  item_count: number;
  preview_posters: string[] | null;
  media_types: string[] | null;
  liked: boolean;
  saved: boolean;
  published_at_ts: string;
}

interface ItemRow {
  id: string;
  media_type: string;
  canonical_key: string;
  title_snapshot: string;
  source_key: string | null;
  source_id: string | null;
  poster_url: string | null;
  note: string | null;
  position: number;
}

/** Escapes LIKE wildcards so a search query is matched literally (Postgres `ESCAPE '\'`). */
export function escapeLike(value: string): string {
  return value.replace(/[\\%_]/g, (match) => `\\${match}`);
}

function cardColumns(viewerParam: string): string {
  return `l.id, l.owner_id, l.slug, l.title, l.description, l.category, l.visibility, l.status, l.version,
          l.like_count, l.save_count, l.published_at, l.updated_at,
          l.published_at::text AS published_at_ts,
          u.username, NULLIF(sr.payload->>'name', '') AS display_name, av.updated_at AS avatar_updated_at,
          (SELECT COUNT(*)::int FROM community_list_items i WHERE i.list_id = l.id) AS item_count,
          ARRAY(SELECT i.poster_url FROM community_list_items i
                 WHERE i.list_id = l.id AND i.poster_url IS NOT NULL
                 ORDER BY i.position ASC LIMIT 4) AS preview_posters,
          ARRAY(SELECT DISTINCT i.media_type FROM community_list_items i
                 WHERE i.list_id = l.id ORDER BY i.media_type) AS media_types,
          (${viewerParam}::uuid IS NOT NULL AND EXISTS (
              SELECT 1 FROM community_list_likes kl WHERE kl.list_id = l.id AND kl.user_id = ${viewerParam}::uuid
          )) AS liked,
          (${viewerParam}::uuid IS NOT NULL AND EXISTS (
              SELECT 1 FROM community_list_saves ks WHERE ks.list_id = l.id AND ks.user_id = ${viewerParam}::uuid
          )) AS saved`;
}

const CARD_FROM = `FROM community_lists l
  JOIN users u ON u.id = l.owner_id
  LEFT JOIN sync_records sr
    ON sr.user_id = l.owner_id AND sr.entity_type = 'user_profile' AND sr.entity_key = 'profile'
  LEFT JOIN user_avatars av ON av.user_id = l.owner_id`;

export function toListCard(row: ListCardRow): ListCardDto {
  return {
    id: row.id,
    slug: row.slug,
    title: row.title,
    description: row.description,
    category: row.category,
    itemCount: Number(row.item_count),
    previewPosters: row.preview_posters ?? [],
    mediaTypes: row.media_types ?? [],
    likeCount: Number(row.like_count),
    saveCount: Number(row.save_count),
    liked: Boolean(row.liked),
    saved: Boolean(row.saved),
    creator: {
      username: row.username,
      name: row.display_name,
      avatarUrl: avatarPath(row.owner_id, row.avatar_updated_at),
    },
    publishedAt: row.published_at.getTime(),
    updatedAt: row.updated_at.getTime(),
  };
}

function toListItem(row: ItemRow): ListItemDto {
  return {
    id: row.id,
    mediaType: row.media_type,
    canonicalKey: row.canonical_key,
    title: row.title_snapshot,
    sourceKey: row.source_key,
    sourceId: row.source_id,
    posterUrl: row.poster_url,
    note: row.note,
    position: row.position,
  };
}

function parseTsIdCursor(raw: string): { ts: string; id: string } | null {
  const sep = raw.lastIndexOf("|");
  if (sep <= 0) return null;
  const ts = raw.slice(0, sep);
  const id = raw.slice(sep + 1);
  if (!UUID_RE.test(id) || Number.isNaN(Date.parse(ts))) return null;
  return { ts, id };
}

export type FeedCursor =
  | { sort: "newest"; ts: string; id: string }
  | { sort: "most_saved"; saveCount: number; ts: string; id: string }
  | { sort: "trending"; score: string; ts: string; id: string };

/** Parses the opaque cursor belonging to each sort; null means the cursor is invalid. */
export function parseFeedCursor(sort: ListSort, raw: string): FeedCursor | null {
  const parts = raw.split("|");
  if (sort === "newest") {
    const parsed = parseTsIdCursor(raw);
    return parsed ? { sort, ...parsed } : null;
  }
  if (sort === "most_saved") {
    if (parts.length !== 3) return null;
    const [countRaw, ts, id] = parts;
    if (!/^\d+$/.test(countRaw) || !UUID_RE.test(id) || Number.isNaN(Date.parse(ts))) return null;
    return { sort, saveCount: Number(countRaw), ts, id };
  }
  if (parts.length !== 3) return null;
  const [score, ts, id] = parts;
  if (!/^-?\d+(\.\d+)?([eE][+-]?\d+)?$/.test(score) || !Number.isFinite(Number(score))) return null;
  if (!UUID_RE.test(id) || Number.isNaN(Date.parse(ts))) return null;
  return { sort, score, ts, id };
}

export interface FeedOptions {
  sort: ListSort;
  category?: string;
  mediaType?: string;
  q?: string;
  limit: number;
  cursor?: string;
  viewerId: string | null;
}

export type FeedResult =
  | { ok: true; items: ListCardDto[]; hasMore: boolean; nextCursor: string | null }
  | { ok: false; error: "invalid_cursor" };

/** Public discovery feed: only `visibility = public AND status = published`, keyset paginated. */
export async function listFeed(options: FeedOptions): Promise<FeedResult> {
  let cursor: FeedCursor | null = null;
  if (options.cursor) {
    cursor = parseFeedCursor(options.sort, options.cursor);
    if (!cursor) return { ok: false, error: "invalid_cursor" };
  }

  const params: unknown[] = [options.viewerId];
  const where: string[] = ["l.visibility = 'public'", "l.status = 'published'"];
  if (options.category) {
    params.push(options.category);
    where.push(`l.category = $${params.length}`);
  }
  if (options.mediaType) {
    params.push(options.mediaType);
    where.push(
      `EXISTS (SELECT 1 FROM community_list_items mi WHERE mi.list_id = l.id AND mi.media_type = $${params.length})`
    );
  }
  if (options.q) {
    params.push(`%${escapeLike(options.q)}%`);
    where.push(`(l.title ILIKE $${params.length} ESCAPE '\\' OR l.description ILIKE $${params.length} ESCAPE '\\')`);
  }

  let rows: ListCardRow[];

  if (options.sort === "trending") {
    if (cursor && cursor.sort === "trending") {
      params.push(cursor.score, cursor.ts, cursor.id);
      const scoreIdx = params.length - 2;
      const tsIdx = params.length - 1;
      const idIdx = params.length;
      const innerWhere = where.join(" AND ");
      const sql = `
        SELECT t.*, t.trend_score::text AS trend_score_text
          FROM (
            SELECT ${cardColumns("$1")},
                   ((l.like_count * 2 + l.save_count * 3)::double precision /
                     POWER(GREATEST(0, EXTRACT(EPOCH FROM (now() - l.published_at)) / 3600.0) + 2, 1.5)) AS trend_score
              ${CARD_FROM}
             WHERE ${innerWhere}
          ) t
         WHERE (t.trend_score, t.published_at, t.id) < ($${scoreIdx}::double precision, $${tsIdx}::timestamptz, $${idIdx}::uuid)
         ORDER BY t.trend_score DESC, t.published_at DESC, t.id DESC
         LIMIT $${params.length + 1}`;
      params.push(options.limit + 1);
      rows = (await pool.query<ListCardRow & { trend_score_text: string }>(sql, params)).rows;
      const page = rows.slice(0, options.limit);
      const hasMore = rows.length > options.limit;
      const last = page[page.length - 1] as (ListCardRow & { trend_score_text?: string }) | undefined;
      return {
        ok: true,
        items: page.map(toListCard),
        hasMore,
        nextCursor:
          hasMore && last?.trend_score_text
            ? `${last.trend_score_text}|${last.published_at_ts}|${last.id}`
            : null,
      };
    }
    const innerWhere = where.join(" AND ");
    const sql = `
      SELECT t.*, t.trend_score::text AS trend_score_text
        FROM (
          SELECT ${cardColumns("$1")},
                 ((l.like_count * 2 + l.save_count * 3)::double precision /
                   POWER(GREATEST(0, EXTRACT(EPOCH FROM (now() - l.published_at)) / 3600.0) + 2, 1.5)) AS trend_score
            ${CARD_FROM}
           WHERE ${innerWhere}
        ) t
       ORDER BY t.trend_score DESC, t.published_at DESC, t.id DESC
       LIMIT $${params.length + 1}`;
    params.push(options.limit + 1);
    rows = (await pool.query<ListCardRow & { trend_score_text: string }>(sql, params)).rows;
    const page = rows.slice(0, options.limit);
    const hasMore = rows.length > options.limit;
    const last = page[page.length - 1] as (ListCardRow & { trend_score_text?: string }) | undefined;
    return {
      ok: true,
      items: page.map(toListCard),
      hasMore,
      nextCursor:
        hasMore && last?.trend_score_text ? `${last.trend_score_text}|${last.published_at_ts}|${last.id}` : null,
    };
  }

  // newest / most_saved: exact keyset on stored columns.
  if (cursor && cursor.sort === "most_saved" && options.sort === "most_saved") {
    params.push(cursor.saveCount, cursor.ts, cursor.id);
    const idx = params.length;
    where.push(`(l.save_count, l.published_at, l.id) < ($${idx - 2}::int, $${idx - 1}::timestamptz, $${idx}::uuid)`);
  } else if (cursor && cursor.sort === "newest" && options.sort === "newest") {
    params.push(cursor.ts, cursor.id);
    const idx = params.length;
    where.push(`(l.published_at, l.id) < ($${idx - 1}::timestamptz, $${idx}::uuid)`);
  }
  const order =
    options.sort === "most_saved"
      ? "ORDER BY l.save_count DESC, l.published_at DESC, l.id DESC"
      : "ORDER BY l.published_at DESC, l.id DESC";
  params.push(options.limit + 1);
  const sql = `SELECT ${cardColumns("$1")} ${CARD_FROM} WHERE ${where.join(" AND ")} ${order} LIMIT $${params.length}`;
  rows = (await pool.query<ListCardRow>(sql, params)).rows;
  const page = rows.slice(0, options.limit);
  const hasMore = rows.length > options.limit;
  const last = page[page.length - 1];
  let nextCursor: string | null = null;
  if (hasMore && last) {
    nextCursor =
      options.sort === "most_saved"
        ? `${last.save_count}|${last.published_at_ts}|${last.id}`
        : `${last.published_at_ts}|${last.id}`;
  }
  return { ok: true, items: page.map(toListCard), hasMore, nextCursor };
}

async function fetchItems(listId: string): Promise<ListItemDto[]> {
  const { rows } = await pool.query<ItemRow>(
    `SELECT id, media_type, canonical_key, title_snapshot, source_key, source_id, poster_url, note, position
       FROM community_list_items WHERE list_id = $1 ORDER BY position ASC, id ASC`,
    [listId]
  );
  return rows.map(toListItem);
}

function buildDetail(row: ListCardRow, viewerId: string | null, items: ListItemDto[]): ListDetailDto {
  const card = toListCard(row);
  const isOwner = viewerId !== null && viewerId === row.owner_id;
  const detail: ListDetailDto = {
    ...card,
    visibility: row.visibility,
    status: row.status,
    items,
  };
  if (isOwner) detail.version = row.version;
  return detail;
}

/** Public/slug detail with the contract's 404 rule for private or hidden lists owned by someone else. */
export async function getListDetailBySlug(slug: string, viewerId: string | null): Promise<ListDetailDto | null> {
  const { rows } = await pool.query<ListCardRow>(
    `SELECT ${cardColumns("$1")} ${CARD_FROM} WHERE l.slug = $2 LIMIT 1`,
    [viewerId, slug]
  );
  const row = rows[0];
  if (!row) return null;
  const isOwner = viewerId !== null && viewerId === row.owner_id;
  if (!isOwner && (row.status !== "published" || row.visibility === "private")) return null;
  return buildDetail(row, viewerId, await fetchItems(row.id));
}

/** Owner-scoped detail used by create/edit responses; always allowed for the owner (any visibility/status). */
export async function getListDetailById(id: string, viewerId: string): Promise<ListDetailDto | null> {
  const { rows } = await pool.query<ListCardRow>(
    `SELECT ${cardColumns("$1")} ${CARD_FROM} WHERE l.id = $2 LIMIT 1`,
    [viewerId, id]
  );
  const row = rows[0];
  if (!row) return null;
  if (row.owner_id !== viewerId) {
    if (row.status !== "published" || row.visibility === "private") return null;
  }
  return buildDetail(row, viewerId, await fetchItems(row.id));
}

export interface OwnListCardDto extends ListCardDto {
  visibility: string;
  status: string;
  version: number;
}

export type OwnListsResult =
  | { ok: true; items: OwnListCardDto[]; hasMore: boolean; nextCursor: string | null }
  | { ok: false; error: "invalid_cursor" };

export async function listMyLists(
  ownerId: string,
  limit: number,
  cursorRaw?: string
): Promise<OwnListsResult> {
  let cursor: { ts: string; id: string } | null = null;
  if (cursorRaw) {
    cursor = parseTsIdCursor(cursorRaw);
    if (!cursor) return { ok: false, error: "invalid_cursor" };
  }
  const params: unknown[] = [ownerId];
  let cursorSql = "";
  if (cursor) {
    params.push(cursor.ts, cursor.id);
    cursorSql = `AND (l.updated_at, l.id) < ($${params.length - 1}::timestamptz, $${params.length}::uuid)`;
  }
  params.push(limit + 1);
  const { rows } = await pool.query<ListCardRow>(
    `SELECT ${cardColumns("$1")} ${CARD_FROM}
      WHERE l.owner_id = $1 ${cursorSql}
      ORDER BY l.updated_at DESC, l.id DESC
      LIMIT $${params.length}`,
    params
  );
  const page = rows.slice(0, limit);
  const hasMore = rows.length > limit;
  const last = page[page.length - 1];
  const items = page.map((row) => ({
    ...toListCard(row),
    visibility: row.visibility,
    status: row.status,
    version: row.version,
  }));
  return {
    ok: true,
    items,
    hasMore,
    nextCursor: hasMore && last ? `${last.updated_at.toISOString()}|${last.id}` : null,
  };
}

export async function listSavedLists(
  viewerId: string,
  limit: number,
  cursorRaw?: string
): Promise<FeedResult> {
  let cursor: { ts: string; id: string } | null = null;
  if (cursorRaw) {
    cursor = parseTsIdCursor(cursorRaw);
    if (!cursor) return { ok: false, error: "invalid_cursor" };
  }
  const params: unknown[] = [viewerId];
  let cursorSql = "";
  if (cursor) {
    params.push(cursor.ts, cursor.id);
    cursorSql = `AND (s.saved_at, l.id) < ($${params.length - 1}::timestamptz, $${params.length}::uuid)`;
  }
  params.push(limit + 1);
  const { rows } = await pool.query<ListCardRow & { saved_at_ts: string }>(
    `SELECT ${cardColumns("$1")}, s.saved_at::text AS saved_at_ts
       ${CARD_FROM}
       JOIN community_list_saves s ON s.list_id = l.id AND s.user_id = $1
      WHERE (l.owner_id = $1 OR (l.status = 'published' AND l.visibility IN ('public', 'unlisted')))
        ${cursorSql}
      ORDER BY s.saved_at DESC, l.id DESC
      LIMIT $${params.length}`,
    params
  );
  const page = rows.slice(0, limit);
  const hasMore = rows.length > limit;
  const last = page[page.length - 1];
  return {
    ok: true,
    items: page.map((r) => ({ ...toListCard(r), saved: true })),
    hasMore,
    nextCursor: hasMore && last ? `${last.saved_at_ts}|${last.id}` : null,
  };
  }

  /** Public published lists owned by [ownerId], newest first (used by public profile pages). */
  export async function listPublicListsByOwner(
  ownerId: string,
  viewerId: string | null,
  limit = 20
  ): Promise<ListCardDto[]> {
  const { rows } = await pool.query<ListCardRow>(
  `SELECT ${cardColumns("$2")} ${CARD_FROM}
    WHERE l.owner_id = $1 AND l.status = 'published' AND l.visibility = 'public'
    ORDER BY l.published_at DESC, l.id DESC
    LIMIT $3`,
  [ownerId, viewerId, limit]
  );
  return rows.map(toListCard);
  }

  /** Batch-loads public published list cards by id for the activity feed. */
  export async function listCardsByIds(
  ids: string[],
  viewerId: string | null
  ): Promise<Map<string, ListCardDto>> {
  if (ids.length === 0) return new Map();
  const { rows } = await pool.query<ListCardRow>(
  `SELECT ${cardColumns("$2")} ${CARD_FROM}
    WHERE l.id = ANY($1::uuid[]) AND l.status = 'published' AND l.visibility = 'public'`,
  [ids, viewerId]
  );
  return new Map(rows.map((row) => [row.id, toListCard(row)]));
  }
