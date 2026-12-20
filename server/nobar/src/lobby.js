// Public-room directory: one summary per public room, kept in the Lobby Durable Object.
// The pure helpers (roomSummary, sameSummary, liveRooms) are shared with Room and unit-tested.

const ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
const CODE_RE = new RegExp(`^[${ALPHABET}]{6}$`);

/** An entry not refreshed for this long is dropped: the room DO may have died without telling us. */
export const LOBBY_STALE_MS = 2 * 60 * 60 * 1000;

/** How long a room may stay silent before refreshing its entry, so the list keeps moving to the top. */
export const LOBBY_REFRESH_MS = 60 * 1000;

/**
 * What the public list shows for [room], or null when it is private or nobody is in it.
 * [code] is the room code, [now] the server time used to stamp the entry.
 */
export function roomSummary(code, room, now) {
  if (!room || !room.public || !room.members.length) return null;
  const host = room.members.find((m) => m.id === room.hostId);
  const st = room.lastState;
  return {
    code,
    host: host ? host.name : "",
    members: room.members.length,
    anime: st?.anime ?? null,
    episode: st?.ep ?? null,
    title: st?.title ?? null,
    at: now,
  };
}

/** True when both entries describe the same room state (the refresh time `at` is ignored). */
export function sameSummary(a, b) {
  if (!a || !b) return false;
  return a.code === b.code && a.host === b.host && a.members === b.members &&
    a.anime === b.anime && a.episode === b.episode && a.title === b.title;
}

/** Entries that are still fresh enough to show. */
export function liveRooms(rooms, now) {
  return (rooms ?? []).filter((r) => r && typeof r.code === "string" && now - (r.at ?? 0) < LOBBY_STALE_MS);
}

/** One Durable Object ("lobby") holding the summaries of every public room. */
export class Lobby {
  constructor(state) {
    this.state = state;
  }

  async fetch(req) {
    const { pathname } = new URL(req.url);
    if (pathname === "/upsert" && req.method === "POST") {
      const s = await req.json().catch(() => null);
      if (!s || typeof s.code !== "string" || !CODE_RE.test(s.code)) return new Response("bad", { status: 400 });
      await this.state.storage.put(`room:${s.code}`, s);
      return Response.json({ ok: true });
    }
    if (pathname === "/remove" && req.method === "POST") {
      const b = await req.json().catch(() => null);
      if (b && typeof b.code === "string" && CODE_RE.test(b.code)) await this.state.storage.delete(`room:${b.code}`);
      return Response.json({ ok: true });
    }
    if (pathname === "/list" && req.method === "GET") {
      const now = Date.now();
      const stored = await this.state.storage.list({ prefix: "room:" });
      const fresh = liveRooms([...stored.values()], now);
      const live = new Set(fresh.map((r) => `room:${r.code}`));
      for (const key of stored.keys()) if (!live.has(key)) await this.state.storage.delete(key);
      fresh.sort((a, b) => (b.at ?? 0) - (a.at ?? 0));
      return Response.json({ rooms: fresh });
    }
    return new Response("not found", { status: 404 });
  }
}
