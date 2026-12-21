import assert from "node:assert/strict";
import test from "node:test";
import { MAX_AVATAR_BYTES, avatarPath, decodeAvatar } from "../lib/avatar.js";

function withHeader(header: number[], size = 96, fill = 7): Buffer {
  const buf = Buffer.alloc(size, fill);
  Buffer.from(header).copy(buf);
  return buf;
}

const png = withHeader([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
const jpeg = withHeader([0xff, 0xd8, 0xff, 0xe0]);
const webp = (() => {
  const buf = Buffer.alloc(96, 3);
  buf.write("RIFF", 0);
  buf.write("WEBP", 8);
  return buf;
})();

test("avatar decode accepts matching magic bytes and rejects bad input", () => {
  const ok = decodeAvatar("image/png", png.toString("base64"));
  assert.equal(ok.ok, true);
  if (ok.ok) {
    assert.equal(ok.contentType, "image/png");
    assert.deepEqual(ok.bytes, png);
  }
  assert.equal(decodeAvatar("image/jpeg", jpeg.toString("base64")).ok, true);
  assert.equal(decodeAvatar("image/webp", webp.toString("base64")).ok, true);

  assert.deepEqual(decodeAvatar("image/jpeg", png.toString("base64")), { ok: false, error: "mime_mismatch" });
  assert.deepEqual(decodeAvatar("image/gif", png.toString("base64")), { ok: false, error: "unsupported_type" });
  assert.deepEqual(decodeAvatar("image/png", "not base64!!"), { ok: false, error: "invalid_base64" });
  assert.deepEqual(decodeAvatar("image/png", Buffer.alloc(16).toString("base64")), { ok: false, error: "too_small" });
  const huge = withHeader([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a], MAX_AVATAR_BYTES + 1);
  assert.deepEqual(decodeAvatar("image/png", huge.toString("base64")), { ok: false, error: "too_large" });
});

test("avatarPath cache-busts by update time", () => {
  assert.equal(avatarPath("user-1", null), null);
  assert.equal(avatarPath("abc", new Date(1_700_000_000_000)), "/api/v1/avatars/abc?v=1700000000000");
});
