# Fuwa Community — PRD v1.0 Revisions (review vs `main @ 72b1e36b`)

PRD v1.0 stays the product source for strategy, personas, metrics and roadmap. The items below are the agreed
changes/clarifications from the repository review. Where this file and the PRD differ, this file + `api-contract.md` win.

## 1. Mandatory corrections

| # | PRD location | Change | Reason |
|---|---|---|---|
| 1 | §7.1 endpoint table | `PATCH /lists/:id` → `POST /lists/:id`; `PUT /lists/:id/items` → `POST /lists/:id/items`; edits include optimistic `version` (409 `version_conflict`) | Caddy `@odd_method` aborts PATCH/PUT (Cloudflare 520); only GET/HEAD/POST/OPTIONS (+DELETE under /api/v1/*) reach Fastify |
| 2 | §5.3/§7.3/§11 | Public share pages live in the separate Next.js web app (`stream.fuwanime.cyou`, deployed at `/srv/fuwastream-web` on the VPS, no git checkout there), not in this repo. Milestone 3 explicitly includes web-repo work; base URL is `NEXT_PUBLIC_SITE_URL` = `https://stream.fuwanime.cyou` | This repo only contains Android/Desktop/core + account-api + nobar; Caddy proxies non-`/api/v1/*` to `host.docker.internal:3000` |
| 3 | FR-05/Milestone 3 | Add App Links tasks: intent-filter `https://stream.fuwanime.cyou/picks/*` (`autoVerify`), `assetlinks.json` served by the web app with release + debug SHA-256 fingerprints, deep-link parser in `LaunchTarget.kt` + tests | Manifest only has `fuwastream://` (anilist, auth, nobar); no HTTPS app links exist today |
| 4 | FR-01/§6.2 | Item `mediaType` MVP = `anime` + `manga` only. `novel` remains valid in the API enum but the app only has `novel_progress` (no novel catalog/collections); novel lists are out of MVP scope | Local `collection_items.media_type` only has `ANIME`/`MANGA` |
| 5 | §7.2 sample | `canonicalKey` is exactly the app `matchKey(title)` output (`sousounofrieren`, `mushokutenseis2`), not `"sousou no frieren"`. Server trims + lowercases, 1–160 chars | `matchKey` already matches titles across sources; a different format breaks dedupe/matching |
| 6 | §6.2 `community_lists.deleted_at` | Dropped. `DELETE` hard-deletes the list (items/likes/saves cascade; reports stay for audit). Unpublish = set `visibility: private` | Same policy as comments; avoids soft-deleted rows leaking through queries |
| 7 | §6.2 status | `status` = `published` (default) or `hidden` (moderation only). No `draft` in MVP | Draft adds UI/state complexity without MVP value; private/unlisted already cover "not public yet" |

## 2. Decisions added during review

- **Reporting**: `community_reports` is a new table (list/profile targets are not comments). It keeps a unique
  `(reporter_id, target_type, target_id)`, a reason enum, and audit columns `resolved_at`, `resolved_by`,
  `resolution_note`, `updated_at`. `POST /api/v1/community/lists/:id/report` is idempotent; reporting never
  hides content. Comment reports remain in `comment_reports`.
- **Moderation admin**: no role column exists. MVP admin = env `ADMIN_USER_IDS` (comma-separated UUIDs);
  report list/resolve endpoints are contracted (`api-contract.md`) and land in milestone 1.5.
- **Visibility/status semantics**: discovery = `visibility=public AND status=published`; slug detail for
  non-owners = `status=published AND visibility IN (unlisted, public)`, everything else 404 (never 403);
  owner always sees their list via bearer token.
- **Publish idempotency & linkage**: create accepts optional `clientRef` (unique per owner) so retries return
  the existing list (`200`) instead of duplicating. Client stores the returned `id`/`slug` locally (DataStore /
  prefs, no Room migration needed). Publishing leaves the local Room collection untouched.
- **Item fields vs local collections**: local `CollectionItemEntity` has `mediaType` (`ANIME`/`MANGA`),
  `contentId`, `title`, `poster`, `addedAt` and no canonical key/note/order. Publish maps:
  `mediaType.lowercase()`, `canonicalKey = matchKey(title)`, `posterUrl` from `poster` (https only),
  `sourceKey/sourceId` optional (provider ids are not uniform → may be omitted in MVP), `position` from the
  editor's order (local lists currently sort by `addedAt DESC`, so reordering happens in the publish editor).
- **DTO/privacy**: creator = `{username, profile display name, avatarUrl}` only. Public endpoints never read
  arbitrary `sync_records`; `favorites`/stats exposure needs an explicit opt-in table in phase 2.
- **Trending**: `score = (like_count*2 + save_count*3) / pow(hours_since_published + 2, 1.5)` computed at
  request time; keyset cursor `score|publishedAtMs|id` (small page-to-page drift accepted for MVP).
  `newest` and `most_saved` use exact keysets. `mediaType` filter means "contains at least one item of that
  type"; `q` is ILIKE on title/description with escaped wildcards.
- **Feature flag (Milestone 0)**: no remote flag system exists. MVP gate = server env `COMMUNITY_ENABLED`
  (route returns 503 `community_disabled` when off) + Android compile-time/settings flag; revisit only if a
  gradual rollout needs remote control.
- **Analytics (WECU)**: no analytics pipeline exists. MVP metrics are derived with SQL from existing tables
  (`community_lists.published_at`, `community_list_likes.liked_at`, `community_list_saves.saved_at`);
  external share/preview analytics are a web-app task and must be privacy-friendly.
- **Nobar events capacity**: room protocol enforces `MAX_MEMBERS = 10` (`server/nobar/src/reducer.js`).
  MVP event RSVP capacity is capped at 10 (or removed in favour of the room limit); raising it means changing
  the worker protocol and tests.
- **Rewind data source**: current monthly recap is local (`ui/stats/StatsScreen.kt`, `watch_daily` per
  device). Cross-device annual Rewind needs a server-side aggregate of private synced stats or an explicit
  "device-local" caveat; scope this in Milestone 6, not before.
- **Comments status**: comments (threads, guest read, rate limits, hard delete + cascade, avatars, username
  rename with 7-day cooldown) are already live; PRD §2's "future" wording is outdated.

## 3. Database changes vs PRD §6.2

- `community_lists`: `version INTEGER NOT NULL DEFAULT 1`, `client_ref VARCHAR(80)` with partial unique
  `(owner_id, client_ref)`, no `deleted_at`; indexes `(visibility,status,published_at DESC,id DESC)`,
  `(visibility,status,save_count DESC,published_at DESC,id DESC)`,
  `(visibility,status,category,published_at DESC,id DESC)`, `(owner_id,updated_at DESC,id DESC)`.
- `community_list_items`: unique `(list_id, canonical_key)` and `(list_id, position)`; `title_snapshot`
  VARCHAR(200); poster URLs validated https-only by Zod (not a DB check).
- `community_list_saves` / `community_list_likes`: composite PK `(user_id, list_id)` (no separate id) +
  index on `list_id`.
- `community_reports`: audit columns (`resolved_at`, `resolved_by`, `resolution_note`, `updated_at`),
  unique `(reporter_id, target_type, target_id)`, indexes on `(target_type,target_id)` and
  `(status, created_at DESC)`.
- Counters (`like_count`, `save_count`) are maintained transactionally: `INSERT ... ON CONFLICT DO NOTHING`
  / `DELETE`, and the counter changes only when the relation row actually changed (same idea as
  `comment_reports` idempotency).
- All owner FKs `ON DELETE CASCADE` so account deletion removes community content.

## 4. Still open (needed before Milestone 3)

1. Source repo / ownership for `/srv/fuwastream-web` (no `.git` on the VPS): where do share-page changes land?
2. Release signing certificate SHA-256 for `assetlinks.json` (from CI keystore secrets) + debug fingerprint.
3. Web analytics choice for external preview visits.
4. Confirm the initial curated seed collections (titles/categories) and which account publishes them.
