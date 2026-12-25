<!-- skill-routing:start -->
## Skill routing

Invoke the matching skill yourself before starting the work. Project: multi-platform (Android + Compose Desktop + KMP `:core` + Rust `fuwa-core` + Fastify/Postgres `server/account-api`). Pipeline: superpowers.

| Situation | Invoke |
|---|---|
| New feature idea / "build X" | `superpowers:brainstorming` → `superpowers:writing-plans` → `superpowers:subagent-driven-development` (long plans: `superpowers:executing-plans`) |
| Writing feature or fix code | `superpowers:test-driven-development` |
| Normal bug, failing test | `superpowers:systematic-debugging` |
| Hard, flaky, intermittent or performance bug | `mattpocock-skills:diagnosing-bugs` |
| Several unrelated failures at once | `superpowers:dispatching-parallel-agents` |
| Review a diff before merge | `ponytail:ponytail-review` (correct, safe, lean) |
| Acting on review feedback | `superpowers:receiving-code-review` |
| About to claim done, commit or open a PR | `superpowers:verification-before-completion` |
| Work finished, merge or PR | `superpowers:finishing-a-development-branch` |
| PR description | `mattpocock-skills:pr` |
| Domain terms, GLOSSARY, ADR | `mattpocock-skills:domain-modeling` |
| Module design, where a seam goes | `mattpocock-skills:codebase-design` |
| Whole-repo quality audit | `ponytail:ponytail-audit` |
| Spec, RFC or design doc for humans | `writing:doc-coauthoring` |

User-only commands for this pipeline: `/mattpocock-skills:handoff` (move to a new session), `/mattpocock-skills:grill-me` (stress-test an idea), `/mattpocock-skills:improve-codebase-architecture`, `/mattpocock-skills:wait-what` (explanation did not land).

Rules:
- One pipeline per feature. Repo holds app/server code only; specs, research, and autopilot ledgers stay outside the repo unless explicitly requested.
- Inside a superpowers plan, superpowers TDD wins over ponytail's "one small test".
- "Review" alone means `ponytail:ponytail-review`; name another review skill to use it instead.
- Brainstorming, specs, plans, grilling, and research reports are written in full. If caveman mode is active, ask the user to type `/caveman off` first.
- `/caveman:caveman-init` pipes a downloaded script into node; leave it unrun.
- Commits and PRs carry no AI co-author lines or AI attribution.
<!-- skill-routing:end -->

---

# FuwaStream Agent Guide

FuwaStream (`com.fuwanime.app`) is an ad-free anime streaming, manga, and light-novel reader spanning Android, Desktop (Windows/Linux), a shared KMP core, a Rust parsing library, and an optional cloud-sync account backend.

- **Android**: Min SDK 24 (Android 7.0+), Compile / Target SDK 37, Kotlin, Jetpack Compose (Material 3 Expressive), Room v17, Media3 ExoPlayer.
- **Shared Core (`:core`)**: Kotlin Multiplatform (`commonMain` + `jvmSharedMain`), Java 17 target (built on JDK 21 in CI).
- **Desktop (`:desktop`)**: Compose Multiplatform Desktop, VLCJ / libVLC, packaged as `.msi` (Windows, bundles libVLC) and `.deb` (Linux).
- **Native Core (`rust/`)**: `fuwa-core` Rust crate loaded via JNA (`cargo-ndk` for Android ABIs, host lib for JVM tests; skippable via `-PskipRust=true`).
- **Account Backend (`server/account-api`)**: Node.js 22, TypeScript, Fastify 5, PostgreSQL 16, Zod, `scrypt`, HS256 JWT (`jose`).
- **Edge & Monitoring (`server/docker`, `server/monitoring`)**: Custom Caddy (`caddy-ratelimit`, scanner aborts), Docker Compose, daily `pg_dump`, Grafana Alloy → Grafana Cloud.
- **Nobar (`server/nobar`)**: Cloudflare Worker for synchronized watch parties.
- **Locales**: Indonesian (`id`, default `values/`), Malay (`ms`), English (`en`), Chinese Simplified (`zh-rCN`). All 4 locales must stay key-complete (`StringsCompletenessTest`).

---

## 1. Architecture & Core Seams

### Multi-Module Layout
- **`:core`** (`core/src/commonMain`, `core/src/jvmSharedMain`):
  - Anime sources (`AnimeStack`, `AnimeApiService`, `OtakudesuSource`, `KuramanimeSource`, `AnimekompiSource`), `RemoteSourcesStore` (`sources.json` kill switches & validated HTTPS host overrides).
  - `BackupTree` (`org.json`-based to preserve 64-bit Long IDs/timestamps without Double precision loss).
  - `CoreAccountClient` (OkHttp + `org.json` HTTP client for `https://api.fuwanime.cyou` with automatic refresh-token rotation).
  - `GitHubApi` + `isNewerRelease` for in-app update checks on both Android and Desktop.
  - Nobar sync protocol.
  - Note: `ThirdPartyHostsTest` scans both `app/src` and `core/src`; any new host must be documented in the host table and privacy policy.
- **`:app` (Android)**:
  - **Manual DI (`AppContainer`)**: No Dagger/Hilt. Singletons live in `AppContainer` (`app/src/main/java/com/fuwanime/FuwaApp.kt`), accessed via `LocalAppContainer.current`.
  - **Local Persistence (`FuwaDatabase`)**: Room v17 (`exportSchema = true`). Every schema bump MUST commit `app/schemas/com.fuwanime.data.local.FuwaDatabase/N.json` (guarded by CI Room schema drift check) and a tested `Migration`.
  - **Preferences (`SettingsStore`)**: Jetpack DataStore Preferences. Sensitive tokens (`fuwa_account_auth.json`, `anilist_auth.json`, `webdav_auth.json`, `applock.xml`) are excluded from Android Auto Backup and wiped by `DataWipe`.
  - **Account & Cloud Sync (`data/account/`, `ui/account/`)**:
    - Strictly optional (entry point in Profile card, no login wall).
    - `AccountSyncRepository` + `AccountSyncDiff`: bidirectional push/pull with tombstone sync (`deletedAt`) for deletable entities and per-key `settingSnapshots` timestamps (stored inside `fuwa_account_auth.json`).
    - UI supports Register (with one-time Recovery Code dialog), Login, Forgot Password (reset via Recovery Code), active device list + revoke, Change Password, Regenerate Recovery Code, and Delete Account (password-confirmed).
  - **Manga Aggregator (`MangaRepository`)**: `MangaSource` registry merging Shinigami, Komiku, WEBTOON, KakaManga, MangaPark, and Rawkuma with Room chapter/link caches and MangaTranslate OCR/translation.
  - **Privacy & Security**: Incognito mode (`IncognitoGate`), Biometric App Lock (`applock.xml` + `FLAG_SECURE`), F-Droid build switch (`FDROID_BUILD=true` sets `BuildConfig.UPDATER=false`).
- **`:desktop`**:
  - Stateless `*Content` composables + thin stateful wrappers in `App.kt` and `AppGraph.kt`.
  - `StateStore` (`state.json` + `.bak` atomic writes) & `Library` reuse Android backup field names while preserving Android-only sections untouched.
  - `DesktopAccountStore` (`account.json`, POSIX `0600`) + `DesktopAccountSync` synchronize favorites, watch history, desktop settings (per-key), and tombstones via `:core`'s `CoreAccountClient`, with auto-sync on startup.
  - `VlcEngine` (VLCJ) for video playback.
- **Account API (`server/account-api`)**:
  - `src/app.ts` (`buildApp()` with Fastify logger redacting `req.headers.authorization`), `src/index.ts` (runs migrations, periodic expired/revoked session cleanup, graceful `SIGTERM`/`SIGINT` shutdown).
  - `src/db/migrations/`: ordered SQL migrations (`001_initial.sql`, `002_recovery_codes.sql`) tracked in `schema_migrations`.
  - `src/routes/auth.ts`: `/register` (returns one-time `recoveryCode`), `/login` (IP + per-identifier rate limits), `/refresh` (atomic rotation), `/logout`, `/me`, `/sessions` (GET + DELETE), `/change-password`, `/recovery-code/regenerate`, `/reset-password` (rotates code + revokes all sessions), `DELETE /account` (requires `{ password }`). Every authenticated request validates session state against `user_sessions` for immediate revocation.
  - `src/routes/sync.ts`: `/sync/push` (LWW + `IS DISTINCT FROM` preserving `server_updated_at` on unchanged rows, append-only immunity for `counted_items`/`unlocked_borders`), `/sync/pull` (cursor pagination never splitting one `server_updated_at`).

---

## 2. Engineering Conventions

- **Pull Requests (mandatory)**:
  - Every change lands through a pull request — never commit or push directly to `main`.
  - Branch from `main` (`feat/...`, `fix/...`, `chore/...`), push the branch, open a PR with `gh pr create`, and let CI run on it.
  - Merge only when the PR is complete: CI green (`build`, `desktop`, `server`), the change verified as described in section 3, and the diff reviewed. Squash-merge and delete the branch afterwards.
  - Small docs-only fixes follow the same path; there is no direct-to-`main` exception.
- **Language Policy**:
  - Code, identifiers, comments, tests, commit messages, and PR titles: **English only** (conventional commits with module scope, e.g. `feat(account): ...`, `fix(desktop): ...`).
  - No AI co-author lines or AI attribution anywhere in commits, PRs, issues, or comments.
- **Room & Backups**:
  - Bump `FuwaDatabase` version + export schema JSON + add migration test for any schema change.
  - Never include auth tokens, app-lock state, or incognito flags in backups.
- **Compose & Strings**:
  - Use Material 3 (`androidx.compose.material3`), `@Immutable` on state models, hoist state, handle loading/empty/error states.
  - Never hardcode UI text; update all 4 locales (`values/`, `values-en/`, `values-ms/`, `values-zh-rCN/`) so `StringsCompletenessTest` passes.
- **Scrapers**:
  - Always guard HTML/regex parsing with `runCatching` and safe fallbacks; never crash on upstream site changes.
- **VPS & Secrets**:
  - Never commit `.env` files, tokens, passwords, or raw VPS IPs to the repository.
  - Never touch `fuwastream-web` (port 3000) when working on the shared VPS.
  - When updating `Caddyfile` on VPS, validate with `fuwa-caddy:edge`, write in-place (`cat new > Caddyfile` to preserve bind-mount inode), then `caddy reload`.

---

## 3. Verification & Testing

Always verify via CI or local builds before claiming done. Explicitly disclose when on-device Android or real Desktop runtime/playback has not been verified.

```bash
# Core + Android unit tests (JUnit4 + Robolectric)
gradle :core:desktopTest :app:testDebugUnitTest -PskipRust=true

# Desktop JVM + screenshot tests (Linux requires libvlc5 vlc-plugin-base)
FUWA_VLC=1 gradle :desktop:test -PskipRust=true

# Rust core tests
cd rust && cargo test --workspace

# Account API build, unit tests, and Postgres integration suite
cd server/account-api
npm ci
npm run build
DATABASE_URL="postgresql://..." JWT_SECRET="at-least-32-chars..." npm test
```

---

## 4. CI/CD, Versioning & Release System (SemVer)

FuwaStream follows Semantic Versioning (`vMAJOR.MINOR.PATCH`).

### Workflows
- **`.github/workflows/build.yml`** (push to `main` / PR / `workflow_dispatch`):
  - `build`: Rust tests + host lib + Android unit tests + release APK + F-Droid switch check + Room schema drift guard + signing cert pin.
  - `desktop`: `:desktop:test` with `libvlc5` + screenshot artifact upload.
  - `server`: `postgres:16-alpine` service container running `npm ci && npm run build && npm test` (unit + full Postgres integration suite).
- **`.github/workflows/release.yml`** + **`.github/workflows/desktop-package.yml`**:
  - Decoupled from regular CI. Triggered via `workflow_dispatch` (recommended, supports `bump_type`, `custom_version`, `notes`, `prerelease`, `dry_run`) or annotated `v*` tag push.
  - Job `release`: builds & verifies signed universal `FuwaStream-X.Y.Z.apk`, uploads R8 `mapping.txt`, creates tag, publishes GitHub Release with `make_latest: true` and the supplied `notes`.
  - Job `desktop` (`needs: release`): builds & attaches `FuwaStream-Desktop-X.Y.Z.msi` (Windows) and `fuwastream-desktop_X.Y.Z_amd64.deb` (Linux). Runs after Android release so a desktop packaging error never blocks the APK.
- **`.github/workflows/deploy-server.yml`** (`workflow_dispatch`):
  - Builds & pushes `ghcr.io/<owner>/fuwastream-account-api:sha-<sha>` + `:latest` on GitHub Actions runner, then deploys over SSH (`docker compose pull && up -d`, `/health` wait loop, optional `deploy_caddy` validate & reload, `docker image prune -f`). Requires `production` environment secrets (`VPS_HOST`, `VPS_SSH_KEY`).
- **`.github/workflows/source-health.yml`**: Scheduled live probe of anime/manga sources.

### Triggering a Release
Before releasing, bump `versionName`/`versionCode` in `app/build.gradle.kts` and `docs/fdroid/com.fuwanime.app.yml` (checked by `VersionConsistencyTest`), merge to `main`, then dispatch:

```bash
gh workflow run release.yml -R fuwanime/fuwastream \
  -f bump_type=custom \
  -f custom_version=4.1.0 \
  -f notes="$(cat ~/Downloads/fuwastream-specs/release-4.1.0.md)"
```

### In-App Update Invariants
- `GitHubApi.latest()` reads `releases/latest`; `isNewerRelease()` compares SemVer numerically.
- `selectApk()` filters strictly `.apk` assets (ignoring `.msi`/`.deb`) and verifies the release signing certificate SHA-256.
- Always pass concise release notes via `-f notes=...` at publish time so the in-app update sheet displays them cleanly without caching auto-generated changelogs.
