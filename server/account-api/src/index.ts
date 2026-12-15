import { buildApp } from "./app.js";
import { cleanupExpiredSessions, pool, runMigrations } from "./db/pool.js";

const port = Number(process.env.PORT ?? 4000);
const host = process.env.HOST ?? "0.0.0.0";
const SESSION_CLEANUP_INTERVAL_MS = 6 * 60 * 60 * 1000;

const app = await buildApp();
const applied = await runMigrations();
if (applied.length > 0) {
  app.log.info({ applied }, "Applied database migrations");
}

await cleanupExpiredSessions().catch((err) => {
  app.log.warn({ err }, "Initial session cleanup failed");
});

const cleanupTimer = setInterval(() => {
  cleanupExpiredSessions().catch((err) => {
    app.log.warn({ err }, "Periodic session cleanup failed");
  });
}, SESSION_CLEANUP_INTERVAL_MS);
cleanupTimer.unref();

let shuttingDown = false;
async function shutdown(signal: string) {
  if (shuttingDown) return;
  shuttingDown = true;
  app.log.info({ signal }, "Shutting down gracefully");
  clearInterval(cleanupTimer);
  try {
    await app.close();
    await pool.end();
    process.exit(0);
  } catch (err) {
    app.log.error({ err }, "Error during shutdown");
    process.exit(1);
  }
}

process.on("SIGTERM", () => void shutdown("SIGTERM"));
process.on("SIGINT", () => void shutdown("SIGINT"));

await app.listen({ port, host });
