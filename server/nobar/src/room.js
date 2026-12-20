import { reduce, newRoom } from "./reducer.js";
import { roomSummary, sameSummary, LOBBY_REFRESH_MS } from "./lobby.js";

const IDLE_MS = 30 * 60 * 1000;

export class Room {
  constructor(state, env) {
    this.state = state;
    this.env = env;
    this.room = null;
    this.code = null;
    this.publicFlag = false;
    this.readyDone = false;
    this.lobby = null;
    this.lobbyAt = 0;
  }

  // Rebuild members from socket attachments after hibernation. Chat, last state and host
  // flags live in memory only; chat is never written to storage.
  load() {
    if (this.room) return this.room;
    const r = newRoom();
    for (const ws of this.state.getWebSockets()) {
      const a = ws.deserializeAttachment();
      if (a && !a.pending) r.members.push(a); // sockets that never said hello are not members
    }
    r.members.sort((a, b) => a.joinedAt - b.joinedAt);
    r.hostId = this.hostId ?? r.members[0]?.id ?? null;
    if (r.members.length) r.public = this.publicFlag;
    return (this.room = r);
  }

  /** Loads the room code and public flag once, also after the object is re-created on a different host. */
  async ready() {
    if (this.readyDone) return;
    this.code = this.code ?? (await this.state.storage.get("code")) ?? null;
    this.publicFlag = !!(await this.state.storage.get("public"));
    this.readyDone = true;
  }

  async fetch(req) {
    const url = new URL(req.url);
    if (url.pathname === "/create") {
      await this.ready();
      const code = url.searchParams.get("code");
      if (code) {
        this.code = code;
        await this.state.storage.put("code", code);
      }
      await this.state.storage.put("created", true);
      await this.state.storage.setAlarm(Date.now() + IDLE_MS);
      return new Response("ok");
    }
    if (req.headers.get("Upgrade") !== "websocket") return new Response("expected websocket", { status: 426 });
    if (!(await this.state.storage.get("created"))) return new Response("notfound", { status: 404 });
    await this.ready();
    if (!this.code) this.code = url.pathname.split("/").pop() || null;
    await this.state.storage.deleteAlarm();
    const [client, server] = Object.values(new WebSocketPair());
    const conn = crypto.randomUUID();
    this.state.acceptWebSocket(server, [conn]);
    server.serializeAttachment({ conn, pending: true });
    return new Response(null, { status: 101, webSocket: client });
  }

  find(conn) { return this.state.getWebSockets(conn)[0]; }

  async apply(ev) {
    await this.ready();
    const now = Date.now();
    const res = reduce(this.load(), ev, now);
    this.room = res.room;
    this.hostId = res.room.hostId;
    for (const o of res.out) {
      if (o.close) { try { this.find(o.close)?.close(1000, "replaced"); } catch {} continue; }
      const text = JSON.stringify(o.msg);
      const targets = o.to === "all" || o.to === "others"
        ? this.room.members.map((m) => m.conn).filter((c) => o.to === "all" || c !== ev.conn)
        : [o.to];
      for (const c of targets) try { this.find(c)?.send(text); } catch {}
    }
    const pub = !!res.room.public && !res.empty;
    if (pub !== this.publicFlag) {
      this.publicFlag = pub;
      if (pub) await this.state.storage.put("public", true);
      else await this.state.storage.delete("public");
    }
    await this.syncLobby(now, !!res.empty);
    return res;
  }

  /** Mirrors the public room into the Lobby listing; only when the summary changed or a refresh is due. */
  async syncLobby(now, empty) {
    if (!this.env?.LOBBY || !this.code) return;
    const next = empty ? null : roomSummary(this.code, this.room, now);
    const changed = next === null ? this.lobby !== null : !sameSummary(this.lobby, next);
    if (!changed && (next === null || now - this.lobbyAt < LOBBY_REFRESH_MS)) return;
    this.lobby = next;
    this.lobbyAt = now;
    try {
      const stub = this.env.LOBBY.get(this.env.LOBBY.idFromName("lobby"));
      if (next) await stub.fetch("https://lobby/upsert", { method: "POST", body: JSON.stringify(next) });
      else await stub.fetch("https://lobby/remove", { method: "POST", body: JSON.stringify({ code: this.code }) });
    } catch {}
  }

  async webSocketMessage(ws, data) {
    const conn = ws.deserializeAttachment()?.conn;
    if (typeof data !== "string") return ws.send('{"t":"error","code":"bad"}');
    const res = await this.apply({ type: "message", conn, raw: data });
    const me = res.room.members.find((m) => m.conn === conn);
    if (res.joined && me) ws.serializeAttachment(me);
    if (res.out.some((o) => o.to === conn && o.msg?.code === "full")) ws.close(1000, "full");
  }

  async webSocketClose(ws) {
    const conn = ws.deserializeAttachment()?.conn;
    const res = await this.apply({ type: "leave", conn });
    if (res.empty || !this.state.getWebSockets().some((w) => w !== ws)) {
      await this.state.storage.setAlarm(Date.now() + IDLE_MS);
    }
  }

  webSocketError(ws) { return this.webSocketClose(ws); }

  async alarm() {
    if (this.state.getWebSockets().length === 0) {
      await this.ready();
      await this.syncLobby(Date.now(), true);
      this.room = null;
      this.lobby = null;
      this.publicFlag = false;
      await this.state.storage.deleteAll();
    }
  }
}
