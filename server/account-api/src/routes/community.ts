import type { FastifyInstance, FastifyReply, FastifyRequest } from "fastify";
import { requireAuth } from "../lib/authMiddleware.js";
import { optionalViewer } from "../lib/optionalAuth.js";
import { createRateLimiter } from "../lib/rateLimit.js";
import {
  adminReportsQuerySchema,
  createListSchema,
  feedQuerySchema,
  pageQuerySchema,
  replaceItemsSchema,
  reportSchema,
  resolveReportSchema,
  updateListSchema,
} from "../schemas/community.js";
import { getListDetailBySlug, listFeed, listMyLists, listSavedLists } from "../services/community/discovery.js";
import { createList, deleteList, replaceListItems, updateList } from "../services/community/lists.js";
import { createListReport, isAdminUser, listReports, resolveReport } from "../services/community/moderation.js";
import { setEngagement } from "../services/community/social.js";

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

async function requireAdmin(request: FastifyRequest, reply: FastifyReply): Promise<FastifyReply | void> {
  if (!request.auth || !(await isAdminUser(request.auth.userId))) {
    return reply.code(403).send({ error: "forbidden" });
  }
}

function sendListResult(
  reply: FastifyReply,
  result:
    | { ok: true; detail: unknown }
    | { ok: false; error: "not_found" | "version_conflict" | "duplicate_item"; version?: number }
) {
  if (result.ok) return reply.code(200).send({ list: result.detail });
  if (result.error === "version_conflict") {
    return reply.code(409).send({ error: "version_conflict", version: result.version });
  }
  if (result.error === "duplicate_item") {
    return reply.code(400).send({ error: "duplicate_item", message: "Duplicate canonicalKey in items" });
  }
  return reply.code(404).send({ error: "not_found" });
}

/** Fuwa Picks community endpoints (contract: docs/community/api-contract.md). */
export async function communityRoutes(app: FastifyInstance): Promise<void> {
  if (process.env.COMMUNITY_ENABLED === "false") {
    app.addHook("onRequest", async (_request, reply) => {
      return reply.code(503).send({ error: "community_disabled", message: "Community features are disabled" });
    });
    return;
  }

  // Methods stay POST/DELETE: the Caddy edge drops PATCH/PUT.
  const publishLimit = createRateLimiter(10, 60_000);
  const editLimit = createRateLimiter(30, 60_000);
  const socialLimit = createRateLimiter(60, 60_000);
  const reportLimit = createRateLimiter(10, 60_000);

  /** Public discovery feed (only public + published lists); optional bearer fills liked/saved. */
  app.get("/api/v1/community/lists", async (request, reply) => {
    const parsed = feedQuerySchema.safeParse(request.query ?? {});
    if (!parsed.success) return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
    const viewer = await optionalViewer(request);
    const res = await listFeed({
      sort: parsed.data.sort,
      category: parsed.data.category,
      mediaType: parsed.data.mediaType,
      q: parsed.data.q,
      limit: parsed.data.limit,
      cursor: parsed.data.cursor,
      viewerId: viewer,
    });
    if (!res.ok) return reply.code(400).send({ error: res.error });
    return { items: res.items, hasMore: res.hasMore, nextCursor: res.nextCursor };
  });

  /** Public detail by slug; private/hidden lists are 404 for everyone except their owner. */
  app.get("/api/v1/community/lists/:slug", async (request, reply) => {
    const slug = (request.params as { slug?: string }).slug?.trim() ?? "";
    if (!slug || slug.length > 120) return reply.code(404).send({ error: "not_found" });
    const viewer = await optionalViewer(request);
    const list = await getListDetailBySlug(slug, viewer);
    if (!list) return reply.code(404).send({ error: "not_found" });
    return { list };
  });

  /** Publishes a list; `clientRef` makes retries idempotent (200 instead of a duplicate 201). */
  app.post("/api/v1/community/lists", { preHandler: [publishLimit, requireAuth] }, async (request, reply) => {
    const parsed = createListSchema.safeParse(request.body ?? {});
    if (!parsed.success) return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
    const res = await createList(request.auth!.userId, parsed.data);
    if (!res.ok) return reply.code(400).send({ error: "duplicate_item", message: "Duplicate canonicalKey in items" });
    return reply.code(res.status).send({ list: res.detail });
  });

  /** Edits metadata/visibility of an owned list; optional `version` guards against lost updates. */
  app.post("/api/v1/community/lists/:id", { preHandler: [editLimit, requireAuth] }, async (request, reply) => {
    const id = (request.params as { id?: string }).id ?? "";
    if (!UUID_RE.test(id)) return reply.code(400).send({ error: "invalid_id" });
    const parsed = updateListSchema.safeParse(request.body ?? {});
    if (!parsed.success) return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
    const { title, description, category, visibility, version } = parsed.data;
    if (title === undefined && description === undefined && category === undefined && visibility === undefined) {
      return reply.code(400).send({ error: "validation_error", message: "Nothing to update" });
    }
    const res = await updateList(request.auth!.userId, id, { title, description, category, visibility, version });
    return sendListResult(reply, res);
  });

  /** Replaces the full item set of an owned list atomically (array order becomes `position`). */
  app.post("/api/v1/community/lists/:id/items", { preHandler: [editLimit, requireAuth] }, async (request, reply) => {
    const id = (request.params as { id?: string }).id ?? "";
    if (!UUID_RE.test(id)) return reply.code(400).send({ error: "invalid_id" });
    const parsed = replaceItemsSchema.safeParse(request.body ?? {});
    if (!parsed.success) return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
    const res = await replaceListItems(request.auth!.userId, id, parsed.data.items, parsed.data.version);
    return sendListResult(reply, res);
  });

  /** Hard-deletes an owned list; items/likes/saves cascade. */
  app.delete("/api/v1/community/lists/:id", { preHandler: [editLimit, requireAuth] }, async (request, reply) => {
    const id = (request.params as { id?: string }).id ?? "";
    if (!UUID_RE.test(id)) return reply.code(400).send({ error: "invalid_id" });
    const deleted = await deleteList(request.auth!.userId, id);
    if (!deleted) return reply.code(404).send({ error: "not_found" });
    return { ok: true };
  });

  const registerEngagement = (kind: "like" | "save", active: boolean) => {
    const path = `/api/v1/community/lists/:id/${kind}`;
    const handler = async (request: FastifyRequest, reply: FastifyReply) => {
      const id = (request.params as { id?: string }).id ?? "";
      if (!UUID_RE.test(id)) return reply.code(400).send({ error: "invalid_id" });
      const result = await setEngagement(kind, request.auth!.userId, id, active);
      if (!result) return reply.code(404).send({ error: "not_found" });
      return kind === "like"
        ? { liked: result.active, likeCount: result.count }
        : { saved: result.active, saveCount: result.count };
    };
    if (active) {
      app.post(path, { preHandler: [socialLimit, requireAuth] }, handler);
    } else {
      app.delete(path, { preHandler: [socialLimit, requireAuth] }, handler);
    }
  };
  registerEngagement("like", true);
  registerEngagement("like", false);
  registerEngagement("save", true);
  registerEngagement("save", false);

  /** Reports a list; idempotent per account+list and never hides content by itself. */
  app.post("/api/v1/community/lists/:id/report", { preHandler: [reportLimit, requireAuth] }, async (request, reply) => {
    const id = (request.params as { id?: string }).id ?? "";
    if (!UUID_RE.test(id)) return reply.code(400).send({ error: "invalid_id" });
    const parsed = reportSchema.safeParse(request.body ?? {});
    if (!parsed.success) return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
    const ok = await createListReport(
      request.auth!.userId,
      id,
      parsed.data.reason,
      parsed.data.note?.trim() || null
    );
    if (!ok) return reply.code(404).send({ error: "not_found" });
    return { ok: true };
  });

  /** Own lists in every visibility/status, newest edit first. */
  app.get("/api/v1/community/me/lists", { preHandler: requireAuth }, async (request, reply) => {
    const parsed = pageQuerySchema.safeParse(request.query ?? {});
    if (!parsed.success) return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
    const res = await listMyLists(request.auth!.userId, parsed.data.limit, parsed.data.cursor);
    if (!res.ok) return reply.code(400).send({ error: res.error });
    return { items: res.items, hasMore: res.hasMore, nextCursor: res.nextCursor };
  });

  /** Lists saved by the caller, newest save first. */
  app.get("/api/v1/community/me/saved", { preHandler: requireAuth }, async (request, reply) => {
    const parsed = pageQuerySchema.safeParse(request.query ?? {});
    if (!parsed.success) return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
    const res = await listSavedLists(request.auth!.userId, parsed.data.limit, parsed.data.cursor);
    if (!res.ok) return reply.code(400).send({ error: res.error });
    return { items: res.items, hasMore: res.hasMore, nextCursor: res.nextCursor };
  });

  /** Moderation: list reports (admin allowlist via ADMIN_USER_IDS). */
  app.get("/api/v1/community/reports", { preHandler: [requireAuth, requireAdmin] }, async (request, reply) => {
    const parsed = adminReportsQuerySchema.safeParse(request.query ?? {});
    if (!parsed.success) return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
    const res = await listReports(parsed.data);
    if (!res.ok) return reply.code(400).send({ error: res.error });
    return { items: res.items, hasMore: res.hasMore, nextCursor: res.nextCursor };
  });

  /** Moderation: resolve/dismiss a report; `hideList` also hides the reported list. */
  app.post(
    "/api/v1/community/reports/:id/resolve",
    { preHandler: [editLimit, requireAuth, requireAdmin] },
    async (request, reply) => {
      const id = (request.params as { id?: string }).id ?? "";
      if (!UUID_RE.test(id)) return reply.code(400).send({ error: "invalid_id" });
      const parsed = resolveReportSchema.safeParse(request.body ?? {});
      if (!parsed.success) return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
      const res = await resolveReport(request.auth!.userId, id, parsed.data);
      if (!res.ok) return reply.code(404).send({ error: "not_found" });
      return { ok: true };
    }
  );
}
