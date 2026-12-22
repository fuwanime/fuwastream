import type { FastifyInstance, FastifyReply, FastifyRequest } from "fastify";
import { requireAuth } from "../lib/authMiddleware.js";
import { optionalViewer } from "../lib/optionalAuth.js";
import { createRateLimiter } from "../lib/rateLimit.js";
import {
  communityFeedQuerySchema,
  pageQuerySchema,
  publicProfileUpdateSchema,
} from "../schemas/community.js";
import { getAdminOverview, getListAnalytics, recordShareVisit } from "../services/community/analytics.js";
import { isAdminUser } from "../services/community/moderation.js";
import {
  getMyProfileSettings,
  getPublicProfile,
  listActivityFeed,
  listFollows,
  patchMyProfileSettings,
  setFollow,
} from "../services/community/profiles.js";

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const USERNAME_RE = /^[a-zA-Z0-9_.-]{1,32}$/;

async function requireAdmin(request: FastifyRequest, reply: FastifyReply): Promise<FastifyReply | void> {
  if (!request.auth || !(await isAdminUser(request.auth.userId))) {
    return reply.code(403).send({ error: "forbidden" });
  }
}

/** Fuwa Social (profiles, follows, activity feed), share analytics and admin overview endpoints. */
export async function communitySocialRoutes(app: FastifyInstance): Promise<void> {
  if (process.env.COMMUNITY_ENABLED === "false") {
    app.addHook("onRequest", async (_request, reply) => {
      return reply.code(503).send({ error: "community_disabled", message: "Community features are disabled" });
    });
    return;
  }

  const socialLimit = createRateLimiter(60, 60_000);
  const profileUpdateLimit = createRateLimiter(20, 60_000);
  const visitLimit = createRateLimiter(120, 60_000);

  /** Public profile (allowlisted fields only); hidden profiles are 404 except for their owner. */
  app.get("/api/v1/community/profiles/:username", async (request, reply) => {
    const username = (request.params as { username?: string }).username ?? "";
    if (!USERNAME_RE.test(username)) return reply.code(404).send({ error: "not_found" });
    const viewer = await optionalViewer(request);
    const profile = await getPublicProfile(username, viewer);
    if (!profile) return reply.code(404).send({ error: "not_found" });
    return { profile };
  });

  /** Caller's own public-profile settings. */
  app.get("/api/v1/community/me/profile", { preHandler: requireAuth }, async (request, reply) => {
    const profile = await getMyProfileSettings(request.auth!.userId);
    if (!profile) return reply.code(404).send({ error: "not_found" });
    return { profile };
  });

  /** Updates any subset of the caller's public profile settings. */
  app.post(
    "/api/v1/community/profiles/me",
    { preHandler: [profileUpdateLimit, requireAuth] },
    async (request, reply) => {
      const parsed = publicProfileUpdateSchema.safeParse(request.body ?? {});
      if (!parsed.success) return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
      const profile = await patchMyProfileSettings(request.auth!.userId, parsed.data);
      if (!profile) return reply.code(404).send({ error: "not_found" });
      return { profile };
    }
  );

  const registerFollow = (follow: boolean) => {
    const path = "/api/v1/community/profiles/:username/follow";
    const handler = async (request: FastifyRequest, reply: FastifyReply) => {
      const username = (request.params as { username?: string }).username ?? "";
      if (!USERNAME_RE.test(username)) return reply.code(404).send({ error: "not_found" });
      const res = await setFollow(request.auth!.userId, username, follow);
      if (!res.ok) {
        if (res.error === "cannot_follow_self") {
          return reply.code(400).send({ error: "cannot_follow_self", message: "You cannot follow yourself" });
        }
        return reply.code(404).send({ error: "not_found" });
      }
      return { following: res.following, followers: res.followers };
    };
    if (follow) app.post(path, { preHandler: [socialLimit, requireAuth] }, handler);
    else app.delete(path, { preHandler: [socialLimit, requireAuth] }, handler);
  };
  registerFollow(true);
  registerFollow(false);

  const registerFollowList = (kind: "followers" | "following") => {
    app.get(`/api/v1/community/profiles/:username/${kind}`, async (request, reply) => {
      const username = (request.params as { username?: string }).username ?? "";
      if (!USERNAME_RE.test(username)) return reply.code(404).send({ error: "not_found" });
      const parsed = pageQuerySchema.safeParse(request.query ?? {});
      if (!parsed.success) return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
      const viewer = await optionalViewer(request);
      const res = await listFollows({
        username,
        kind,
        viewerId: viewer,
        limit: parsed.data.limit,
        cursor: parsed.data.cursor,
      });
      if (!res.ok) {
        return res.error === "invalid_cursor"
          ? reply.code(400).send({ error: res.error })
          : reply.code(404).send({ error: "not_found" });
      }
      return { items: res.items, hasMore: res.hasMore, nextCursor: res.nextCursor };
    });
  };
  registerFollowList("followers");
  registerFollowList("following");

  /** Explicit-activity feed; `scope=following` requires a signed-in viewer. */
  app.get("/api/v1/community/feed", async (request, reply) => {
    const parsed = communityFeedQuerySchema.safeParse(request.query ?? {});
    if (!parsed.success) return reply.code(400).send({ error: "validation_error", issues: parsed.error.issues });
    const viewer = await optionalViewer(request);
    const res = await listActivityFeed({
      scope: parsed.data.scope,
      viewerId: viewer,
      limit: parsed.data.limit,
      cursor: parsed.data.cursor,
    });
    if (!res.ok) {
      return res.error === "auth_required"
        ? reply.code(401).send({ error: "auth_required" })
        : reply.code(400).send({ error: res.error });
    }
    return { items: res.items, hasMore: res.hasMore, nextCursor: res.nextCursor };
  });

  /** Share-page visit counter (called server-side by the web app; daily aggregate, no PII). */
  app.post("/api/v1/community/lists/:slug/visit", { preHandler: [visitLimit] }, async (request, reply) => {
    const slug = (request.params as { slug?: string }).slug?.trim() ?? "";
    if (!slug || slug.length > 120) return reply.code(404).send({ error: "not_found" });
    const ok = await recordShareVisit(slug);
    if (!ok) return reply.code(404).send({ error: "not_found" });
    return { ok: true };
  });

  /** Share-visit analytics for one list (owner or admin only). */
  app.get("/api/v1/community/lists/:id/analytics", { preHandler: requireAuth }, async (request, reply) => {
    const id = (request.params as { id?: string }).id ?? "";
    if (!UUID_RE.test(id)) return reply.code(400).send({ error: "invalid_id" });
    const analytics = await getListAnalytics(request.auth!.userId, id);
    if (!analytics) return reply.code(404).send({ error: "not_found" });
    return analytics;
  });

  /** Admin dashboard metrics: WECU, moderation backlog, weekly interactions and share visits. */
  app.get(
    "/api/v1/community/admin/overview",
    { preHandler: [requireAuth, requireAdmin] },
    async () => getAdminOverview()
  );
}
