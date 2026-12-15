import assert from "node:assert/strict";
import test from "node:test";
import {
  generateRecoveryCode,
  generateRefreshToken,
  hashPassword,
  hashToken,
  normalizeRecoveryCode,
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

test("recovery code format, normalization and hash roundtrip", async () => {
  const code = generateRecoveryCode();
  assert.match(code, /^[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}$/);
  const norm = normalizeRecoveryCode(code);
  assert.equal(norm.length, 20);
  assert.equal(normalizeRecoveryCode(`  ${code.toLowerCase().replace(/-/g, " ")}  `), norm);
  const hash = await hashPassword(norm);
  assert.equal(await verifyPassword(norm, hash), true);
  assert.equal(await verifyPassword("WRONG000000000000000", hash), false);
});
