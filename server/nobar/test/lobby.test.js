import test from "node:test";
import assert from "node:assert/strict";
import { roomSummary, sameSummary, liveRooms, Lobby, LOBBY_STALE_MS, LOBBY_REFRESH_MS } from "../src/lobby.js";
import { newRoom } from "../src/reducer.js";

const member = (id, name, joinedAt = 1) => ({ conn: `c-${id}`, id, name, border: null, joinedAt });

function publicRoom(extra = {}) {
  return {
    ...newRoom(),
    hostId: "A",
    public: true,
    members: [member("A", "Andra"), member("B", "Budi", 2)],
    lastState: { t: "state", playing: true, pos: 10, ep: "ep1", anime: "a1", title: "One Piece", seq: 1, by: "A", at: 5 },
    ...extra,
  };
}

test("summary lists a public room with host, count and playing title", () => {
  const s = roomSummary("ABC234", publicRoom(), 9000);
  assert.deepEqual(s, { code: "ABC234", host: "Andra", members: 2, anime: "a1", episode: "ep1", title: "One Piece", at: 9000 });
});

test("summary is null for private or empty rooms", () => {
  assert.equal(roomSummary("ABC234", publicRoom({ public: false }), 9000), null);
  assert.equal(roomSummary("ABC234", publicRoom({ members: [] }), 9000), null);
  assert.equal(roomSummary("ABC234", publicRoom({ lastState: null }), 9000).title, null);
});

test("summary equality ignores the refresh timestamp", () => {
  const a = roomSummary("ABC234", publicRoom(), 1000);
  const b = roomSummary("ABC234", publicRoom(), 2000);
  const c = roomSummary("ABC234", publicRoom({ members: [member("A", "Andra")] }), 1000);
  assert.equal(sameSummary(a, b), true);
  assert.equal(sameSummary(a, c), false);
  assert.equal(sameSummary(a, null), false);
});

test("liveRooms drops entries older than the stale window", () => {
  const now = 10 * LOBBY_STALE_MS;
  const rooms = [{ code: "ABC234", at: now - 1 }, { code: "DEF567", at: now - LOBBY_STALE_MS - 1 }];
  assert.deepEqual(liveRooms(rooms, now).map((r) => r.code), ["ABC234"]);
  assert.ok(LOBBY_REFRESH_MS < LOBBY_STALE_MS);
});

/** Minimal Durable Object storage backed by a Map, enough for the Lobby handlers. */
function fakeState() {
  const data = new Map();
  return {
    data,
    storage: {
      put: async (k, v) => { data.set(k, v); },
      get: async (k) => data.get(k),
      delete: async (k) => { data.delete(k); },
      list: async ({ prefix = "" } = {}) => new Map([...data].filter(([k]) => k.startsWith(prefix))),
    },
  };
}

const post = (body) => ({ method: "POST", body: JSON.stringify(body) });

test("lobby upsert, list and remove", async () => {
  const state = fakeState();
  const lobby = new Lobby(state);
  assert.equal((await lobby.fetch(new Request("https://lobby/upsert", post({ code: "bad" })))).status, 400);
  const a = roomSummary("ABC234", publicRoom(), Date.now());
  const b = roomSummary("DEF567", publicRoom(), Date.now() - 5);
  await lobby.fetch(new Request("https://lobby/upsert", post(a)));
  await lobby.fetch(new Request("https://lobby/upsert", post(b)));
  let rooms = (await (await lobby.fetch(new Request("https://lobby/list"))).json()).rooms;
  assert.deepEqual(rooms.map((r) => r.code), ["ABC234", "DEF567"]); // newest first
  await lobby.fetch(new Request("https://lobby/remove", post({ code: "ABC234" })));
  rooms = (await (await lobby.fetch(new Request("https://lobby/list"))).json()).rooms;
  assert.deepEqual(rooms.map((r) => r.code), ["DEF567"]);
  assert.equal((await lobby.fetch(new Request("https://lobby/nope"))).status, 404);
});

test("lobby list prunes stale entries", async () => {
  const state = fakeState();
  const lobby = new Lobby(state);
  const old = roomSummary("OLD234", publicRoom(), Date.now() - LOBBY_STALE_MS - 10);
  const fresh = roomSummary("NEW234", publicRoom(), Date.now());
  await lobby.fetch(new Request("https://lobby/upsert", post(old)));
  await lobby.fetch(new Request("https://lobby/upsert", post(fresh)));
  const rooms = (await (await lobby.fetch(new Request("https://lobby/list"))).json()).rooms;
  assert.deepEqual(rooms.map((r) => r.code), ["NEW234"]);
  assert.equal(state.data.has("room:OLD234"), false);
});
