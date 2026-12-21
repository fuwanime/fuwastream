// Trakteer's public API (v3) is what the creator page itself reads, so no key or login is needed:
//   GET https://api.trakteer.id/v3/u/{username}                       -> creator id, active unit (name/price), goal
//   GET https://api.trakteer.id/v3/page/{creatorId}/support-history   -> public tips, newest first, ?page=&limit= (max 10)
// Everything here is pure parsing/aggregation plus a small fetch client, so it can be unit tested without a database.

export const TRAKTEER_API = "https://api.trakteer.id";
export const TRAKTEER_PAGE_USERNAME = process.env.TRAKTEER_PAGE_USERNAME || "fuwanime";
export const TRAKTEER_PAGE_URL = `https://trakteer.id/${TRAKTEER_PAGE_USERNAME}`;

export type LeaderboardPeriod = "all" | "month" | "week";

export interface CreatorSummary {
  creatorId: string;
  username: string;
  name: string;
  avatar: string | null;
  unitName: string;
  unitPrice: number;
  unitIcon: string | null;
  goalTitle: string | null;
  goalTarget: number | null;
  goalCollected: number | null;
}

export interface SupportEntry {
  id: string;
  supporterName: string;
  isAnonym: boolean;
  quantity: number;
  unitName: string;
  message: string | null;
  createdAt: number;
}

export interface SupportPage {
  entries: SupportEntry[];
  hasMore: boolean;
}

export interface LeaderboardRow {
  supporterName: string;
  quantity: number;
  unitPrice: number;
  createdAt: number;
}

export interface LeaderboardDonor {
  rank: number;
  name: string;
  amount: number;
  quantity: number;
  supports: number;
  lastAt: number;
}

export interface Leaderboard {
  total: { amount: number; supporters: number; supports: number };
  donors: LeaderboardDonor[];
}

const JAKARTA_OFFSET_MINUTES: Record<string, number> = {
  "Asia/Jakarta": 7 * 60,
  "Asia/Pontianak": 7 * 60,
  "Asia/Makassar": 8 * 60,
  "Asia/Jayapura": 9 * 60,
  UTC: 0,
};
const DEFAULT_OFFSET_MINUTES = 7 * 60;

function asRecord(value: unknown): Record<string, unknown> | null {
  return value !== null && typeof value === "object" && !Array.isArray(value) ? (value as Record<string, unknown>) : null;
}

/**
 * Trakteer timestamps arrive as `{ date: "2026-12-11 22:06:14.000000", timezone: "Asia/Jakarta" }` (no offset in the
 * string) or as plain ISO-like strings. Returns epoch milliseconds, or null when the value cannot be read.
 */
export function parseTrakteerDate(value: unknown): number | null {
  let raw: string | null = null;
  let offsetMinutes = DEFAULT_OFFSET_MINUTES;
  if (typeof value === "string") {
    raw = value;
  } else {
    const rec = asRecord(value);
    if (rec && typeof rec.date === "string") {
      raw = rec.date;
      if (typeof rec.timezone === "string" && rec.timezone in JAKARTA_OFFSET_MINUTES) {
        offsetMinutes = JAKARTA_OFFSET_MINUTES[rec.timezone];
      }
    }
  }
  if (!raw) return null;
  const naive = /^(\d{4})-(\d{2})-(\d{2})[ T](\d{2}):(\d{2}):(\d{2})(?:\.\d+)?$/.exec(raw.trim());
  if (naive) {
    const [, y, mo, d, h, mi, s] = naive;
    return Date.UTC(Number(y), Number(mo) - 1, Number(d), Number(h), Number(mi), Number(s)) - offsetMinutes * 60_000;
  }
  const parsed = Date.parse(raw);
  return Number.isNaN(parsed) ? null : parsed;
}

/** `item_amount` is a string in Trakteer's payload ("10"); anything not a positive whole number becomes 0. */
export function parseQuantity(value: unknown): number {
  const n = typeof value === "number" ? value : typeof value === "string" && value.trim() !== "" ? Number(value) : Number.NaN;
  return Number.isFinite(n) && n > 0 ? Math.floor(n) : 0;
}

/** Maps one raw `entries[]` item from support-history; null for entries that are not tips or lack needed fields. */
export function mapSupportEntry(raw: unknown): SupportEntry | null {
  const rec = asRecord(raw);
  if (!rec) return null;
  if (typeof rec.type === "string" && rec.type !== "tip") return null;
  const id = typeof rec.id === "string" ? rec.id : null;
  if (!id) return null;
  const quantity = parseQuantity(rec.item_amount ?? rec.quantity);
  const createdAt = parseTrakteerDate(rec.created_at);
  if (quantity <= 0 || createdAt === null) return null;
  const rawName = typeof rec.supporter_name === "string" ? rec.supporter_name.trim() : "";
  const supporterName = (rawName || "Anonim").slice(0, 80);
  const message = typeof rec.support_message === "string" ? rec.support_message.slice(0, 500) : null;
  const unitName = typeof rec.item_name === "string" ? rec.item_name.slice(0, 40) : "";
  return { id, supporterName, isAnonym: rec.is_anonym === true, quantity, unitName, message, createdAt };
}

/** Rupiah from a number or Trakteer's formatted string ("Rp 5.000"); anything unreadable becomes 0. */
export function parseRupiah(value: unknown): number {
  if (typeof value === "number") return Number.isFinite(value) && value > 0 ? Math.round(value) : 0;
  if (typeof value === "string") {
    const digits = value.replace(/[^0-9]/g, "");
    if (!digits) return 0;
    const n = Number.parseInt(digits, 10);
    return Number.isFinite(n) && n > 0 ? n : 0;
  }
  return 0;
}

export interface WebhookTip {
  id: string;
  supporterName: string;
  quantity: number;
  unitName: string;
  unitPrice: number;
  message: string | null;
  createdAt: number;
}

/**
 * Maps a Trakteer webhook payload (the official dashboard webhook: transaction_id/order_id, supporter_name, unit,
 * quantity, price, supporter_message, created_at, type "new-tip-success") to a support row. `price` is the total
 * rupiah of the tip, so the per-unit price is price / quantity. Null when the payload lacks an id or quantity.
 */
export function parseWebhookTip(raw: unknown, now: number): WebhookTip | null {
  const rec = asRecord(raw);
  if (!rec) return null;
  const pickId = [rec.transaction_id, rec.order_id, rec.id].find((v): v is string => typeof v === "string" && v.trim() !== "");
  if (!pickId) return null;
  const quantity = parseQuantity(rec.quantity) || 1;
  const total = parseRupiah(rec.price);
  const rawName = typeof rec.supporter_name === "string" ? rec.supporter_name.trim() : "";
  const message = typeof rec.supporter_message === "string" ? rec.supporter_message.slice(0, 500) : null;
  const unitName = typeof rec.unit === "string" ? rec.unit.slice(0, 40) : "";
  const createdAt = parseTrakteerDate(rec.created_at) ?? now;
  return {
    id: pickId.trim(),
    supporterName: (rawName || "Anonim").slice(0, 80),
    quantity,
    unitName,
    unitPrice: total > 0 ? Math.round(total / quantity) : 0,
    message,
    createdAt,
  };
}

/** Start of the period window (epoch ms); null means "all time". Months start at 00:00 WIB, weeks are the last 7 days. */
export function periodStart(period: LeaderboardPeriod, now: number): number | null {
  if (period === "all") return null;
  if (period === "week") return now - 7 * 24 * 60 * 60 * 1000;
  const jakarta = new Date(now + DEFAULT_OFFSET_MINUTES * 60_000);
  return Date.UTC(jakarta.getUTCFullYear(), jakarta.getUTCMonth(), 1) - DEFAULT_OFFSET_MINUTES * 60_000;
}

/**
 * Groups tips by supporter name (anonymous tips arrive as their own "Someone #..." names, so they never merge with a
 * real supporter), sums their units and sorts the top [limit] by amount. Ranks are 1-based and stable ties break by
 * recency, then name.
 */
export function buildLeaderboard(
  rows: LeaderboardRow[],
  options: { periodStart?: number | null; limit?: number } = {},
): Leaderboard {
  const start = options.periodStart ?? null;
  const limit = Math.max(0, options.limit ?? 10);
  const inWindow = start === null ? rows : rows.filter((r) => r.createdAt >= start);
  const byName = new Map<string, { amount: number; quantity: number; supports: number; lastAt: number }>();
  for (const row of inWindow) {
    const key = row.supporterName;
    const current = byName.get(key) ?? { amount: 0, quantity: 0, supports: 0, lastAt: 0 };
    current.amount += row.quantity * row.unitPrice;
    current.quantity += row.quantity;
    current.supports += 1;
    current.lastAt = Math.max(current.lastAt, row.createdAt);
    byName.set(key, current);
  }
  const donors = [...byName.entries()]
    .map(([name, totals]) => ({ name, ...totals }))
    .sort((a, b) => b.amount - a.amount || b.lastAt - a.lastAt || a.name.localeCompare(b.name))
    .slice(0, limit)
    .map((donor, index) => ({ rank: index + 1, ...donor }));
  const totalAmount = inWindow.reduce((sum, r) => sum + r.quantity * r.unitPrice, 0);
  return {
    total: { amount: totalAmount, supporters: byName.size, supports: inWindow.length },
    donors,
  };
}

function toPrice(value: unknown): number {
  const n = typeof value === "number" ? value : Number.parseFloat(String(value ?? ""));
  return Number.isFinite(n) && n > 0 ? Math.round(n) : 0;
}

/** Builds the creator summary from a `GET /v3/u/{username}` result's `data` object. */
export function parseCreatorSummary(raw: unknown, fallbackUsername: string): CreatorSummary | null {
  const data = asRecord(raw);
  if (!data) return null;
  const creatorId = typeof data.id === "string" && data.id ? data.id : null;
  if (!creatorId) return null;
  const unit = asRecord(asRecord(data.active_unit)?.data);
  const goal = asRecord(asRecord(data.active_goal)?.data);
  const goalTarget = toPrice(goal?.target_price);
  const goalCollected = toPrice(goal?.total_received);
  const goalTitle = typeof goal?.title === "string" && goal.title.trim() ? goal.title.trim().slice(0, 120) : null;
  return {
    creatorId,
    username: typeof data.username === "string" && data.username ? data.username : fallbackUsername,
    name: typeof data.name === "string" && data.name ? data.name.slice(0, 80) : fallbackUsername,
    avatar: typeof data.avatar === "string" ? data.avatar : null,
    unitName: typeof unit?.name === "string" && unit.name ? unit.name.slice(0, 40) : "unit",
    unitPrice: toPrice(unit?.price),
    unitIcon: typeof unit?.image === "string" ? unit.image : null,
    goalTitle: goalTitle && goalTarget > 0 ? goalTitle : null,
    goalTarget: goalTitle && goalTarget > 0 ? goalTarget : null,
    goalCollected: goalTitle && goalTarget > 0 ? goalCollected : null,
  };
}

export class TrakteerClient {
  constructor(
    private readonly fetchImpl: typeof fetch = fetch,
    private readonly timeoutMs = 10_000,
  ) {}

  private async getJson(url: string): Promise<unknown> {
    const res = await this.fetchImpl(url, {
      headers: {
        Accept: "application/json",
        "User-Agent": "FuwaStream-AccountServer/1.0 (+https://fuwanime.cyou)",
      },
      signal: AbortSignal.timeout(this.timeoutMs),
    });
    if (!res.ok) throw new Error(`Trakteer ${url} returned HTTP ${res.status}`);
    const body = asRecord(await res.json());
    if (!body || body.status !== "success") {
      throw new Error(`Trakteer ${url} failed: ${typeof body?.message === "string" ? body.message : "unknown error"}`);
    }
    return body.result;
  }

  async summary(username: string = TRAKTEER_PAGE_USERNAME): Promise<CreatorSummary> {
    const result = await this.getJson(`${TRAKTEER_API}/v3/u/${encodeURIComponent(username)}`);
    const summary = parseCreatorSummary(asRecord(result)?.data, username);
    if (!summary) throw new Error("Trakteer creator summary is missing required fields");
    return summary;
  }

  /** One page of the public support history (newest first); Trakteer caps `limit` at 10. */
  async supports(creatorId: string, page: number, limit = 10): Promise<SupportPage> {
    const safeLimit = Math.min(10, Math.max(1, Math.trunc(limit)));
    const url = `${TRAKTEER_API}/v3/page/${encodeURIComponent(creatorId)}/support-history?page=${Math.max(1, Math.trunc(page))}&limit=${safeLimit}`;
    const result = asRecord(await this.getJson(url));
    const data = asRecord(result?.data);
    const rawEntries = Array.isArray(data?.entries) ? data.entries : [];
    const entries = rawEntries.map(mapSupportEntry).filter((e): e is SupportEntry => e !== null);
    const pagination = asRecord(asRecord(result?.meta)?.pagination);
    const hasMore = typeof pagination?.next_page_url === "string" && pagination.next_page_url.length > 0;
    return { entries, hasMore };
  }
}
