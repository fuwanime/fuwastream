import test from "node:test";
import assert from "node:assert/strict";
import { reduce, newRoom, MAX_MEMBERS } from "../src/reducer.js";

const j = (o) => JSON.stringify(o);
const hello = (id, host = false, extra = {}) => j({ t: "hello", id, name: "n", border: "b", host, ...extra });
function run(room, conn, raw, now) { return reduce(room, { type: "message", conn, raw }, now); }
function join(room, conn, id, host, now = 1000) { return run(room, conn, hello(id, host), now); }
const find = (out, to, t) => out.find((o) => o.to === to && o.msg.t === t)?.msg;

test("create/join/welcome", () => {
  let r = join(newRoom(), "c1", "A", true);
  const w = find(r.out, "c1", "welcome");
  assert.equal(w.you, "A"); assert.equal(w.host, "A"); assert.equal(w.state, null); assert.equal(w.now, 1000);
  assert.deepEqual(w.members, [{ id: "A", name: "n", border: "b", host: true }]);
  r = join(r.room, "c2", "B", false, 2000);
  assert.equal(find(r.out, "c2", "welcome").host, "A");
  assert.equal(find(r.out, "all", "members").members.length, 2);
});

test("name cut to 16", () => {
  const r = run(newRoom(), "c1", hello("A", true, { name: "x".repeat(40) }), 1);
  assert.equal(r.room.members[0].name.length, 16);
});

test("host transfer to oldest, empty wipes", () => {
  let r = join(newRoom(), "c1", "A", true, 1).room;
  r = join(r, "c2", "B", false, 2).room;
  r = join(r, "c3", "C", false, 3).room;
  let x = reduce(r, { type: "leave", conn: "c1" }, 5);
  assert.equal(x.room.hostId, "B");
  assert.ok(find(x.out, "all", "members").members.find((m) => m.id === "B").host);
  x = reduce(x.room, { type: "leave", conn: "c2" }, 6);
  x = reduce(x.room, { type: "leave", conn: "c3" }, 7);
  assert.ok(x.empty); assert.equal(x.room.hostId, null); assert.deepEqual(x.room.chat, []); assert.equal(x.room.lastState, null);
});

test("empty-room wipe clears chat", () => {
  let r = join(newRoom(), "c1", "A", true).room;
  r = run(r, "c1", j({ t: "chat", text: "hi" }), 2000).room;
  assert.equal(r.chat.length, 1);
  r = reduce(r, { type: "leave", conn: "c1" }, 3000).room;
  r = join(r, "c2", "B", true, 4000).room;
  assert.deepEqual(r.chat, []);
});

test("non-host state rejected; everyone toggle", () => {
  let r = join(newRoom(), "c1", "A", true).room;
  r = join(r, "c2", "B").room;
  const st = j({ t: "state", playing: true, pos: 10, ep: "e", anime: "a", seq: 1 });
  let x = run(r, "c2", st, 5000);
  assert.equal(x.out.length, 0); assert.equal(x.room.lastState, null);
  x = run(r, "c2", j({ t: "control", everyone: true }), 5000);
  assert.equal(x.room.everyone, false); // guest cannot toggle
  r = run(r, "c1", j({ t: "control", everyone: true }), 5000).room;
  assert.equal(r.everyone, true);
  x = run(r, "c2", st, 6000);
  assert.deepEqual(x.out[0].to, "others");
  assert.equal(x.out[0].msg.by, "B"); assert.equal(x.out[0].msg.at, 6000);
  // late joiner gets last state in welcome
  const w = find(join(x.room, "c3", "C").out, "c3", "welcome");
  assert.equal(w.state.by, "B");
});

test("state throttle 300ms per sender", () => {
  let r = join(newRoom(), "c1", "A", true).room;
  const st = j({ t: "state", playing: true, pos: 1, ep: "e", anime: "a", seq: 1 });
  assert.equal(run(r, "c1", st, 1000).out.length, 1);
  r = run(r, "c1", st, 1000).room;
  assert.equal(run(r, "c1", st, 1200).out.length, 0);
  assert.equal(run(r, "c1", st, 1300).out.length, 1);
});

test("chat trim, empty drop, cut, control chars", () => {
  const r = join(newRoom(), "c1", "A", true).room;
  assert.equal(run(r, "c1", j({ t: "chat", text: "   " }), 2000).out.length, 0);
  const m = run(r, "c1", j({ t: "chat", text: "  a\u0000b\n" + "z".repeat(300) }), 2000).out[0].msg;
  assert.equal(m.text.startsWith("ab"), true); assert.equal(m.text.length, 150);
});

test("chat rate limit 5 per 10s", () => {
  let r = join(newRoom(), "c1", "A", true).room;
  for (let i = 0; i < 5; i++) r = run(r, "c1", j({ t: "chat", text: "x" }), 2000 + i).room;
  const x = run(r, "c1", j({ t: "chat", text: "x" }), 2100);
  assert.deepEqual(x.out[0].msg, { t: "error", code: "rate" });
  assert.equal(run(x.room, "c1", j({ t: "chat", text: "x" }), 12100).out[0].msg.t, "chat");
});

test("chat ring buffer keeps 50", () => {
  let r = join(newRoom(), "c1", "A", true).room;
  for (let i = 0; i < 60; i++) r = run(r, "c1", j({ t: "chat", text: "m" + i }), 1e6 + i * 20_000).room;
  assert.equal(r.chat.length, 50); assert.equal(r.chat[0].text, "m10");
});

test("full room", () => {
  let r = newRoom();
  for (let i = 0; i < MAX_MEMBERS; i++) r = join(r, "c" + i, "U" + i, i === 0).room;
  const x = join(r, "cx", "X", false);
  assert.deepEqual(x.out[0].msg, { t: "error", code: "full" });
  assert.equal(x.room.members.length, MAX_MEMBERS);
});

test("same device id reconnect replaces old conn", () => {
  let r = join(newRoom(), "c1", "A", true).room;
  const x = join(r, "c2", "A", true);
  assert.deepEqual(x.out[0], { close: "c1" });
  assert.equal(x.room.members.length, 1); assert.equal(x.room.hostId, "A");
});

test("bad json / unknown / before hello -> bad; ping; react", () => {
  const r0 = newRoom();
  assert.equal(run(r0, "c1", "{nope", 1).out[0].msg.code, "bad");
  assert.equal(run(r0, "c1", j({ t: "chat", text: "x" }), 1).out[0].msg.code, "bad");
  const r = join(r0, "c1", "A", true).room;
  assert.equal(run(r, "c1", j({ t: "zzz" }), 1).out[0].msg.code, "bad");
  assert.deepEqual(run(r, "c1", j({ t: "ping", c: 7 }), 99).out[0].msg, { t: "pong", c: 7, s: 99 });
  assert.equal(run(r, "c1", j({ t: "react", e: 9 }), 1).out[0].msg.code, "bad");
  assert.deepEqual(run(r, "c1", j({ t: "react", e: 3 }), 1).out[0].msg, { t: "react", from: "A", e: 3 });
});

test("public room: host opens and closes it, guest cannot", () => {
  let r = join(newRoom(), "c1", "A", true).room;
  assert.equal(r.public, false);
  r = join(r, "c2", "B").room;
  let x = run(r, "c2", j({ t: "public", on: true }), 3000);
  assert.equal(x.room.public, false); // guest cannot toggle
  assert.equal(x.out.length, 0);
  x = run(r, "c1", j({ t: "public", on: true }), 3000);
  assert.equal(x.room.public, true);
  assert.deepEqual(x.out[0], { to: "all", msg: { t: "public", on: true } });
  x = run(x.room, "c1", j({ t: "public", on: false }), 4000);
  assert.equal(x.room.public, false);
  assert.deepEqual(x.out[0].msg, { t: "public", on: false });
  // malformed flag ignored
  x = run(x.room, "c1", j({ t: "public", on: "yes" }), 5000);
  assert.equal(x.room.public, false); assert.equal(x.out.length, 0);
});

test("creator hello with public:true opens the room; guests cannot", () => {
  let r = join(newRoom(), "c1", "A", true);
  assert.equal(r.room.public, false);
  const w = find(r.out, "c1", "welcome");
  assert.equal(w.public, false);
  r = join(newRoom(), "c1", "A", true, 1000); // baseline
  const opened = run(newRoom(), "c1", hello("A", true, { public: true }), 1000);
  assert.equal(opened.room.public, true);
  assert.equal(find(opened.out, "c1", "welcome").public, true);
  // a later joiner claiming host=true with public:true is not the host
  const guest = join(opened.room, "c2", "B", true, 2000);
  assert.equal(guest.room.public, true);
  assert.equal(guest.room.hostId, "A");
});

test("state keeps the trimmed anime title for the public listing", () => {
  let r = join(newRoom(), "c1", "A", true).room;
  const st = (title) => j({ t: "state", playing: true, pos: 1, ep: "e", anime: "a", title, seq: 1 });
  let x = run(r, "c1", st("  One Piece \u0007 "), 1000);
  assert.equal(x.room.lastState.title, "One Piece");
  // a follow-up state without a title keeps the last one
  x = run(x.room, "c1", st(""), 2000);
  assert.equal(x.room.lastState.title, "One Piece");
  // oversized titles are cut to 120 chars
  x = run(x.room, "c1", st("x".repeat(300)), 3000);
  assert.equal(x.room.lastState.title.length, 120);
});
