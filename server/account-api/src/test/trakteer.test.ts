import assert from "node:assert/strict";
import test from "node:test";
import type { Pool } from "pg";
import {
  TrakteerClient,
  buildLeaderboard,
  mapSupportEntry,
  parseCreatorSummary,
  parseQuantity,
  parseRupiah,
  parseTrakteerDate,
  parseWebhookTip,
  periodStart,
  type SupportEntry,
} from "../lib/trakteer.js";
import { syncTrakteer } from "../lib/trakteerSync.js";

const jakartaDate = (date: string) => ({ date, timezone: "Asia/Jakarta" });

test("Trakteer dates are Jakarta local time converted to epoch ms", () => {
  assert.equal(parseTrakteerDate(jakartaDate("2026-12-11 22:06:14.000000")), Date.UTC(2026, 11, 11, 15, 6, 14));
  assert.equal(parseTrakteerDate("2026-12-11T15:06:14Z"), Date.UTC(2026, 11, 11, 15, 6, 14));
  assert.equal(parseTrakteerDate({ date: "2026-12-11 22:06:14.000000", timezone: "Asia/Makassar" }), Date.UTC(2026, 11, 11, 14, 6, 14));
  assert.equal(parseTrakteerDate("not a date"), null);
  assert.equal(parseTrakteerDate(null), null);
});

test("quantities parse from the string or number form and reject nonsense", () => {
  assert.equal(parseQuantity("10"), 10);
  assert.equal(parseQuantity(3), 3);
  assert.equal(parseQuantity("1.9"), 1);
  assert.equal(parseQuantity("abc"), 0);
  assert.equal(parseQuantity("-2"), 0);
  assert.equal(parseQuantity(null), 0);
});

test("support entries map tips, skip other entries and clamp long text", () => {
  const entry = mapSupportEntry({
    type: "tip",
    id: "a1",
    item_name: "Cendol",
    item_amount: "10",
    supporter_name: "  Singint  ",
    is_anonym: false,
    support_message: "Lanjutkan!",
    created_at: jakartaDate("2026-12-11 22:06:14.000000"),
  });
  assert.deepEqual(entry, {
    id: "a1",
    supporterName: "Singint",
    isAnonym: false,
    quantity: 10,
    unitName: "Cendol",
    message: "Lanjutkan!",
    createdAt: Date.UTC(2026, 11, 11, 15, 6, 14),
  });
  assert.equal(mapSupportEntry({ type: "gift", id: "g1", item_amount: "1", created_at: jakartaDate("2026-12-11 22:06:14") }), null);
  assert.equal(mapSupportEntry({ type: "tip", id: "a2", item_amount: "0", created_at: jakartaDate("2026-12-11 22:06:14") }), null);
  assert.equal(mapSupportEntry({ type: "tip", item_amount: "1", created_at: jakartaDate("2026-12-11 22:06:14") }), null);
  const blank = mapSupportEntry({ type: "tip", id: "a3", item_amount: "1", supporter_name: "  ", created_at: jakartaDate("2026-12-11 22:06:14") });
  assert.equal(blank?.supporterName, "Anonim");
  const chatty = mapSupportEntry({ type: "tip", id: "a4", item_amount: "1", support_message: "x".repeat(900), created_at: jakartaDate("2026-12-11 22:06:14") });
  assert.equal(chatty?.message?.length, 500);
});

test("creator summary reads the active unit and goal from v3/u", () => {
  const summary = parseCreatorSummary(
    {
      id: "l0865yekxkwj3bgm",
      username: "fuwanime",
      name: "FuwaNime",
      avatar: "https://example.test/a.png",
      active_unit: { data: { name: "Cendol", price: 5000, image: "https://example.test/cendol.png" } },
      active_goal: { data: { title: "Membiayai Server Bulanan", target_price: 200000, total_received: 105000 } },
    },
    "fuwanime"
  );
  assert.deepEqual(summary, {
    creatorId: "l0865yekxkwj3bgm",
    username: "fuwanime",
    name: "FuwaNime",
    avatar: "https://example.test/a.png",
    unitName: "Cendol",
    unitPrice: 5000,
    unitIcon: "https://example.test/cendol.png",
    goalTitle: "Membiayai Server Bulanan",
    goalTarget: 200000,
    goalCollected: 105000,
  });
  assert.equal(parseCreatorSummary({ username: "fuwanime" }, "fuwanime"), null);
  const noGoal = parseCreatorSummary({ id: "c1", active_unit: { data: { name: "Kopi", price: "2000.00" } } }, "fuwanime");
  assert.equal(noGoal?.unitPrice, 2000);
  assert.equal(noGoal?.goalTitle, null);
  assert.equal(noGoal?.goalTarget, null);
});

test("leaderboard groups by supporter, ranks by amount and keeps anonymous names apart", () => {
  const day = 24 * 60 * 60 * 1000;
  const now = Date.UTC(2026, 11, 20, 10, 0, 0);
  const rows = [
    { supporterName: "Singint", quantity: 10, unitPrice: 5000, createdAt: now - 2 * day },
    { supporterName: "Mikii", quantity: 1, unitPrice: 5000, createdAt: now - 1 * day },
    { supporterName: "Singint", quantity: 10, unitPrice: 5000, createdAt: now - 3 * day },
    { supporterName: "Someone #6612775", quantity: 4, unitPrice: 5000, createdAt: now - 4 * day },
    { supporterName: "Someone #1111111", quantity: 4, unitPrice: 5000, createdAt: now - 5 * day },
  ];
  const all = buildLeaderboard(rows, { limit: 3 });
  assert.deepEqual(all.total, { amount: 145000, supporters: 4, supports: 5 });
  assert.deepEqual(all.donors.map((d) => [d.rank, d.name, d.amount, d.quantity, d.supports]), [
    [1, "Singint", 100000, 20, 2],
    [2, "Someone #6612775", 20000, 4, 1],
    [3, "Someone #1111111", 20000, 4, 1],
  ]);
  assert.equal(all.donors[0].lastAt, now - 2 * day);

  // A window that only keeps the newest two tips drops Singint's older tip but keeps the supporter.
  const windowed = buildLeaderboard(rows, { periodStart: now - 2 * day, limit: 10 });
  assert.deepEqual(windowed.total, { amount: 55000, supporters: 2, supports: 2 });
  assert.deepEqual(windowed.donors.map((d) => [d.name, d.amount, d.quantity, d.supports]), [
    ["Singint", 50000, 10, 1],
    ["Mikii", 5000, 1, 1],
  ]);
});

test("period starts: all-time has none, weeks look back 7 days, months start at 00:00 WIB", () => {
  const now = Date.UTC(2026, 11, 20, 10, 0, 0);
  assert.equal(periodStart("all", now), null);
  assert.equal(periodStart("week", now), now - 7 * 24 * 60 * 60 * 1000);
  assert.equal(periodStart("month", now), Date.UTC(2026, 11, 1, 0, 0, 0) - 7 * 60 * 60 * 1000);
  // 00:30 WIB on the 1st is still the 31st in UTC; the month has already rolled over in Jakarta.
  assert.equal(periodStart("month", Date.UTC(2026, 11, 31, 17, 30, 0)), Date.UTC(2026, 11, 31, 17, 0, 0));
});

test("webhook tips parse from the dashboard payload formats", () => {
  const now = Date.UTC(2026, 11, 20, 10, 0, 0);
  const tip = parseWebhookTip(
    {
      type: "new-tip-success",
      transaction_id: "trx-1",
      supporter_name: "Singint",
      supporter_message: "Lanjutkan!",
      unit: "Cendol",
      quantity: 4,
      price: 20000,
      net_amount: 19000,
      created_at: "2026-12-20 09:00:00",
    },
    now
  );
  assert.deepEqual(tip, {
    id: "trx-1",
    supporterName: "Singint",
    quantity: 4,
    unitName: "Cendol",
    unitPrice: 5000,
    message: "Lanjutkan!",
    createdAt: Date.UTC(2026, 11, 20, 2, 0, 0),
  });

  const stringPrice = parseWebhookTip({ order_id: "o-2", supporter_name: "Mikii", unit: "Cendol", quantity: 2, price: "Rp 10.000" }, now);
  assert.equal(stringPrice?.id, "o-2");
  assert.equal(stringPrice?.unitPrice, 5000);
  assert.equal(stringPrice?.createdAt, now);

  assert.equal(parseWebhookTip({ supporter_name: "x", quantity: 1, price: 5000 }, now), null);
  const blank = parseWebhookTip({ id: "i-3", supporter_name: "  ", quantity: 0, price: "Rp 5.000" }, now);
  assert.equal(blank?.quantity, 1);
  assert.equal(blank?.unitPrice, 5000);
  assert.equal(blank?.supporterName, "Anonim");
  assert.equal(parseRupiah("Rp 105.000"), 105000);
  assert.equal(parseRupiah(5000), 5000);
  assert.equal(parseRupiah("abc"), 0);
});

test("TrakteerClient fetches the summary and paginated support history", async () => {
  const calls: string[] = [];
  const fakeFetch = (async (input: string | URL) => {
    const url = String(input);
    calls.push(url);
    if (url.includes("/v3/u/fuwanime")) {
      return new Response(
        JSON.stringify({
          status: "success",
          result: {
            data: {
              id: "cid1",
              username: "fuwanime",
              name: "FuwaNime",
              active_unit: { data: { name: "Cendol", price: 5000 } },
            },
          },
        }),
        { status: 200 }
      );
    }
    return new Response(
      JSON.stringify({
        status: "success",
        result: {
          data: {
            entries: [
              { type: "tip", id: "t1", item_name: "Cendol", item_amount: "2", supporter_name: "Mikii", created_at: jakartaDate("2026-12-11 19:36:49.000000") },
            ],
          },
          meta: { pagination: { next_page_url: "https://api.trakteer.id/v3/page/cid1/support-history?page=2" } },
        },
      }),
      { status: 200 }
    );
  }) as unknown as typeof fetch;

  const client = new TrakteerClient(fakeFetch, 5_000);
  const summary = await client.summary("fuwanime");
  assert.equal(summary.creatorId, "cid1");
  const page = await client.supports("cid1", 1);
  assert.equal(page.hasMore, true);
  assert.equal(page.entries.length, 1);
  assert.equal(page.entries[0].supporterName, "Mikii");
  assert.ok(calls[1].includes("/v3/page/cid1/support-history?page=1&limit=10"));

  const failing = new TrakteerClient((async () => new Response("{}", { status: 500 })) as unknown as typeof fetch, 5_000);
  await assert.rejects(() => failing.summary("fuwanime"), /HTTP 500/);
});

class FakePool {
  creator: Record<string, unknown> | null = null;
  supports = new Map<string, { quantity: number; createdAt: number }>();
  queries: string[] = [];

  async query(text: string, params: unknown[] = []) {
    this.queries.push(text);
    if (text.startsWith("INSERT INTO trakteer_creator")) {
      // ON CONFLICT DO UPDATE keeps history_complete, as in Postgres.
      if (!this.creator) this.creator = { history_complete: false };
      return { rows: [], rowCount: 1 };
    }
    if (text.includes("FROM trakteer_creator WHERE id = 1")) {
      if (!this.creator) return { rows: [], rowCount: 0 };
      return {
        rows: [
          {
            creator_id: "cid1",
            username: "fuwanime",
            name: "FuwaNime",
            avatar: null,
            unit_name: "Cendol",
            unit_price: 5000,
            unit_icon: null,
            goal_title: null,
            goal_target: null,
            goal_collected: null,
            history_complete: this.creator.history_complete,
            updated_at: new Date(),
          },
        ],
        rowCount: 1,
      };
    }
    if (text.startsWith("SELECT id FROM trakteer_supports")) {
      const ids = params[0] as string[];
      return { rows: ids.filter((id) => this.supports.has(id)).map((id) => ({ id })), rowCount: 0 };
    }
    if (text.startsWith("INSERT INTO trakteer_supports")) {
      const [ids, , , quantities, , , , createdAt] = params as [string[], string[], boolean[], number[], string[], number[], unknown[], string[]];
      let inserted = 0;
      ids.forEach((id, i) => {
        if (!this.supports.has(id)) {
          this.supports.set(id, { quantity: quantities[i], createdAt: Date.parse(createdAt[i]) });
          inserted += 1;
        }
      });
      return { rows: [], rowCount: inserted };
    }
    if (text.startsWith("UPDATE trakteer_creator SET history_complete")) {
      if (this.creator) this.creator.history_complete = params[0] === true;
      return { rows: [], rowCount: 1 };
    }
    throw new Error(`unexpected query: ${text}`);
  }
}

function fakeEntry(id: string, name: string, quantity: number, createdAt: number): SupportEntry {
  return { id, supporterName: name, isAnonym: false, quantity, unitName: "Cendol", message: null, createdAt };
}

function fakeClient(pages: SupportEntry[][]) {
  const summary = {
    creatorId: "cid1",
    username: "fuwanime",
    name: "FuwaNime",
    avatar: null,
    unitName: "Cendol",
    unitPrice: 5000,
    unitIcon: null,
    goalTitle: null,
    goalTarget: null,
    goalCollected: null,
  };
  return {
    summary: async () => summary,
    supports: async (_creatorId: string, page: number) => ({
      entries: pages[page - 1] ?? [],
      hasMore: page < pages.length,
    }),
  } as unknown as TrakteerClient;
}

test("sync backfills the whole history once, then stops at the first fully known page", async () => {
  const pool = new FakePool() as unknown as Pool;
  const page1 = [fakeEntry("n3", "Mikii", 1, 3000), fakeEntry("n2", "Singint", 2, 2000)];
  const page2 = [fakeEntry("n1", "Singint", 5, 1000)];

  const first = await syncTrakteer(pool, fakeClient([page1, page2]));
  assert.deepEqual({ inserted: first.inserted, pages: first.pages }, { inserted: 3, pages: 2 });

  const second = await syncTrakteer(pool, fakeClient([page1, page2]));
  assert.deepEqual({ inserted: second.inserted, pages: second.pages }, { inserted: 0, pages: 1 });

  // A new tip arrives on page 1: it is added, then the run walks to page 2 (fully known) and stops.
  const page1New = [fakeEntry("n4", "Aku", 1, 4000), ...page1];
  const third = await syncTrakteer(pool, fakeClient([page1New, page2]));
  assert.deepEqual({ inserted: third.inserted, pages: third.pages }, { inserted: 1, pages: 2 });
});
