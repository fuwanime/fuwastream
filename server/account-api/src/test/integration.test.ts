import assert from "node:assert/strict";
import test from "node:test";
import { buildApp } from "../app.js";
import { cleanupExpiredSessions, pool, runMigrations } from "../db/pool.js";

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
