import { deleteListActivity, insertActivity } from "./activities.js";
import { withTransaction } from "./tx.js";

export interface EngagementResult {
  active: boolean;
  count: number;
}

const TABLE: Record<"like" | "save", { rel: string; countCol: string; tsCol: string }> = {
  like: { rel: "community_list_likes", countCol: "like_count", tsCol: "liked_at" },
  save: { rel: "community_list_saves", countCol: "save_count", tsCol: "saved_at" },
};

/**
 * Idempotently adds/removes a like or save for the caller. Returns null when the list does not exist or is not
 * visible to the caller (route answers 404). Counter changes only when the relationship row actually changed.
 */
export async function setEngagement(
  kind: "like" | "save",
  userId: string,
  listId: string,
  active: boolean
): Promise<EngagementResult | null> {
  const { rel, countCol, tsCol } = TABLE[kind];
  return withTransaction(async (client) => {
    const visible = await client.query<{ owner_id: string; status: string; visibility: string }>(
      `SELECT l.owner_id, l.status, l.visibility FROM community_lists l
        WHERE l.id = $1
          AND (l.owner_id = $2 OR (l.status = 'published' AND l.visibility IN ('public', 'unlisted')))`,
      [listId, userId]
    );
    if ((visible.rowCount ?? 0) === 0) return null;
    const list = visible.rows[0];
    const isPublicList = list.status === "published" && list.visibility === "public";

    if (active) {
      const inserted = await client.query(
        `INSERT INTO ${rel} (user_id, list_id, ${tsCol}) VALUES ($1, $2, now())
         ON CONFLICT (user_id, list_id) DO NOTHING`,
        [userId, listId]
      );
      if ((inserted.rowCount ?? 0) > 0) {
        await client.query(`UPDATE community_lists SET ${countCol} = ${countCol} + 1 WHERE id = $1`, [listId]);
        if (kind === "like" && isPublicList) {
          await insertActivity(client, { actorId: userId, type: "liked_collection", targetListId: listId });
        }
      }
    } else {
      const removed = await client.query(`DELETE FROM ${rel} WHERE user_id = $1 AND list_id = $2`, [userId, listId]);
      if ((removed.rowCount ?? 0) > 0) {
        await client.query(
          `UPDATE community_lists SET ${countCol} = GREATEST(${countCol} - 1, 0) WHERE id = $1`,
          [listId]
        );
        if (kind === "like") {
          await deleteListActivity(client, userId, "liked_collection", listId);
        }
      }
    }

    const { rows } = await client.query<{ count: number }>(
      `SELECT ${countCol} AS count FROM community_lists WHERE id = $1`,
      [listId]
    );
    return { active, count: Number(rows[0]?.count ?? 0) };
  });
}
