import assert from "node:assert/strict";
import test from "node:test";
import { COMMENT_HOURLY_MAX, cleanCommentBody, normalizeCommentKey } from "../routes/comments.js";

test("comment keys are canonical: trimmed, lower-cased and single-spaced", () => {
  assert.equal(normalizeCommentKey("  Frieren  "), "frieren");
  assert.equal(normalizeCommentKey("Sousou no Frieren#Ep12"), "sousou no frieren#ep12");
  assert.equal(normalizeCommentKey("  one\t piece   #ep3 "), "one piece #ep3");
});

test("comment bodies drop NUL bytes and surrounding whitespace but keep inner newlines", () => {
  assert.equal(cleanCommentBody("  baris satu\nbaris dua  "), "baris satu\nbaris dua");
  assert.equal(cleanCommentBody("ha\u0000lo"), "halo");
  assert.equal(cleanCommentBody("   \n\t "), "");
});

test("rate limit constants stay sane", () => {
  assert.equal(COMMENT_HOURLY_MAX, 20);
});
