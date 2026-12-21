import assert from "node:assert/strict";
import test from "node:test";
import { buildApp } from "../app.js";
import { cleanupExpiredSessions, pool, runMigrations } from "../db/pool.js";
import { generateRefreshToken, hashToken, signAccessToken } from "../lib/crypto.js";

const hasDb = Boolean(process.env.DATABASE_URL);

test("account-api Postgres integration suite", { skip: !hasDb }, async (t) => {
  process.env.JWT_SECRET = process.env.JWT_SECRET || "0123456789abcdef0123456789abcdef";

  const firstRun = await runMigrations();
  assert.ok(Array.isArray(firstRun));
  const secondRun = await runMigrations();
  assert.deepEqual(secondRun, [], "migrations must be idempotent");

  const app = await buildApp({ logger: false });
  t.after(async () => {
    await app.close();
    await pool.end();
  });

  const suffix = Math.random().toString(36).slice(2, 10);
  const username = `tester_${suffix}`;
  const email = `tester_${suffix}@example.com`;
  const password = "InitialPassword123!";
  let accessToken = "";
  let refreshToken = "";
  let recoveryCode = "";

  await t.test("health returns 200 ok", async () => {
    const res = await app.inject({ method: "GET", url: "/health" });
    assert.equal(res.statusCode, 200);
    assert.deepEqual(res.json(), { ok: true, db: "ok" });
  });

  await t.test("register returns user, tokens and recoveryCode", async () => {
    const res = await app.inject({
      method: "POST",
      url: "/api/v1/auth/register",
      payload: { username, email, password, deviceName: "Phone-A" },
    });
    assert.equal(res.statusCode, 201);
    const body = res.json();
    assert.equal(body.user.username, username);
    assert.equal(body.user.email, email);
    assert.ok(body.accessToken);
    assert.ok(body.refreshToken);
    assert.match(body.recoveryCode, /^[A-Z2-9]{4}(-[A-Z2-9]{4}){4}$/);
    accessToken = body.accessToken;
    refreshToken = body.refreshToken;
    recoveryCode = body.recoveryCode;
  });

  await t.test("case-insensitive duplicate username rejected with 409", async () => {
    const res = await app.inject({
      method: "POST",
      url: "/api/v1/auth/register",
      payload: { username: username.toUpperCase(), email: `other_${suffix}@example.com`, password },
    });
    assert.equal(res.statusCode, 409);
  });

  let secondDeviceToken = "";
  let secondDeviceSessionId = "";

  await t.test("login from second device and list/revoke sessions", async () => {
    const loginRes = await app.inject({
      method: "POST",
      url: "/api/v1/auth/login",
      payload: { identifier: username, password, deviceName: "Desktop-B" },
    });
    assert.equal(loginRes.statusCode, 200);
    secondDeviceToken = loginRes.json().accessToken;

    const sessRes = await app.inject({
      method: "GET",
      url: "/api/v1/auth/sessions",
      headers: { authorization: `Bearer ${accessToken}` },
    });
    assert.equal(sessRes.statusCode, 200);
    const sessions = sessRes.json().sessions as Array<{ id: string; deviceName: string; current: boolean }>;
    assert.equal(sessions.length, 2);
    const other = sessions.find((s) => !s.current);
    assert.ok(other);
    secondDeviceSessionId = other.id;

    const delRes = await app.inject({
      method: "DELETE",
      url: `/api/v1/auth/sessions/${secondDeviceSessionId}`,
      headers: { authorization: `Bearer ${accessToken}` },
    });
    assert.equal(delRes.statusCode, 200);

    const revokedMe = await app.inject({
      method: "GET",
      url: "/api/v1/auth/me",
      headers: { authorization: `Bearer ${secondDeviceToken}` },
    });
    assert.equal(revokedMe.statusCode, 401);
  });

  await t.test("sync push, unchanged no-op, tombstone, append-only, and paginated pull", async () => {
    const now = Date.now();
    const batch = Array.from({ length: 12 }, (_, i) => ({
      entityType: "favorites",
      entityKey: `anime-${i}`,
      payload: { id: `anime-${i}`, title: `Show ${i}` },
      clientUpdatedAt: now + i,
    }));
    batch.push({
      entityType: "unlocked_borders",
      entityKey: "border-gold",
      payload: { id: "border-gold" } as unknown as { id: string; title: string },
      clientUpdatedAt: now + 100,
    });

    const push1 = await app.inject({
      method: "POST",
      url: "/api/v1/sync/push",
      headers: { authorization: `Bearer ${accessToken}` },
      payload: { items: batch },
    });
    assert.equal(push1.statusCode, 200);
    assert.equal(push1.json().acceptedCount, 13);

    // Re-pushing identical rows must accept 0 (preserve server_updated_at)
    const pushSame = await app.inject({
      method: "POST",
      url: "/api/v1/sync/push",
      headers: { authorization: `Bearer ${accessToken}` },
      payload: { items: batch },
    });
    assert.equal(pushSame.statusCode, 200);
    assert.equal(pushSame.json().acceptedCount, 0);

    // Tombstone on favorite succeeds; tombstone on append-only unlocked_borders is ignored (deletedAt forced null)
    const pushDel = await app.inject({
      method: "POST",
      url: "/api/v1/sync/push",
      headers: { authorization: `Bearer ${accessToken}` },
      payload: {
        items: [
          {
            entityType: "favorites",
            entityKey: "anime-0",
            payload: {},
            clientUpdatedAt: now + 500,
            deletedAt: now + 500,
          },
          {
            entityType: "unlocked_borders",
            entityKey: "border-gold",
            payload: { id: "border-gold" },
            clientUpdatedAt: now + 500,
            deletedAt: now + 500,
          },
        ],
      },
    });
    assert.equal(pushDel.statusCode, 200);
    assert.equal(pushDel.json().acceptedCount, 1);

    const pull = await app.inject({
      method: "GET",
      url: "/api/v1/sync/pull?since=0&limit=5",
      headers: { authorization: `Bearer ${accessToken}` },
    });
    assert.equal(pull.statusCode, 200);
    const pullBody = pull.json();
    assert.ok(pullBody.items.length >= 5);
    // All items from push1 shared one server_updated_at, so pagination must not split that timestamp
    const lastTs = pullBody.items[pullBody.items.length - 1].serverUpdatedAt;
    if (pullBody.hasMore) {
      const pull2 = await app.inject({
        method: "GET",
        url: `/api/v1/sync/pull?since=${lastTs}&limit=5`,
        headers: { authorization: `Bearer ${accessToken}` },
      });
      assert.equal(pull2.statusCode, 200);
      const allItems = [...pullBody.items, ...pull2.json().items];
      const deletedFav = allItems.find((i: { entityKey: string }) => i.entityKey === "anime-0");
      assert.ok(deletedFav && deletedFav.deletedAt !== null);
    }
  });

  await t.test("refresh token rotates and rejects reuse", async () => {
    const r1 = await app.inject({
      method: "POST",
      url: "/api/v1/auth/refresh",
      payload: { refreshToken },
    });
    assert.equal(r1.statusCode, 200);
    const oldRefresh = refreshToken;
    accessToken = r1.json().accessToken;
    refreshToken = r1.json().refreshToken;

    const reuse = await app.inject({
      method: "POST",
      url: "/api/v1/auth/refresh",
      payload: { refreshToken: oldRefresh },
    });
    assert.equal(reuse.statusCode, 401);
  });

  const newPassword = "ChangedPassword456!";

  await t.test("change-password validates current password and revokes other sessions", async () => {
    const otherLogin = await app.inject({
      method: "POST",
      url: "/api/v1/auth/login",
      payload: { identifier: email, password, deviceName: "Tablet-C" },
    });
    assert.equal(otherLogin.statusCode, 200);
    const tabletToken = otherLogin.json().accessToken;

    const wrong = await app.inject({
      method: "POST",
      url: "/api/v1/auth/change-password",
      headers: { authorization: `Bearer ${accessToken}` },
      payload: { currentPassword: "WrongPassword!", newPassword },
    });
    assert.equal(wrong.statusCode, 401);

    const ok = await app.inject({
      method: "POST",
      url: "/api/v1/auth/change-password",
      headers: { authorization: `Bearer ${accessToken}` },
      payload: { currentPassword: password, newPassword },
    });
    assert.equal(ok.statusCode, 200);

    // Current session stays valid; other session is revoked
    const meCurrent = await app.inject({
      method: "GET",
      url: "/api/v1/auth/me",
      headers: { authorization: `Bearer ${accessToken}` },
    });
    assert.equal(meCurrent.statusCode, 200);

    const meOther = await app.inject({
      method: "GET",
      url: "/api/v1/auth/me",
      headers: { authorization: `Bearer ${tabletToken}` },
    });
    assert.equal(meOther.statusCode, 401);
  });

  await t.test("regenerate recovery code and reset password", async () => {
    const regen = await app.inject({
      method: "POST",
      url: "/api/v1/auth/recovery-code/regenerate",
      headers: { authorization: `Bearer ${accessToken}` },
      payload: { password: newPassword },
    });
    assert.equal(regen.statusCode, 200);
    const oldCode = recoveryCode;
    recoveryCode = regen.json().recoveryCode;
    assert.notEqual(recoveryCode, oldCode);

    // Old recovery code rejected
    const resetOld = await app.inject({
      method: "POST",
      url: "/api/v1/auth/reset-password",
      payload: { identifier: username, recoveryCode: oldCode, newPassword: "ResetPassword789!" },
    });
    assert.equal(resetOld.statusCode, 401);

    // Valid recovery code (with lowercase & spaces) resets password, rotates code, revokes sessions
    const resetOk = await app.inject({
      method: "POST",
      url: "/api/v1/auth/reset-password",
      payload: {
        identifier: email,
        recoveryCode: recoveryCode.toLowerCase().replace(/-/g, " "),
        newPassword: "ResetPassword789!",
      },
    });
    assert.equal(resetOk.statusCode, 200);
    const freshCode = resetOk.json().recoveryCode;
    assert.match(freshCode, /^[A-Z2-9]{4}(-[A-Z2-9]{4}){4}$/);
    assert.notEqual(freshCode, recoveryCode);

    const oldSessionMe = await app.inject({
      method: "GET",
      url: "/api/v1/auth/me",
      headers: { authorization: `Bearer ${accessToken}` },
    });
    assert.equal(oldSessionMe.statusCode, 401);

    const reLogin = await app.inject({
      method: "POST",
      url: "/api/v1/auth/login",
      payload: { identifier: username, password: "ResetPassword789!", deviceName: "Phone-A" },
    });
    assert.equal(reLogin.statusCode, 200);
    accessToken = reLogin.json().accessToken;
  });

  await t.test("delete account requires password and cuts access immediately", async () => {
    const wrong = await app.inject({
      method: "DELETE",
      url: "/api/v1/auth/account",
      headers: { authorization: `Bearer ${accessToken}` },
      payload: { password: "NotThePassword" },
    });
    assert.equal(wrong.statusCode, 401);

    const ok = await app.inject({
      method: "DELETE",
      url: "/api/v1/auth/account",
      headers: { authorization: `Bearer ${accessToken}` },
      payload: { password: "ResetPassword789!" },
    });
    assert.equal(ok.statusCode, 200);

    const afterMe = await app.inject({
      method: "GET",
      url: "/api/v1/auth/me",
      headers: { authorization: `Bearer ${accessToken}` },
    });
    assert.equal(afterMe.statusCode, 401);

    const cleaned = await cleanupExpiredSessions();
    assert.ok(cleaned >= 0);
  });

  await t.test("donate leaderboard serves cached tips and validates the query", async () => {
    const topName = `Donor_${suffix}`;
    const otherName = `Other_${suffix}`;
    await pool.query(
      `INSERT INTO trakteer_creator (id, creator_id, username, name, unit_name, unit_price, unit_icon, goal_title, goal_target, goal_collected, history_complete, updated_at)
       VALUES (1, 'cid-test', 'fuwanime', 'FuwaNime', 'Cendol', 5000, NULL, 'Server', 200000, 105000, TRUE, now())
       ON CONFLICT (id) DO UPDATE SET unit_price = EXCLUDED.unit_price, goal_title = EXCLUDED.goal_title,
         goal_target = EXCLUDED.goal_target, goal_collected = EXCLUDED.goal_collected, history_complete = TRUE, updated_at = now()`
    );
    await pool.query(
      `INSERT INTO trakteer_supports (id, supporter_name, is_anonym, quantity, unit_name, unit_price, message, created_at)
       VALUES ($1, $2, FALSE, 10, 'Cendol', 5000, 'hi', now() - interval '1 day'),
              ($3, $4, FALSE, 1, 'Cendol', 5000, NULL, now() - interval '2 days')
       ON CONFLICT (id) DO NOTHING`,
      [`it_${suffix}_1`, topName, `it_${suffix}_2`, otherName]
    );

    const res = await app.inject({ method: "GET", url: "/api/v1/donate/leaderboard?period=month&limit=10" });
    assert.equal(res.statusCode, 200);
    const body = res.json();
    assert.equal(body.period, "month");
    assert.equal(body.unit.price, 5000);
    assert.equal(body.goal.title, "Server");
    assert.equal(body.donors[0].name, topName);
    assert.equal(body.donors[0].amount, 50000);
    assert.equal(body.donors[0].rank, 1);
    assert.ok(body.total.amount >= 55000);
    assert.ok(String(res.headers["cache-control"] ?? "").includes("max-age=60"));

    const bad = await app.inject({ method: "GET", url: "/api/v1/donate/leaderboard?period=year" });
    assert.equal(bad.statusCode, 400);

    await pool.query("DELETE FROM trakteer_supports WHERE id = ANY($1::text[])", [[`it_${suffix}_1`, `it_${suffix}_2`]]);
  });

  await t.test("supporter check matches names case-insensitively", async () => {
    const donor = `CaseDonor_${suffix}`;
    await pool.query(
      `INSERT INTO trakteer_supports (id, supporter_name, is_anonym, quantity, unit_name, unit_price, message, created_at)
       VALUES ($1, $2, FALSE, 2, 'Cendol', 5000, NULL, now()) ON CONFLICT (id) DO NOTHING`,
      [`sc_${suffix}`, donor]
    );
    const yes = await app.inject({
      method: "GET",
      url: `/api/v1/donate/supporter?name=${encodeURIComponent(donor.toLowerCase())}`,
    });
    assert.equal(yes.statusCode, 200);
    assert.equal(yes.json().eligible, true);
    assert.equal(yes.json().amount, 10000);

    const no = await app.inject({
      method: "GET",
      url: `/api/v1/donate/supporter?name=${encodeURIComponent(`Nobody_${suffix}`)}`,
    });
    assert.equal(no.statusCode, 200);
    assert.equal(no.json().eligible, false);

    const bad = await app.inject({ method: "GET", url: "/api/v1/donate/supporter" });
    assert.equal(bad.statusCode, 400);

    await pool.query("DELETE FROM trakteer_supports WHERE id = $1", [`sc_${suffix}`]);
  });

  await t.test("trakteer webhook stores a tip once and requires the dashboard token", async () => {
    const prev = process.env.TRAKTEER_WEBHOOK_TOKEN;
    try {
      delete process.env.TRAKTEER_WEBHOOK_TOKEN;
      const unconfigured = await app.inject({
        method: "POST",
        url: "/api/v1/donate/trakteer-webhook",
        payload: { type: "new-tip-success" },
      });
      assert.equal(unconfigured.statusCode, 503);

      process.env.TRAKTEER_WEBHOOK_TOKEN = "wh-token-test-123";
      const denied = await app.inject({
        method: "POST",
        url: "/api/v1/donate/trakteer-webhook",
        headers: { "x-webhook-token": "wrong" },
        payload: { type: "new-tip-success", transaction_id: "x" },
      });
      assert.equal(denied.statusCode, 401);

      const tipId = `wh_${suffix}`;
      const payload = {
        type: "new-tip-success",
        transaction_id: tipId,
        supporter_name: `Webhook_${suffix}`,
        unit: "Cendol",
        quantity: 3,
        price: 15000,
        supporter_message: "hai",
      };
      const first = await app.inject({
        method: "POST",
        url: "/api/v1/donate/trakteer-webhook",
        headers: { "x-webhook-token": "wh-token-test-123" },
        payload,
      });
      assert.equal(first.statusCode, 200);
      assert.equal(first.json().inserted, 1);
      const second = await app.inject({
        method: "POST",
        url: "/api/v1/donate/trakteer-webhook",
        headers: { "x-webhook-token": "wh-token-test-123" },
        payload,
      });
      assert.equal(second.statusCode, 200);
      assert.equal(second.json().inserted, 0);

      const stored = await pool.query("SELECT supporter_name, quantity, unit_price FROM trakteer_supports WHERE id = $1", [tipId]);
      assert.equal(stored.rowCount, 1);
      assert.equal(stored.rows[0].supporter_name, `Webhook_${suffix}`);
      assert.equal(stored.rows[0].unit_price, 5000);

      const other = await app.inject({
        method: "POST",
        url: "/api/v1/donate/trakteer-webhook",
        headers: { "x-webhook-token": "wh-token-test-123" },
        payload: { type: "support-reply", transaction_id: `${tipId}-x` },
      });
      assert.equal(other.statusCode, 200);
      assert.equal(other.json().ignored, true);

      await pool.query("DELETE FROM trakteer_supports WHERE id = $1", [tipId]);
    } finally {
      if (prev === undefined) delete process.env.TRAKTEER_WEBHOOK_TOKEN;
      else process.env.TRAKTEER_WEBHOOK_TOKEN = prev;
    }
  });

  await t.test("comments: guests read, signed-in accounts write, paginate, reply, delete and report", async () => {
    const prevMin = process.env.COMMENTS_MIN_INTERVAL_MS;
    process.env.COMMENTS_MIN_INTERVAL_MS = "0";
    const authorName = `author_${suffix}`;
    const viewerName = `viewer_${suffix}`;
    // Users and sessions are inserted directly: registering through the API would trip the auth endpoint's
    // per-IP rate limit for the tests that follow.
    const makeUser = async (username: string): Promise<string> => {
      const userId = (
        await pool.query<{ id: string }>(`INSERT INTO users (username, password_hash) VALUES ($1, $2) RETURNING id`, [
          username,
          "scrypt:00:00",
        ])
      ).rows[0].id;
      const sessionId = (
        await pool.query<{ id: string }>(
          `INSERT INTO user_sessions (user_id, token_hash, device_name, expires_at)
           VALUES ($1, $2, 'Device-Test', now() + interval '1 day') RETURNING id`,
          [userId, hashToken(generateRefreshToken())]
        )
      ).rows[0].id;
      return signAccessToken(userId, sessionId);
    };
    const authorTok = await makeUser(authorName);
    const viewerTok = await makeUser(viewerName);
    const auth = (t: string) => ({ authorization: `Bearer ${t}` });
    const key = `Frieren #${suffix}`;
    const query = (extra = "") =>
      `/api/v1/comments?kind=anime_series&key=${encodeURIComponent(key)}&limit=10${extra}`;

    try {
      // Validation + auth walls.
      assert.equal((await app.inject({ method: "GET", url: query() })).statusCode, 200);
      assert.equal((await app.inject({ method: "GET", url: "/api/v1/comments?kind=bogus&key=x" })).statusCode, 400);
      assert.equal((await app.inject({ method: "GET", url: "/api/v1/comments?kind=anime_series" })).statusCode, 400);
      assert.equal(
        (await app.inject({ method: "POST", url: "/api/v1/comments", payload: { kind: "anime_series", key, body: "hi" } })).statusCode,
        401
      );
      assert.equal(
        (await app.inject({ method: "POST", url: "/api/v1/comments", headers: auth(authorTok), payload: { kind: "anime_series", key, body: "   " } })).statusCode,
        400
      );

      // Guest view starts empty.
      const empty = await app.inject({ method: "GET", url: query() });
      assert.deepEqual(empty.json().items, []);

      // Author posts a root comment; body is trimmed and the key is normalised.
      const first = await app.inject({
        method: "POST",
        url: "/api/v1/comments",
        headers: auth(authorTok),
        payload: { kind: "anime_series", key: `  ${key.toUpperCase()} `, body: "  Komentar pertama  " },
      });
      assert.equal(first.statusCode, 201);
      const root = first.json();
      assert.equal(root.body, "Komentar pertama");
      assert.equal(root.mine, true);
      assert.equal(root.user.username, authorName);
      assert.equal(root.parentId, null);

      // Viewer replies (one level deep).
      const replyRes = await app.inject({
        method: "POST",
        url: "/api/v1/comments",
        headers: auth(viewerTok),
        payload: { kind: "anime_series", key, body: "Balasan viewer", parentId: root.id },
      });
      assert.equal(replyRes.statusCode, 201);
      const reply = replyRes.json();
      assert.equal(reply.parentId, root.id);

      // Nested replies and cross-thread parents are rejected.
      const nested = await app.inject({
        method: "POST",
        url: "/api/v1/comments",
        headers: auth(authorTok),
        payload: { kind: "anime_series", key, body: "terlalu dalam", parentId: reply.id },
      });
      assert.equal(nested.statusCode, 400);
      assert.equal(nested.json().error, "nesting_too_deep");
      const mismatch = await app.inject({
        method: "POST",
        url: "/api/v1/comments",
        headers: auth(authorTok),
        payload: { kind: "anime_episode", key, body: "beda thread", parentId: root.id },
      });
      assert.equal(mismatch.statusCode, 400);
      assert.equal(mismatch.json().error, "parent_mismatch");

      // Author posts a second root comment after the reply so pagination has three rows.
      const second = await app.inject({
        method: "POST",
        url: "/api/v1/comments",
        headers: auth(authorTok),
        payload: { kind: "anime_series", key, body: "Komentar kedua" },
      });
      assert.equal(second.statusCode, 201);
      const secondId = second.json().id as string;

      // Guest list: newest first, `mine` false, user names present.
      const guestList = await app.inject({ method: "GET", url: query() });
      assert.equal(guestList.statusCode, 200);
      const items = guestList.json().items as Array<{ id: string; mine: boolean; user: { username: string } }>;
      assert.equal(items.length, 3);
      assert.equal(items[0].id, secondId);
      assert.ok(items.every((i) => i.mine === false));
      assert.equal(items.find((i) => i.id === root.id)!.user.username, authorName);

      // With the author's token only their own comments are marked mine.
      const authorList = await app.inject({ method: "GET", url: query(), headers: auth(authorTok) });
      const authorItems = authorList.json().items as Array<{ id: string; mine: boolean }>;
      assert.equal(authorItems.find((i) => i.id === root.id)!.mine, true);
      assert.equal(authorItems.find((i) => i.id === reply.id)!.mine, false);

      // Cursor pagination walks the thread without gaps or duplicates.
      const page1 = await app.inject({ method: "GET", url: `/api/v1/comments?kind=anime_series&key=${encodeURIComponent(key)}&limit=2` });
      assert.equal(page1.json().items.length, 2);
      assert.equal(page1.json().hasMore, true);
      const cursor = page1.json().nextCursor as string;
      assert.ok(cursor);
      const page2 = await app.inject({
        method: "GET",
        url: `/api/v1/comments?kind=anime_series&key=${encodeURIComponent(key)}&limit=2&cursor=${encodeURIComponent(cursor)}`,
      });
      assert.equal(page2.statusCode, 200);
      assert.deepEqual(
        [...page1.json().items, ...page2.json().items].map((i: { id: string }) => i.id),
        [secondId, reply.id, root.id]
      );
      assert.equal(page2.json().hasMore, false);
      assert.equal(
        (await app.inject({ method: "GET", url: `/api/v1/comments?kind=anime_series&key=x&cursor=nope` })).statusCode,
        400
      );

      // Short gap between two comments from the same account is rate limited.
      process.env.COMMENTS_MIN_INTERVAL_MS = "5000";
      const limited = await app.inject({
        method: "POST",
        url: "/api/v1/comments",
        headers: auth(authorTok),
        payload: { kind: "anime_series", key, body: "spam" },
      });
      assert.equal(limited.statusCode, 429);
      assert.equal(limited.json().error, "rate_limited");
      process.env.COMMENTS_MIN_INTERVAL_MS = "0";

      // Only the author can delete; the comment (and its replies) are removed for good.
      assert.equal(
        (await app.inject({ method: "DELETE", url: `/api/v1/comments/${root.id}`, headers: auth(viewerTok) })).statusCode,
        404
      );
      const del = await app.inject({ method: "DELETE", url: `/api/v1/comments/${root.id}`, headers: auth(authorTok) });
      assert.equal(del.statusCode, 200);
      assert.equal(del.json().ok, true);
      const afterDel = await app.inject({ method: "GET", url: query() });
      const remaining = afterDel.json().items as Array<{ id: string; body: string; user: unknown }>;
      assert.deepEqual(remaining.map((i) => i.id), [secondId]);
      assert.equal((await pool.query("SELECT COUNT(*)::int AS n FROM comments WHERE id = ANY($1::uuid[])", [[root.id, reply.id]])).rows[0].n, 0);
      assert.equal(
        (await app.inject({ method: "DELETE", url: `/api/v1/comments/${root.id}`, headers: auth(authorTok) })).statusCode,
        404
      );

      // Reports: one per account and comment, idempotent, signed-in only.
      assert.equal(
        (await app.inject({ method: "POST", url: `/api/v1/comments/${secondId}/report`, payload: {} })).statusCode,
        401
      );
      const rep1 = await app.inject({
        method: "POST",
        url: `/api/v1/comments/${secondId}/report`,
        headers: auth(viewerTok),
        payload: { reason: "spam" },
      });
      assert.equal(rep1.statusCode, 200);
      const rep2 = await app.inject({
        method: "POST",
        url: `/api/v1/comments/${secondId}/report`,
        headers: auth(viewerTok),
        payload: { reason: "spam" },
      });
      assert.equal(rep2.statusCode, 200);
      assert.equal(
        (await app.inject({ method: "POST", url: "/api/v1/comments/00000000-0000-0000-0000-000000000000/report", headers: auth(viewerTok), payload: {} })).statusCode,
        404
      );
      const reported = await pool.query("SELECT COUNT(*)::int AS n FROM comment_reports WHERE comment_id = $1", [secondId]);
      assert.equal(reported.rows[0].n, 1);
    } finally {
      if (prevMin === undefined) delete process.env.COMMENTS_MIN_INTERVAL_MS;
      else process.env.COMMENTS_MIN_INTERVAL_MS = prevMin;
      await pool.query("DELETE FROM users WHERE username = ANY($1::text[])", [[authorName, viewerName]]);
    }
  });

  await t.test("username change enforces validation, uniqueness and a 7-day cooldown", async () => {
    const uSuffix = `${Date.now().toString(36)}${Math.floor(Math.random() * 10_000)}`;
    const nameA = `rename_a_${uSuffix}`;
    const nameB = `rename_b_${uSuffix}`;
    const nameNew = `renamed_${uSuffix}`;
    const nameNext = `renamed2_${uSuffix}`;
    const makeAccount = async (username: string) => {
      const id = (
        await pool.query<{ id: string }>(`INSERT INTO users (username, password_hash) VALUES ($1, $2) RETURNING id`, [
          username,
          "scrypt:00:00",
        ])
      ).rows[0].id;
      const sid = (
        await pool.query<{ id: string }>(
          `INSERT INTO user_sessions (user_id, token_hash, device_name, expires_at)
           VALUES ($1, $2, 'Device-Rename', now() + interval '1 day') RETURNING id`,
          [id, hashToken(generateRefreshToken())]
        )
      ).rows[0].id;
      return { id, token: await signAccessToken(id, sid) };
    };
    const a = await makeAccount(nameA);
    const b = await makeAccount(nameB);
    const patch = (token: string, username: unknown) =>
      app.inject({
        method: "POST",
        url: "/api/v1/auth/username",
        headers: { authorization: `Bearer ${token}` },
        payload: { username },
      });
    try {
      assert.equal(
        (await app.inject({ method: "POST", url: "/api/v1/auth/username", payload: { username: nameNew } })).statusCode,
        401
      );
      for (const bad of ["ab", "bad name", "x".repeat(33), "emoji😀"]) {
        assert.equal((await patch(a.token, bad)).statusCode, 400);
      }
      const same = await patch(a.token, nameA);
      assert.equal(same.statusCode, 400);
      assert.equal(same.json().error, "username_unchanged");

      // Taken names are rejected case-insensitively without consuming the cooldown.
      const taken = await patch(a.token, nameB.toUpperCase());
      assert.equal(taken.statusCode, 409);
      assert.equal(taken.json().error, "username_taken");

      const before = Date.now();
      const ok = await patch(a.token, nameNew);
      assert.equal(ok.statusCode, 200);
      assert.equal(ok.json().user.username, nameNew);
      const nextAt = ok.json().user.usernameNextChangeAt as number;
      assert.ok(nextAt >= before + 7 * 86_400_000 - 60_000 && nextAt <= before + 7 * 86_400_000 + 60_000);

      const me = await app.inject({ method: "GET", url: "/api/v1/auth/me", headers: { authorization: `Bearer ${a.token}` } });
      assert.equal(me.json().username, nameNew);
      assert.equal(me.json().usernameNextChangeAt, nextAt);

      const cooling = await patch(a.token, nameNext);
      assert.equal(cooling.statusCode, 429);
      assert.equal(cooling.json().error, "username_cooldown");
      assert.equal(cooling.json().nextChangeAt, nextAt);

      // The freed old name can be claimed by another account.
      const claim = await patch(b.token, nameA);
      assert.equal(claim.statusCode, 200);
      assert.equal(claim.json().user.username, nameA);

      // Once the window has passed the first account may rename again.
      await pool.query("UPDATE users SET username_changed_at = now() - interval '8 days' WHERE id = $1", [a.id]);
      const again = await patch(a.token, nameNext);
      assert.equal(again.statusCode, 200);
      assert.equal(again.json().user.username, nameNext);

      // Comments show the new username right away (they join users live).
      const posted = await app.inject({
        method: "POST",
        url: "/api/v1/comments",
        headers: { authorization: `Bearer ${a.token}` },
        payload: { kind: "anime_series", key: `rename_${uSuffix}`, body: "halo" },
      });
      assert.equal(posted.statusCode, 201);
      assert.equal(posted.json().user.username, nameNext);
    } finally {
      await pool.query("DELETE FROM users WHERE id = ANY($1::uuid[])", [[a.id, b.id]]);
    }
  });

  await t.test("profile avatars upload, serve publicly and show up on comments", async () => {
    const vSuffix = `${Date.now().toString(36)}${Math.floor(Math.random() * 10_000)}`;
    const name = `avatar_${vSuffix}`;
    const userId = (
      await pool.query<{ id: string }>(`INSERT INTO users (username, password_hash) VALUES ($1, $2) RETURNING id`, [
        name,
        "scrypt:00:00",
      ])
    ).rows[0].id;
    const sid = (
      await pool.query<{ id: string }>(
        `INSERT INTO user_sessions (user_id, token_hash, device_name, expires_at)
         VALUES ($1, $2, 'Device-Avatar', now() + interval '1 day') RETURNING id`,
        [userId, hashToken(generateRefreshToken())]
      )
    ).rows[0].id;
    const authz = { authorization: `Bearer ${await signAccessToken(userId, sid)}` };
    const png = Buffer.alloc(96, 5);
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]).copy(png);
    try {
      assert.equal(
        (await app.inject({ method: "POST", url: "/api/v1/profile/avatar", payload: { mime: "image/png", data: png.toString("base64") } }))
          .statusCode,
        401
      );
      assert.equal(
        (
          await app.inject({
            method: "POST",
            url: "/api/v1/profile/avatar",
            headers: authz,
            payload: { mime: "image/png", data: Buffer.alloc(96).toString("base64") },
          })
        ).statusCode,
        400
      );
      assert.equal(
        (
          await app.inject({
            method: "POST",
            url: "/api/v1/profile/avatar",
            headers: authz,
            payload: { mime: "image/jpeg", data: png.toString("base64") },
          })
        ).statusCode,
        400
      );

      const up = await app.inject({
        method: "POST",
        url: "/api/v1/profile/avatar",
        headers: authz,
        payload: { mime: "image/png", data: png.toString("base64") },
      });
      assert.equal(up.statusCode, 200);
      const avatarUrl = up.json().avatarUrl as string;
      assert.match(avatarUrl, new RegExp(`^/api/v1/avatars/${userId}\\?v=\\d+$`));

      const img = await app.inject({ method: "GET", url: avatarUrl });
      assert.equal(img.statusCode, 200);
      assert.equal(img.headers["content-type"], "image/png");
      assert.deepEqual(img.rawPayload, png);
      assert.equal((await app.inject({ method: "GET", url: "/api/v1/avatars/not-a-uuid" })).statusCode, 404);

      const key = `avatar_thread_${vSuffix}`;
      const posted = await app.inject({
        method: "POST",
        url: "/api/v1/comments",
        headers: authz,
        payload: { kind: "anime_series", key, body: "fotoku" },
      });
      assert.equal(posted.statusCode, 201);
      assert.equal(posted.json().user.avatarUrl, avatarUrl);
      const listed = await app.inject({ method: "GET", url: `/api/v1/comments?kind=anime_series&key=${encodeURIComponent(key)}` });
      assert.equal(listed.json().items[0].user.avatarUrl, avatarUrl);

      // Replacing the picture changes the cache-busting version and the served bytes.
      const jpeg = Buffer.alloc(96, 8);
      Buffer.from([0xff, 0xd8, 0xff, 0xe0]).copy(jpeg);
      const replaced = await app.inject({
        method: "POST",
        url: "/api/v1/profile/avatar",
        headers: authz,
        payload: { mime: "image/jpeg", data: jpeg.toString("base64") },
      });
      assert.equal(replaced.statusCode, 200);
      const newUrl = replaced.json().avatarUrl as string;
      assert.notEqual(newUrl, avatarUrl);
      const img2 = await app.inject({ method: "GET", url: newUrl });
      assert.equal(img2.headers["content-type"], "image/jpeg");
      assert.deepEqual(img2.rawPayload, jpeg);

      // Removing falls back to the initials circle on comments.
      assert.equal((await app.inject({ method: "DELETE", url: "/api/v1/profile/avatar", headers: authz })).statusCode, 200);
      assert.equal((await app.inject({ method: "GET", url: newUrl })).statusCode, 404);
      const after = await app.inject({ method: "GET", url: `/api/v1/comments?kind=anime_series&key=${encodeURIComponent(key)}` });
      assert.equal(after.json().items[0].user.avatarUrl, null);
    } finally {
      await pool.query("DELETE FROM users WHERE id = $1", [userId]);
    }
  });

  await t.test("register without email succeeds and allows username login", async () => {
    const uNoEmail = `noemail_${suffix}`;
    const pw = "NoEmailPass123!";
    const reg = await app.inject({
      method: "POST",
      url: "/api/v1/auth/register",
      payload: { username: uNoEmail, password: pw, deviceName: "Phone-NoEmail" },
    });
    assert.equal(reg.statusCode, 201);
    assert.equal(reg.json().user.email, null);
    const tok = reg.json().accessToken;

    const del = await app.inject({
      method: "DELETE",
      url: "/api/v1/auth/account",
      headers: { authorization: `Bearer ${tok}` },
      payload: { password: pw },
    });
    assert.equal(del.statusCode, 200);
  });
});
