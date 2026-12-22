import type { PoolClient } from "pg";

export type ActivityType = "published_collection" | "liked_collection" | "followed_user";

interface ActivityInput {
  actorId: string;
  type: ActivityType;
  targetListId?: string | null;
  targetUserId?: string | null;
}

/** Records an explicit activity event inside the caller's transaction. */
export async function insertActivity(client: PoolClient, input: ActivityInput): Promise<void> {
  await client.query(
    `INSERT INTO community_activities (actor_id, type, target_list_id, target_user_id)
     VALUES ($1, $2, $3, $4)`,
    [input.actorId, input.type, input.targetListId ?? null, input.targetUserId ?? null]
  );
}

/** Removes the actor's like event for a list (called when the like is removed). */
export async function deleteListActivity(
  client: PoolClient,
  actorId: string,
  type: "liked_collection",
  listId: string
): Promise<void> {
  await client.query(
    `DELETE FROM community_activities WHERE actor_id = $1 AND type = $2 AND target_list_id = $3`,
    [actorId, type, listId]
  );
}

/** Removes the actor's follow event for a target (called when unfollowing). */
export async function deleteFollowActivity(client: PoolClient, actorId: string, targetUserId: string): Promise<void> {
  await client.query(
    `DELETE FROM community_activities WHERE actor_id = $1 AND type = 'followed_user' AND target_user_id = $2`,
    [actorId, targetUserId]
  );
}
