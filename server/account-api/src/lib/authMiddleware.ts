import type { FastifyReply, FastifyRequest } from "fastify";
import { pool } from "../db/pool.js";
import { verifyAccessToken } from "./crypto.js";

export interface AuthContext {
  userId: string;
  sessionId: string;
}

declare module "fastify" {
  interface FastifyRequest {
    auth?: AuthContext;
  }
}

export async function requireAuth(request: FastifyRequest, reply: FastifyReply): Promise<FastifyReply | void> {
  const header = request.headers.authorization;
  if (!header || !header.startsWith("Bearer ")) {
    return reply.code(401).send({ error: "unauthorized", message: "Missing bearer token" });
  }
  const token = header.slice("Bearer ".length).trim();
  let claims;
  try {
    claims = await verifyAccessToken(token);
  } catch {
    return reply.code(401).send({ error: "unauthorized", message: "Invalid or expired token" });
  }
  // A revoked session or a deleted account must lose access now, not when the 15 min token runs out.
  const { rowCount } = await pool.query(
    `SELECT 1 FROM user_sessions WHERE id = $1 AND user_id = $2 AND revoked_at IS NULL AND expires_at > now()`,
    [claims.sid, claims.sub]
  );
  if (!rowCount) {
    return reply.code(401).send({ error: "unauthorized", message: "Session revoked" });
  }
  request.auth = { userId: claims.sub, sessionId: claims.sid };
}

