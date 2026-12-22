import { pool } from "../../db/pool.js";
import type { ReportReason, ReportStatus } from "../../schemas/community.js";
import { withTransaction } from "./tx.js";

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** Parses the comma-separated ADMIN_EMAILS allowlist (defaults to the project owner Gmail). */
export function parseAdminEmails(raw: string | undefined = process.env.ADMIN_EMAILS): string[] {
  const source = raw === undefined ? "fuwanimereal@gmail.com" : raw;
  return source
    .split(",")
    .map((part) => part.trim().toLowerCase())
    .filter(Boolean);
}

/** Whether a Google email is on the admin allowlist. */
export function isAdminEmail(email: string | null | undefined): boolean {
  if (!email) return false;
  return parseAdminEmails().includes(email.trim().toLowerCase());
}

/**
 * Admin = Google-authenticated account (google_sub present) whose verified email is in ADMIN_EMAILS.
 * Password-only accounts are never admin, even if they own the same email address.
 */
export async function isAdminUser(userId: string): Promise<boolean> {
  const allowed = parseAdminEmails();
  if (allowed.length === 0) return false;
  const { rowCount } = await pool.query(
    `SELECT 1 FROM users
      WHERE id = $1 AND google_sub IS NOT NULL AND email IS NOT NULL AND LOWER(email) = ANY($2::text[])`,
    [userId, allowed]
  );
  return (rowCount ?? 0) > 0;
}

/**
 * Stores one report per (reporter, list). Reporting is idempotent and never hides content on its own.
 * Returns false when the list is missing or not visible to the reporter.
 */
export async function createListReport(
  reporterId: string,
  listId: string,
  reason: ReportReason,
  note: string | null
): Promise<boolean> {
  return withTransaction(async (client) => {
    const visible = await client.query(
      `SELECT 1 FROM community_lists l
        WHERE l.id = $1
          AND (l.owner_id = $2 OR (l.status = 'published' AND l.visibility IN ('public', 'unlisted')))`,
      [listId, reporterId]
    );
    if ((visible.rowCount ?? 0) === 0) return false;
    await client.query(
      `INSERT INTO community_reports (reporter_id, target_type, target_id, reason, note)
       VALUES ($1, 'list', $2, $3, $4)
       ON CONFLICT (reporter_id, target_type, target_id) DO NOTHING`,
      [reporterId, listId, reason, note]
    );
    return true;
  });
}

interface ReportRow {
  id: string;
  target_type: string;
  target_id: string;
  reason: string;
  note: string | null;
  status: string;
  created_at: Date;
  created_at_ts: string;
  resolved_at: Date | null;
  resolved_by: string | null;
  resolution_note: string | null;
  reporter_username: string;
  list_slug: string | null;
  list_title: string | null;
  list_status: string | null;
}

export interface ReportDto {
  id: string;
  targetType: string;
  targetId: string;
  reason: string;
  note: string | null;
  status: string;
  createdAt: number;
  resolvedAt: number | null;
  resolvedBy: string | null;
  resolutionNote: string | null;
  reporter: { username: string };
  list: { slug: string; title: string; status: string } | null;
}

export type ReportListResult =
  | { ok: true; items: ReportDto[]; hasMore: boolean; nextCursor: string | null }
  | { ok: false; error: "invalid_cursor" };

function parseCursor(raw: string): { ts: string; id: string } | null {
  const sep = raw.lastIndexOf("|");
  if (sep <= 0) return null;
  const ts = raw.slice(0, sep);
  const id = raw.slice(sep + 1);
  if (!UUID_RE.test(id) || Number.isNaN(Date.parse(ts))) return null;
  return { ts, id };
}

export async function listReports(options: {
  status?: ReportStatus;
  limit: number;
  cursor?: string;
}): Promise<ReportListResult> {
  let cursor: { ts: string; id: string } | null = null;
  if (options.cursor) {
    cursor = parseCursor(options.cursor);
    if (!cursor) return { ok: false, error: "invalid_cursor" };
  }
  const params: unknown[] = [];
  const where: string[] = [];
  if (options.status) {
    params.push(options.status);
    where.push(`r.status = $${params.length}`);
  }
  if (cursor) {
    params.push(cursor.ts, cursor.id);
    where.push(`(r.created_at, r.id) < ($${params.length - 1}::timestamptz, $${params.length}::uuid)`);
  }
  params.push(options.limit + 1);
  const whereSql = where.length ? `WHERE ${where.join(" AND ")}` : "";
  const { rows } = await pool.query<ReportRow>(
    `SELECT r.id, r.target_type, r.target_id, r.reason, r.note, r.status,
            r.created_at, r.created_at::text AS created_at_ts, r.resolved_at, r.resolved_by, r.resolution_note,
            u.username AS reporter_username,
            l.slug AS list_slug, l.title AS list_title, l.status AS list_status
       FROM community_reports r
       JOIN users u ON u.id = r.reporter_id
       LEFT JOIN community_lists l ON r.target_type = 'list' AND l.id = r.target_id
       ${whereSql}
      ORDER BY r.created_at DESC, r.id DESC
      LIMIT $${params.length}`,
    params
  );
  const page = rows.slice(0, options.limit);
  const hasMore = rows.length > options.limit;
  const last = page[page.length - 1];
  const items: ReportDto[] = page.map((r) => ({
    id: r.id,
    targetType: r.target_type,
    targetId: r.target_id,
    reason: r.reason,
    note: r.note,
    status: r.status,
    createdAt: r.created_at.getTime(),
    resolvedAt: r.resolved_at ? r.resolved_at.getTime() : null,
    resolvedBy: r.resolved_by,
    resolutionNote: r.resolution_note,
    reporter: { username: r.reporter_username },
    list:
      r.list_slug !== null && r.list_title !== null && r.list_status !== null
        ? { slug: r.list_slug, title: r.list_title, status: r.list_status }
        : null,
  }));
  return {
    ok: true,
    items,
    hasMore,
    nextCursor: hasMore && last ? `${last.created_at_ts}|${last.id}` : null,
  };
}

export interface ResolveReportInput {
  status: "resolved" | "dismissed";
  resolutionNote?: string | null;
  hideList?: boolean;
}

export async function resolveReport(
  adminId: string,
  reportId: string,
  input: ResolveReportInput
): Promise<{ ok: true } | { ok: false; error: "not_found" }> {
  return withTransaction(async (client) => {
    const found = await client.query<{ target_type: string; target_id: string }>(
      `SELECT target_type, target_id FROM community_reports WHERE id = $1 FOR UPDATE`,
      [reportId]
    );
    const report = found.rows[0];
    if (!report) return { ok: false as const, error: "not_found" as const };
    await client.query(
      `UPDATE community_reports
          SET status = $1, resolution_note = $2, resolved_by = $3, resolved_at = now(), updated_at = now()
        WHERE id = $4`,
      [input.status, input.resolutionNote ?? null, adminId, reportId]
    );
    if (input.hideList && report.target_type === "list") {
      await client.query(
        `UPDATE community_lists SET status = 'hidden', version = version + 1, updated_at = now() WHERE id = $1`,
        [report.target_id]
      );
    }
    return { ok: true as const };
  });
}
