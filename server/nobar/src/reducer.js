// Pure room logic. reduce(room, event, now) -> { room, out }.
// out items: { to: connId | "all", msg } or { close: connId }.
export const MAX_MEMBERS = 10;
export const CHAT_KEEP = 50;
export const CHAT_MAX = 150;
export const RATE_MAX = 5;
export const RATE_WINDOW = 10_000;
export const STATE_GAP = 300;

export const newRoom = () => ({ hostId: null, everyone: false, public: false, members: [], chat: [], lastState: null, chatTimes: {}, stateAt: {} });

const err = (conn, code) => ({ to: conn, msg: { t: "error", code } });
const pub = (m) => ({ id: m.id, name: m.name, border: m.border, host: false });
const membersMsg = (r) => ({ t: "members", members: r.members.map((m) => ({ ...pub(m), host: m.id === r.hostId })) });
const str = (v, n) => (typeof v === "string" ? v.slice(0, n) : "");
const clean = (s) => str(s, 10_000).replace(/[\u0000-\u001f\u007f-\u009f]/g, "").trim().slice(0, CHAT_MAX);
const cleanTitle = (s) => str(s, 500).replace(/[\u0000-\u001f\u007f-\u009f]/g, "").trim().slice(0, 120);

export function reduce(room, ev, now) {
  const r = { ...room, members: [...room.members], chat: [...room.chat], chatTimes: { ...room.chatTimes }, stateAt: { ...room.stateAt } };
  const out = [];
  const me = r.members.find((m) => m.conn === ev.conn);

  if (ev.type === "leave") {
    if (!me) return { room: r, out };
    r.members = r.members.filter((m) => m !== me);
    delete r.chatTimes[me.conn];
    delete r.stateAt[me.conn];
    if (!r.members.length) return { room: { ...newRoom(), members: [] }, out, empty: true };
    if (r.hostId === me.id) r.hostId = [...r.members].sort((a, b) => a.joinedAt - b.joinedAt)[0].id;
    out.push({ to: "all", msg: membersMsg(r) });
    return { room: r, out };
  }

  let msg;
  try { msg = JSON.parse(ev.raw); } catch { msg = null; }
  if (!msg || typeof msg !== "object" || typeof msg.t !== "string") return { room: r, out: [err(ev.conn, "bad")] };

  if (msg.t === "hello") {
    if (me || typeof msg.id !== "string" || !msg.id || msg.id.length > 64) return { room: r, out: [err(ev.conn, "bad")] };
    const dup = r.members.find((m) => m.id === msg.id);
    if (dup) { // reconnect: replace the stale connection
      r.members = r.members.filter((m) => m !== dup);
      out.push({ close: dup.conn });
    } else if (r.members.length >= MAX_MEMBERS) {
      return { room: r, out: [err(ev.conn, "full"), { close: ev.conn }] };
    }
    const m = { conn: ev.conn, id: msg.id, name: str(msg.name, 16), border: str(msg.border, 32), joinedAt: now };
    r.members.push(m);
    if (!r.members.some((x) => x.id === r.hostId)) r.hostId = null;
    if (r.hostId === null && msg.host === true) r.hostId = m.id;
    // The creator may open the room as public from the first frame (no second round-trip needed).
    if (r.hostId === m.id && msg.host === true && msg.public === true) r.public = true;
    out.push({ to: ev.conn, msg: { t: "welcome", you: m.id, host: r.hostId, everyone: r.everyone, public: !!r.public, members: membersMsg(r).members, chat: r.chat, state: r.lastState, now } });
    out.push({ to: "all", msg: membersMsg(r) });
    return { room: r, out, joined: true };
  }

  if (!me) return { room: r, out: [err(ev.conn, "bad")] };
  const isHost = me.id === r.hostId;

  switch (msg.t) {
    case "state": {
      if (!isHost && !r.everyone) return { room: r, out }; // silently ignored
      if (typeof msg.playing !== "boolean" || !Number.isFinite(msg.pos)) return { room: r, out: [err(ev.conn, "bad")] };
      if (now - (r.stateAt[me.conn] ?? -Infinity) < STATE_GAP) return { room: r, out };
      r.stateAt[me.conn] = now;
      const title = typeof msg.title === "string" && msg.title.trim() ? cleanTitle(msg.title) : (r.lastState?.title ?? null);
      r.lastState = { t: "state", playing: msg.playing, pos: msg.pos, ep: msg.ep ?? null, anime: msg.anime ?? null, title, seq: Number.isFinite(msg.seq) ? msg.seq : 0, by: me.id, at: now };
      out.push({ to: "others", msg: r.lastState });
      break;
    }
    case "chat": {
      const text = clean(msg.text);
      if (!text) break;
      const recent = (r.chatTimes[me.conn] ?? []).filter((t) => now - t < RATE_WINDOW);
      if (recent.length >= RATE_MAX) { r.chatTimes[me.conn] = recent; return { room: r, out: [err(ev.conn, "rate")] }; }
      r.chatTimes[me.conn] = [...recent, now];
      const m = { t: "chat", from: me.id, name: me.name, text, at: now };
      r.chat = [...r.chat, m].slice(-CHAT_KEEP);
      out.push({ to: "all", msg: m });
      break;
    }
    case "react":
      if (!Number.isInteger(msg.e) || msg.e < 0 || msg.e > 5) return { room: r, out: [err(ev.conn, "bad")] };
      out.push({ to: "all", msg: { t: "react", from: me.id, e: msg.e } });
      break;
    case "control":
      if (!isHost || typeof msg.everyone !== "boolean") break;
      r.everyone = msg.everyone;
      // extra frame (not in the base protocol) so clients learn the flag after welcome
      out.push({ to: "all", msg: { t: "control", everyone: r.everyone } });
      break;
    case "public":
      if (!isHost || typeof msg.on !== "boolean") break;
      r.public = msg.on;
      // host-only: opens the room to the public list (true) or hides it again (false)
      out.push({ to: "all", msg: { t: "public", on: r.public } });
      break;
    case "ping":
      out.push({ to: ev.conn, msg: { t: "pong", c: msg.c, s: now } });
      break;
    default:
      return { room: r, out: [err(ev.conn, "bad")] };
  }
  return { room: r, out };
}
