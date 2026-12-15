import Fastify from "fastify";
import { initSchema, pool } from "./db/pool.js";
import { authRoutes } from "./routes/auth.js";
import { syncRoutes } from "./routes/sync.js";

const port = Number(process.env.PORT ?? 4000);
const host = process.env.HOST ?? "0.0.0.0";

const app = Fastify({
  logger: true,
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
await app.register(syncRoutes);

await initSchema();
await app.listen({ port, host });

