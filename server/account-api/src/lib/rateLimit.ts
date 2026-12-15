import type { FastifyReply, FastifyRequest } from "fastify";

interface Bucket {
  count: number;
  resetAt: number;
}

/**
 * Simple in-memory fixed-window rate limiter per client IP for auth endpoints.
 */
export function createRateLimiter(maxRequests: number, windowMs: number) {
  const buckets = new Map<string, Bucket>();

  return async function rateLimit(request: FastifyRequest, reply: FastifyReply): Promise<FastifyReply | void> {
    const now = Date.now();
    if (buckets.size > 10_000) {
      for (const [k, b] of buckets) if (now >= b.resetAt) buckets.delete(k);
    }
    const key = request.ip || "unknown";
    const cur = buckets.get(key);

    if (!cur || now >= cur.resetAt) {
      buckets.set(key, { count: 1, resetAt: now + windowMs });
      return;
    }

    cur.count += 1;
    if (cur.count > maxRequests) {
      const retryAfterSec = Math.max(1, Math.ceil((cur.resetAt - now) / 1000));
      return reply
        .header("Retry-After", String(retryAfterSec))
        .code(429)
        .send({ error: "rate_limited", message: "Too many requests, please try again later." });
    }
  };
}

