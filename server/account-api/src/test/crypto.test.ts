import assert from "node:assert/strict";
import test from "node:test";
import {
  generateRefreshToken,
  hashPassword,
  hashToken,
  signAccessToken,
  verifyAccessToken,
  verifyPassword,
} from "../lib/crypto.js";

test("password hash and verify roundtrip", async () => {
  const hash = await hashPassword("super-secret-pass");
  assert.equal(await verifyPassword("super-secret-pass", hash), true);
  assert.equal(await verifyPassword("wrong-pass", hash), false);
});

test("JWT sign and verify roundtrip", async () => {
  process.env.JWT_SECRET = "0123456789abcdef0123456789abcdef";
  const token = await signAccessToken("user-123", "sess-456");
  const claims = await verifyAccessToken(token);
  assert.equal(claims.sub, "user-123");
  assert.equal(claims.sid, "sess-456");
});

test("refresh token hashing is deterministic", () => {
  const tok = generateRefreshToken();
  assert.ok(tok.length >= 32);
  assert.equal(hashToken(tok), hashToken(tok));
});

