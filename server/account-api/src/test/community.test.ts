import assert from "node:assert/strict";
import test from "node:test";
import {
  communityItemSchema,
  createListSchema,
  normalizeCanonicalKey,
  normalizeCommunityItems,
  reportSchema,
} from "../schemas/community.js";
import { generateSlug, randomSlugSuffix, slugifyTitle } from "../services/community/slugs.js";
import { escapeLike, parseFeedCursor } from "../services/community/discovery.js";
import { isAdminEmail, parseAdminEmails } from "../services/community/moderation.js";

const UUID = "11111111-2222-3333-4444-555555555555";
const TS = "2026-12-21 10:00:00.123456+00";

test("slugifyTitle keeps a readable ascii base and falls back to list", () => {
  assert.equal(slugifyTitle("Best Fantasy Anime for Beginners"), "best-fantasy-anime-for-beginners");
  assert.equal(slugifyTitle("  Café & Crème!  "), "cafe-creme");
  assert.equal(slugifyTitle("日本語のリスト"), "list");
  assert.equal(slugifyTitle("!!!".padEnd(80, "x")), "x".repeat(48));
  assert.equal(slugifyTitle("a".repeat(80)).length, 48);
});

test("generateSlug appends a 4-char base36 suffix", () => {
  assert.equal(generateSlug("Best Fantasy", "ab12"), "best-fantasy-ab12");
  assert.match(randomSlugSuffix(), /^[a-z0-9]{4}$/);
  assert.match(generateSlug("My List"), /^my-list-[a-z0-9]{4}$/);
});

test("normalizeCanonicalKey trims and lowercases", () => {
  assert.equal(normalizeCanonicalKey("  SousouNoFrieren "), "sousounofrieren");
});

test("normalizeCommunityItems trims optionals, assigns positions and rejects duplicates", () => {
  const res = normalizeCommunityItems([
    {
      mediaType: "anime",
      canonicalKey: " SousouNoFrieren ",
      title: " Sousou no Frieren ",
      posterUrl: "https://example.com/a.jpg",
      sourceKey: " ",
      note: "  start here ",
    },
    { mediaType: "manga", canonicalKey: "onepiece", title: "One Piece", posterUrl: "", note: "" },
  ]);
  assert.equal(res.ok, true);
  if (!res.ok) return;
  assert.equal(res.items.length, 2);
  assert.equal(res.items[0].canonicalKey, "sousounofrieren");
  assert.equal(res.items[0].title, "Sousou no Frieren");
  assert.equal(res.items[0].sourceKey, null);
  assert.equal(res.items[0].note, "start here");
  assert.equal(res.items[0].position, 0);
  assert.equal(res.items[1].posterUrl, null);
  assert.equal(res.items[1].note, null);
  assert.equal(res.items[1].position, 1);

  const dup = normalizeCommunityItems([
    { mediaType: "anime", canonicalKey: "sousounofrieren", title: "A" },
    { mediaType: "manga", canonicalKey: "SOUSOUNOFRIEREN", title: "B" },
  ]);
  assert.deepEqual(dup, { ok: false, error: "duplicate_item" });
});

test("item and list schemas enforce bounds and https-only posters", () => {
  assert.equal(communityItemSchema.safeParse({ mediaType: "anime", canonicalKey: "a", title: "T" }).success, true);
  assert.equal(
    communityItemSchema.safeParse({ mediaType: "anime", canonicalKey: "a", title: "T", posterUrl: "http://x.test/a.jpg" })
      .success,
    false
  );
  assert.equal(
    communityItemSchema.safeParse({ mediaType: "anime", canonicalKey: "a", title: "T", posterUrl: "javascript:alert(1)" })
      .success,
    false
  );
  assert.equal(
    communityItemSchema.safeParse({ mediaType: "anime", canonicalKey: "a", title: "T", posterUrl: "" }).success,
    true
  );
  assert.equal(communityItemSchema.safeParse({ mediaType: "book", canonicalKey: "a", title: "T" }).success, false);
  assert.equal(communityItemSchema.safeParse({ mediaType: "anime", canonicalKey: "a", title: "x".repeat(201) }).success, false);
  assert.equal(
    communityItemSchema.safeParse({ mediaType: "anime", canonicalKey: "a", title: "T", note: "x".repeat(241) }).success,
    false
  );

  const baseList = {
    title: "Best Fantasy",
    category: "fantasy",
    items: [{ mediaType: "anime", canonicalKey: "a", title: "T" }],
  };
  assert.equal(createListSchema.safeParse(baseList).success, true);
  assert.equal(createListSchema.safeParse({ ...baseList, title: "ab" }).success, false);
  assert.equal(createListSchema.safeParse({ ...baseList, description: "x".repeat(501) }).success, false);
  assert.equal(createListSchema.safeParse({ ...baseList, category: "unknown" }).success, false);
  assert.equal(createListSchema.safeParse({ ...baseList, visibility: "secret" }).success, false);
  assert.equal(createListSchema.safeParse({ ...baseList, items: [] }).success, false);
  const tooMany = Array.from({ length: 101 }, (_, i) => ({ mediaType: "anime", canonicalKey: `k${i}`, title: "T" }));
  assert.equal(createListSchema.safeParse({ ...baseList, items: tooMany }).success, false);
  assert.equal(createListSchema.safeParse({ ...baseList, clientRef: "" }).success, false);

  assert.equal(reportSchema.safeParse({ reason: "spam" }).success, true);
  assert.equal(reportSchema.safeParse({ reason: "boring" }).success, false);
  assert.equal(reportSchema.safeParse({ reason: "other", note: "x".repeat(501) }).success, false);
});

test("escapeLike escapes backslash, percent and underscore", () => {
  assert.equal(escapeLike("100%_a\\b"), "100\\%\\_a\\\\b");
  assert.equal(escapeLike("plain"), "plain");
});

test("feed cursors parse per sort and reject malformed input", () => {
  assert.deepEqual(parseFeedCursor("newest", `${TS}|${UUID}`), { sort: "newest", ts: TS, id: UUID });
  assert.equal(parseFeedCursor("newest", "nope"), null);
  assert.equal(parseFeedCursor("newest", `${TS}|not-a-uuid`), null);
  assert.equal(parseFeedCursor("newest", `nope|${UUID}`), null);

  assert.deepEqual(parseFeedCursor("most_saved", `12|${TS}|${UUID}`), {
    sort: "most_saved",
    saveCount: 12,
    ts: TS,
    id: UUID,
  });
  assert.equal(parseFeedCursor("most_saved", `-1|${TS}|${UUID}`), null);
  assert.equal(parseFeedCursor("most_saved", `${TS}|${UUID}`), null);

  assert.deepEqual(parseFeedCursor("trending", `1.234567|${TS}|${UUID}`), {
    sort: "trending",
    score: "1.234567",
    ts: TS,
    id: UUID,
  });
  assert.equal(parseFeedCursor("trending", `1.5e-7|${TS}|${UUID}`)?.sort, "trending");
  assert.equal(parseFeedCursor("trending", `abc|${TS}|${UUID}`), null);
  assert.equal(parseFeedCursor("trending", `1.2|nope|${UUID}`), null);
});

test("admin allowlist is parsed from ADMIN_EMAILS with the owner Gmail default", () => {
  const previous = process.env.ADMIN_EMAILS;
  try {
    process.env.ADMIN_EMAILS = " Owner@Gmail.com , second@example.com ";
    assert.deepEqual(parseAdminEmails(), ["owner@gmail.com", "second@example.com"]);
    assert.equal(isAdminEmail("owner@gmail.com"), true);
    assert.equal(isAdminEmail(" OWNER@GMAIL.COM "), true);
    assert.equal(isAdminEmail("other@gmail.com"), false);
    assert.equal(isAdminEmail(null), false);
    delete process.env.ADMIN_EMAILS;
    assert.deepEqual(parseAdminEmails(), ["fuwanimereal@gmail.com"]);
    assert.equal(isAdminEmail("fuwanimereal@gmail.com"), true);
    process.env.ADMIN_EMAILS = "";
    assert.deepEqual(parseAdminEmails(), []);
    assert.equal(isAdminEmail("fuwanimereal@gmail.com"), false);
    assert.deepEqual(parseAdminEmails(" "), []);
  } finally {
    if (previous === undefined) delete process.env.ADMIN_EMAILS;
    else process.env.ADMIN_EMAILS = previous;
  }
});
