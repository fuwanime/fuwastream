import Fastify, { type FastifyInstance } from "fastify";
import { pool } from "./db/pool.js";
import { authRoutes } from "./routes/auth.js";
import { commentRoutes } from "./routes/comments.js";
import { communityRoutes } from "./routes/community.js";
import { communitySocialRoutes } from "./routes/communitySocial.js";
import { donateRoutes } from "./routes/donate.js";
import { googleAuthRoutes } from "./routes/googleAuth.js";
import { profileRoutes } from "./routes/profile.js";
import { syncRoutes } from "./routes/sync.js";
import { watchLeaderboardRoutes } from "./routes/watchLeaderboard.js";

export async function buildApp(options?: { logger?: boolean }): Promise<FastifyInstance> {
  const enableLogger = options?.logger ?? true;
  const app = Fastify({
    logger: enableLogger ? { redact: ["req.headers.authorization"] } : false,
    trustProxy: true,
    bodyLimit: 2 * 1024 * 1024, // 2 MB
  });

  app.get("/health", async (_request, reply) => {
    try {
      await pool.query("SELECT 1");
      return { ok: true, db: "ok" };
    } catch {
      return reply.code(503).send({ ok: false, db: "error" });
    }
  });

  await app.register(authRoutes);
  await app.register(googleAuthRoutes);
  await app.register(syncRoutes);
  await app.register(profileRoutes);
  await app.register(donateRoutes);
  await app.register(commentRoutes);
  await app.register(communityRoutes);
  await app.register(communitySocialRoutes);
  await app.register(watchLeaderboardRoutes);
  return app;
}
