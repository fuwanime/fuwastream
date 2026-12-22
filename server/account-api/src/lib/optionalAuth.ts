import type { FastifyRequest } from "fastify";
import { pool } from "../db/pool.js";
import { verifyAccessToken } from "./crypto.js";

/**
 * Optional bearer auth for public endpoints: returns the viewer's user id when a valid, non-revoked session
 * token is present, otherwise null (guests never get a 401 from these routes).
 */
export async function optionalViewer(request: FastifyRequest): Promise<string | null> {
  const header = request.headers.authorization;
  if (!header || !header.startsWith("Bearer ")) return null;
  try {
    const claims = await verifyAccessToken(header.slice("Bearer ".length).trim());
    const { rowCount } = await pool.query(
      `SELECT 1 FROM user_sessions WHERE id = $1 AND user_id = $2 AND revoked_at IS NULL AND expires_at > now()`,
      [claims.sid, claims.sub]
    );
    return rowCount ? claims.sub : null;
  } catch {
    return null;
  }
}
