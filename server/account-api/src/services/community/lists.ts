import type { PoolClient } from "pg";
import { pool } from "../../db/pool.js";
import {
  normalizeCommunityItems,
  type CommunityItemInput,
  type ListVisibility,
  type NormalizedCommunityItem,
} from "../../schemas/community.js";
import { insertActivity } from "./activities.js";
import { getListDetailById, type ListDetailDto } from "./discovery.js";
import { generateSlug } from "./slugs.js";
import { withTransaction } from "./tx.js";

export interface CreateListInput {
  title: string;
  description: string;
  category: string;
  visibility: ListVisibility;
  clientRef?: string;
  items: CommunityItemInput[];
}

export type CreateListResult =
  | { ok: true; status: 201 | 200; detail: ListDetailDto }
  | { ok: false; error: "duplicate_item" };

export type UpdateListResult =
  | { ok: true; detail: ListDetailDto }
  | { ok: false; error: "not_found" | "version_conflict" | "duplicate_item"; version?: number };

export interface UpdateListInput {
  title?: string;
  description?: string;
  category?: string;
  visibility?: ListVisibility;
  version?: number;
}

async function insertItems(client: PoolClient, listId: string, items: NormalizedCommunityItem[]): Promise<void> {
  if (items.length === 0) return;
  const params: unknown[] = [];
  const tuples: string[] = [];
  items.forEach((item, index) => {
    const base = index * 9;
    tuples.push(
      `($${base + 1}, $${base + 2}, $${base + 3}, $${base + 4}, $${base + 5}, $${base + 6}, $${base + 7}, $${base + 8}, $${base + 9})`
    );
    params.push(
      listId,
      item.mediaType,
      item.canonicalKey,
      item.title,
      item.sourceKey,
      item.sourceId,
      item.posterUrl,
      item.note,
      item.position
    );
  });
  await client.query(
    `INSERT INTO community_list_items
       (list_id, media_type, canonical_key, title_snapshot, source_key, source_id, poster_url, note, position)
     VALUES ${tuples.join(", ")}`,
    params
  );
}

/**
 * Publishes a new community list. When [CreateListInput.clientRef] matches an existing list of the same owner,
 * that list is returned instead of creating a duplicate (`status` 200 vs 201).
 */
export async function createList(ownerId: string, input: CreateListInput): Promise<CreateListResult> {
  const normalized = normalizeCommunityItems(input.items);
  if (!normalized.ok) return { ok: false, error: normalized.error };
  const items = normalized.items;

  const outcome = await withTransaction(async (client) => {
    if (input.clientRef) {
      const existing = await client.query<{ id: string }>(
        `SELECT id FROM community_lists WHERE owner_id = $1 AND client_ref = $2 LIMIT 1`,
        [ownerId, input.clientRef]
      );
      if (existing.rows[0]) return { id: existing.rows[0].id, existed: true };
    }

    for (let attempt = 0; attempt < 5; attempt++) {
      const slug = generateSlug(input.title);
      try {
        const inserted = await client.query<{ id: string }>(
          `INSERT INTO community_lists (owner_id, slug, title, description, category, visibility, client_ref)
           VALUES ($1, $2, $3, $4, $5, $6, $7)
           RETURNING id`,
          [ownerId, slug, input.title, input.description, input.category, input.visibility, input.clientRef ?? null]
        );
        const id = inserted.rows[0].id;
        await insertItems(client, id, items);
        if (input.visibility === "public") {
          await insertActivity(client, { actorId: ownerId, type: "published_collection", targetListId: id });
        }
        return { id, existed: false };
      } catch (err: unknown) {
        const pgErr = err as { code?: string; constraint?: string };
        if (pgErr.code !== "23505") throw err;
        if (pgErr.constraint === "uq_community_lists_client_ref" && input.clientRef) {
          const existing = await client.query<{ id: string }>(
            `SELECT id FROM community_lists WHERE owner_id = $1 AND client_ref = $2 LIMIT 1`,
            [ownerId, input.clientRef]
          );
          if (existing.rows[0]) return { id: existing.rows[0].id, existed: true };
        }
        // Slug collision (or a concurrent clientRef insert): retry with a new slug / fresh lookup.
      }
    }
    throw new Error("Could not allocate a unique slug");
  });

  const detail = await getListDetailById(outcome.id, ownerId);
  if (!detail) throw new Error("Created list disappeared");
  return { ok: true, status: outcome.existed ? 200 : 201, detail };
}

export async function updateList(ownerId: string, id: string, input: UpdateListInput): Promise<UpdateListResult> {
  const outcome = await withTransaction(async (client) => {
    const current = await client.query<{ version: number; visibility: string; status: string }>(
      `SELECT version, visibility, status FROM community_lists WHERE id = $1 AND owner_id = $2 FOR UPDATE`,
      [id, ownerId]
    );
    const row = current.rows[0];
    if (!row) return { ok: false as const, error: "not_found" as const };
    if (input.version !== undefined && input.version !== row.version) {
      return { ok: false as const, error: "version_conflict" as const, version: row.version };
    }
    const sets: string[] = ["version = version + 1", "updated_at = now()"];
    const params: unknown[] = [];
    const add = (column: string, value: unknown) => {
      params.push(value);
      sets.push(`${column} = $${params.length}`);
    };
    if (input.title !== undefined) add("title", input.title);
    if (input.description !== undefined) add("description", input.description);
    if (input.category !== undefined) add("category", input.category);
    if (input.visibility !== undefined) add("visibility", input.visibility);
    params.push(id, ownerId);
    await client.query(
      `UPDATE community_lists SET ${sets.join(", ")} WHERE id = $${params.length - 1} AND owner_id = $${params.length}`,
      params
    );
    if (input.visibility === "public" && row.visibility !== "public" && row.status === "published") {
      await insertActivity(client, { actorId: ownerId, type: "published_collection", targetListId: id });
    }
    return { ok: true as const };
  });
  if (!outcome.ok) {
    return outcome.error === "version_conflict"
      ? { ok: false, error: "version_conflict", version: outcome.version }
      : { ok: false, error: "not_found" };
  }
  const detail = await getListDetailById(id, ownerId);
  if (!detail) return { ok: false, error: "not_found" };
  return { ok: true, detail };
}

export async function replaceListItems(
  ownerId: string,
  id: string,
  itemsInput: CommunityItemInput[],
  version?: number
): Promise<UpdateListResult> {
  const normalized = normalizeCommunityItems(itemsInput);
  if (!normalized.ok) return { ok: false, error: normalized.error };
  const items = normalized.items;

  const outcome = await withTransaction(async (client) => {
    const current = await client.query<{ version: number }>(
      `SELECT version FROM community_lists WHERE id = $1 AND owner_id = $2 FOR UPDATE`,
      [id, ownerId]
    );
    const row = current.rows[0];
    if (!row) return { ok: false as const, error: "not_found" as const };
    if (version !== undefined && version !== row.version) {
      return { ok: false as const, error: "version_conflict" as const, version: row.version };
    }
    await client.query(`DELETE FROM community_list_items WHERE list_id = $1`, [id]);
    await insertItems(client, id, items);
    await client.query(
      `UPDATE community_lists SET version = version + 1, updated_at = now() WHERE id = $1`,
      [id]
    );
    return { ok: true as const };
  });
  if (!outcome.ok) {
    return outcome.error === "version_conflict"
      ? { ok: false, error: "version_conflict", version: outcome.version }
      : { ok: false, error: outcome.error };
  }
  const detail = await getListDetailById(id, ownerId);
  if (!detail) return { ok: false, error: "not_found" };
  return { ok: true, detail };
}

/** Hard-deletes an owned list; items/likes/saves cascade. */
export async function deleteList(ownerId: string, id: string): Promise<boolean> {
  const { rowCount } = await pool.query(`DELETE FROM community_lists WHERE id = $1 AND owner_id = $2`, [id, ownerId]);
  return (rowCount ?? 0) > 0;
}
