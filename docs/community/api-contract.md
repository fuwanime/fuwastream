# Fuwa Community — MVP API Contract (Fuwa Picks)

Baseline: PRD v1.0 reviewed against `main @ 72b1e36b`. This document is the source of truth for Milestone 1/2/3.

## Conventions

- Base path: `/api/v1/community`. JSON only, UTF-8.
- **Methods**: the Caddy edge (`server/docker/Caddyfile`, `@odd_method`) aborts anything except `GET`, `HEAD`, `POST`, `OPTIONS`, plus `DELETE` under `/api/v1/*`. **No `PATCH`/`PUT`** — edits use `POST`.
- Auth: `Authorization: Bearer <accessToken>`. Public endpoints accept the header optionally; when present it is validated and used for `mine`-style flags (`liked`, `saved`, private list visibility). Invalid/expired token on a public endpoint is treated as guest (no 401).
- Errors: `{ "error": "code", "message"?: "human text" }` with the HTTP codes listed per endpoint. Validation errors use `400 { "error": "validation_error", "issues": [...] }` like the rest of the API.
- Timestamps in JSON are epoch milliseconds (`publishedAt`, `updatedAt`, `createdAt`).
- Pagination: `limit` default 20, max 50. Cursors are opaque strings returned as `nextCursor`; clients send them back verbatim. `hasMore` is always present. Formats are documented per sort so tests can assert them.
- Rate limits (server-side, per IP via `createRateLimiter`, in addition to the edge's shared 120 req/min/IP on `/api/v1/*`):
  - publish/create: 10/min
  - edit/items/delete: 30/min (also used by admin report resolve)
  - like/save: 60/min
  - report: 10/min
- Feature flag: `COMMUNITY_ENABLED=false` (env, compose passes it through) makes every community route answer `503 { "error": "community_disabled" }`; unset/`true` = enabled. `ADMIN_USER_IDS` is the moderation allowlist (comma-separated user UUIDs).
- Privacy: public payloads never read `sync_records` directly. The only public identity fields are `username`, profile display `name` (same join comments already use) and `avatarUrl`; XP, borders, history, stats and settings are never exposed. Creator object: `{ "username": "...", "name": "..."|null, "avatarUrl": "/api/v1/avatars/<id>?v=..."|null }`.
- Media types: API accepts `anime | manga | novel`; Android MVP sends only `anime | manga` (mapping local `ANIME`/`MANGA` → lowercase). Novel stays a valid value for forward compatibility.
- `canonicalKey`: output of the app's `matchKey(title)` (`core/src/jvmSharedMain/.../AnimeRepository.kt`): lowercase letters/digits (including non-Latin letters) plus an optional `sN` season suffix. Examples: `sousounofrieren`, `mushokutenseis2`. Server trims + lowercases and requires length 1–160. Do not invent a different format.
- Categories (validated by Zod; not a DB CHECK so the list can grow): `action`, `adventure`, `comedy`, `drama`, `fantasy`, `romance`, `sci-fi`, `slice_of_life`, `sports`, `mystery`, `thriller`, `horror`, `music`, `isekai`, `other`.
- Visibility vs status:
  - `visibility`: `private` (owner only), `unlisted` (anyone with the slug, never in discovery), `public` (discovery + slug).
  - `status`: `published` (default) or `hidden` (moderation only). No `draft` in the MVP.
  - Access rule for `GET /lists/:slug`: owner sees any state; everyone else sees only `status = published` and `visibility IN ('unlisted','public')`; everything else is `404 not_found` (never `403`, to avoid leaking existence).
  - Discovery lists only `visibility = public AND status = published`.
  - Unpublish = `POST /lists/:id` with `visibility: "private"`; delete = `DELETE /lists/:id` (hard delete, content is gone).

## DTOs

### `ListCard`
```json
{
  "id": "uuid",
  "slug": "best-fantasy-anime-for-beginners-x7k2",
  "title": "Best Fantasy Anime for Beginners",
  "description": "A curated list of fantasy anime.",
  "category": "fantasy",
  "itemCount": 8,
  "previewPosters": ["https://...", "https://..."],
  "mediaTypes": ["anime"],
  "likeCount": 3,
  "saveCount": 12,
  "liked": false,
  "saved": true,
  "creator": { "username": "ciel", "name": "Pino", "avatarUrl": "/api/v1/avatars/<userId>?v=1700000000000" },
  "publishedAt": 1766000000000,
  "updatedAt": 1766000000000
}
```
`previewPosters`: first up to 4 non-null `posterUrl` in item order. `mediaTypes`: distinct sorted list of item media types.

### `ListDetail`
All `ListCard` fields plus:
```json
{
  "visibility": "public",
  "status": "published",
  "version": 3,
  "items": [
    {
      "id": "uuid",
      "mediaType": "anime",
      "canonicalKey": "sousounofrieren",
      "title": "Sousou no Frieren",
      "sourceKey": "anilist",
      "sourceId": "154587",
      "posterUrl": "https://...",
      "note": "A great starting point.",
      "position": 0
    }
  ]
}
```
`version` is always returned for the owner; for non-owners it may be omitted/null.

## Endpoints

### 1. `GET /api/v1/community/lists` — discover (public)

Query:
- `sort`: `trending` (default) | `newest` | `most_saved`
- `category`: exact category value
- `mediaType`: `anime` | `manga` | `novel` — matches lists that contain **at least one** item of that type
- `q`: 1–100 chars; case-insensitive substring on `title` and `description` (`%`/`_` escaped, `ILIKE` with `ESCAPE`)
- `limit` 1–50 (default 20), `cursor`

Response `200`: `{ "items": [ListCard], "hasMore": bool, "nextCursor": string|null }`

Sorting and cursor (keyset; timestamp parts are Postgres `timestamptz::text` values, returned verbatim):
- `newest`: `ORDER BY published_at DESC, id DESC`; cursor `<published_at text>|<id>`
- `most_saved`: `ORDER BY save_count DESC, published_at DESC, id DESC`; cursor `<saveCount>|<published_at text>|<id>`
- `trending`: computed `score = (like_count * 2 + save_count * 3) / pow(hours_since_published + 2, 1.5)` with `hours_since_published = GREATEST(0, EXTRACT(EPOCH FROM (now() - published_at)) / 3600)`; `ORDER BY score DESC, published_at DESC, id DESC`; cursor `<score text>|<published_at text>|<id>` (score is the full-precision `double precision::text` value returned by the server).
  - Score is computed at request time; a small drift between pages is accepted for the MVP (documented trade-off). Newest/most_saved cursors are exact keysets.
- Other cursors: `GET /me/lists` = `<updatedAt ISO>|<id>`; `GET /me/saved` = `<saved_at text>|<listId>`; `GET /reports` = `<created_at text>|<id>`.
- Invalid cursor → `400 { "error": "invalid_cursor" }`; unknown `sort`/`category`/`mediaType`/bad `limit` → `400 validation_error`.

### 2. `GET /api/v1/community/lists/:slug` — detail (public, optional auth)

Response `200`: `ListDetail`. Visibility rule above; private/hidden for non-owner → `404 { "error": "not_found" }`.

### 3. `POST /api/v1/community/lists` — publish (auth)

Body:
```json
{
  "title": "Best Fantasy Anime for Beginners",
  "description": "A curated list of fantasy anime.",
  "category": "fantasy",
  "visibility": "public",
  "clientRef": "device-local-list-id-or-uuid",
  "items": [
    {
      "mediaType": "anime",
      "canonicalKey": "sousounofrieren",
      "title": "Sousou no Frieren",
      "sourceKey": "anilist",
      "sourceId": "154587",
      "posterUrl": "https://example.com/poster.jpg",
      "note": "A great starting point."
    }
  ]
}
```
Validation:
- `title` trimmed 3–80; `description` ≤500 (default `""`); `category` enum; `visibility` enum default `public`; `clientRef` optional 1–80 chars.
- `items` 1–100. Per item: `mediaType` enum; `canonicalKey` trimmed+lowercased 1–160, **unique within the request** (`400 duplicate_item`); `title` 1–200; `sourceKey`/`sourceId` ≤80 optional; `posterUrl` optional, must be `https://` absolute URL ≤500 chars; `note` ≤240 optional. Item `position` is assigned from array order (0..n-1); clients do not send position.
- Slug: generated from title (ASCII slugify, lowercase, `-`), truncated to 48 chars, plus a 4-char base36 suffix; uniqueness enforced by DB unique index. Slug is immutable after creation.

Idempotency: when `clientRef` is provided, an existing row for `(owner_id, client_ref)` is returned with `200` (no duplicate is created); a fresh publish returns `201`. Response: `{ "list": ListDetail }`.

### 4. `POST /api/v1/community/lists/:id` — edit metadata/visibility (auth, owner)

Body: `{ "title"?, "description"?, "category"?, "visibility"?, "version"? }`.
- Owner check (`404` when missing/not owner, never `403`).
- `version`: when provided, must equal the current row's `version`, else `409 { "error": "version_conflict", "version": <current> }`.
- Successful update bumps `version` and `updated_at`; `published_at` stays unchanged. Changing `visibility` to `private` unpublishes. Response `200 { "list": ListDetail }`.

### 5. `POST /api/v1/community/lists/:id/items` — replace items (auth, owner)

Body: `{ "items": [...], "version"? }` — same item validation as create, replaces the full item set atomically in a transaction (old rows removed, new inserted with positions 0..n-1). Version check as in edit. Response `200 { "list": ListDetail }`.

### 6. `DELETE /api/v1/community/lists/:id` — delete (auth, owner)

Hard delete; `community_list_items`, `community_list_likes`, `community_list_saves` cascade. `community_reports` rows about the list remain for audit. Response `200 { "ok": true }`; `404 not_found` if missing/not owner.

### 7. Like / unlike

- `POST /api/v1/community/lists/:id/like` (auth) → `200 { "liked": true, "likeCount": n }`
- `DELETE /api/v1/community/lists/:id/like` (auth) → `200 { "liked": false, "likeCount": n }`
- Idempotent (`INSERT ... ON CONFLICT DO NOTHING`, counter updated only when a row was actually inserted/deleted, in one transaction). The list must be visible to the caller per the detail rule, else `404`. Liking your own list is allowed.

### 8. Save / unsave

- `POST /api/v1/community/lists/:id/save` (auth) → `200 { "saved": true, "saveCount": n }`
- `DELETE /api/v1/community/lists/:id/save` (auth) → `200 { "saved": false, "saveCount": n }`
- Same idempotency/visibility rules. Saving never publishes anything about the saver.

### 9. `POST /api/v1/community/lists/:id/report` (auth)

Body: `{ "reason": "spam"|"harassment"|"inappropriate"|"misleading"|"copyright"|"other", "note"?: "..." (≤500) }`.
Stores one report per `(reporter_id, target_type='list', target_id)`; repeat requests are idempotent `200 { "ok": true }`. Unknown reason → `400 validation_error`; unknown/invisible list → `404`. Reporting does not delete or hide anything.

### 10. `GET /api/v1/community/me/lists` (auth)

Own lists in every visibility/status. Sort `updated_at DESC, id DESC`, cursor `<updatedAtMs>|<id>`. Response `{ "items": [ListCard + visibility + status + version], "hasMore", "nextCursor" }`. Private lists are returned with full metadata but not items (fetch detail by slug).

### 11. `GET /api/v1/community/me/saved` (auth)

Lists saved by the caller, newest save first: cursor `<savedAtMs>|<listId>`. Lists no longer visible to the caller (hidden or made private by someone else) are excluded. Response `{ "items": [ListCard], "hasMore", "nextCursor" }`.

## Moderation (contract reserved; milestone 1.5)

- Admin auth: env `ADMIN_USER_IDS` (comma-separated UUIDs). No role column is introduced in MVP.
- `GET /api/v1/community/reports?status=pending|reviewed|resolved|dismissed` (admin, cursor `createdAtMs|id`).
- `POST /api/v1/community/reports/:id/resolve` (admin) `{ "status": "resolved"|"dismissed", "resolutionNote"?: ≤500, "hideList"?: bool }`; sets `resolved_at/now()`, `resolved_by`, `resolution_note`; `hideList: true` sets the list's `status = 'hidden'`.

## Share page & deep link contract (Milestone 3)

- Public page: `https://stream.fuwanime.cyou/picks/:slug` (Next.js web app, separate from this repo; Next 15 App Router). Server component fetches `GET /api/v1/community/lists/:slug` from `https://api.fuwanime.cyou`.
- Preview content: title, creator username/avatar, description, poster collage (up to 4), item count, FuwaStream branding, "Open in FuwaStream" button, install fallback. `unlisted` pages are served but include `<meta name="robots" content="noindex">`; private/hidden/deleted → 404 page.
- Open Graph/Twitter tags: `og:title`, `og:description`, `og:type=website`, `og:url`, `og:image` (dynamic OG image route or static collage fallback), `twitter:card=summary_large_image`.
- Deep link: `https://stream.fuwanime.cyou/picks/:slug` → Android App Links (intent-filter `autoVerify`, host `stream.fuwanime.cyou`, pathPrefix `/picks/`). Requires `https://stream.fuwanime.cyou/.well-known/assetlinks.json` listing release (and debug) signing cert SHA-256 fingerprints. App parser: slug → community detail screen; malformed/unknown → fall back to browser.
- HTML previews must escape all user-provided text.

## Fuwa Social, analytics and admin endpoints (Milestones 3.5/4)

- Share analytics: `POST /api/v1/community/lists/:slug/visit` (public, rate 120/min; counts one daily
  aggregate row in `community_share_visits` for published public/unlisted lists, 404 otherwise; no PII).
  `GET /api/v1/community/lists/:id/analytics` (owner or admin) → `{totalVisits, visits7d, visits30d, daily:[{day,visits}]}`.
  The web share page calls the visit endpoint after rendering via `next/server` `after()` and skips crawler/bot UAs.
- Public profiles: `GET /api/v1/community/profiles/:username` (optional viewer; hidden `is_public=false` profiles 404
  except for the owner) → `{profile:{user, bio, isPublic, showFollowers, showActivity, followers|null, following|null,
  publicLists, isFollowing, isSelf, joinedAt, lists:[ListCard]}}`; only public published lists are included.
- Profile settings: `GET /api/v1/community/me/profile`, `POST /api/v1/community/profiles/me` (auth, any subset of
  `{bio ≤200, isPublic, showFollowers, showActivity}`, empty body → 400).
- Follows: `POST`/`DELETE /api/v1/community/profiles/:username/follow` (auth, idempotent, self → 400
  `cannot_follow_self`, hidden/missing → 404) → `{following, followers}`; `GET .../followers` and `/following`
  (cursor `<created_at text>|<userId>`, hidden when `showFollowers=false` for non-owners → 404).
- Activity feed: `GET /api/v1/community/feed?scope=global|following&limit=&cursor=` (optional viewer;
  `following` requires auth → 401; cursor `<created_at text>|<id>`). Explicit events only:
  `published_collection`, `liked_collection`, `followed_user`; list events require the list to be public+published,
  actor requires `is_public && show_activity`, follow events hide when the target profile is private.
- Admin: `GET /api/v1/community/admin/overview` (auth + admin allowlist) → metrics (pendingReports, publicLists,
  newLists7d, wecu, likes7d, saves7d, follows7d, visitsTotal, visits7d) + topLists. Admin = Google-authenticated
  account (`users.google_sub IS NOT NULL`) whose verified email is in `ADMIN_EMAILS` (default
  `fuwanimereal@gmail.com`); password-only accounts are never admin. Web admin login is Google-only:
  `/api/v1/auth/google/start?platform=web&mode=admin` → Google OAuth → callback rejects non-allowlisted emails with
  `/admin?error=not_admin` (no session/code created) or redirects allowed admins to `/admin?code=...`, which the
  dashboard exchanges via `/api/admin/proxy` → `/api/v1/auth/google/exchange` (admin-only code, 403 if no longer admin).
  Without `mode=admin`, `platform=web` is the normal web-client login: verified Google accounts are created/linked and
  redirected to `/akun?code=...`, exchanged by the same endpoint without the admin-only check.
  The dashboard lives at `/admin` (noindex) and talks to the API only through the same-origin allowlisted proxy. The web
  client itself uses `/api/proxy/*` (account, sync, comments, community allowlist) and stores tokens in localStorage; the
  site edge only forwards GET/POST, so CHROME DELETE calls are sent as POST + `X-Fuwa-Method: DELETE` and translated by
  the proxy.

## Open decisions (tracked in prd-revisions.md)

- Source repo/ownership for the web app (`/srv/fuwastream-web` on the VPS has no git metadata).
- Release signing cert SHA-256 for assetlinks (CI keystore secret).
- Analytics approach for external preview visits (server-side counters vs privacy-friendly web analytics).
