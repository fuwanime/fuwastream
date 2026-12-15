import type { FastifyReply, FastifyRequest } from "fastify";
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

export async function requireAuth(request: FastifyRequest, reply: FastifyReply): Promise<void> {
  const header = request.headers.authorization;
  if (!header || !header.startsWith("Bearer ")) {
    reply.code(401).send({ error: "unauthorized", message: "Missing bearer token" });
    return;
  }
  const token = header.slice("Bearer ".length).trim();
  try {
    const claims = await verifyAccessToken(token);
    request.auth = { userId: claims.sub, sessionId: claims.sid };
  } catch {
    reply.code(401).send({ error: "unauthorized", message: "Invalid or expired token" });
  }
}

