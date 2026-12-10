import { reduce, newRoom } from "./reducer.js";

const IDLE_MS = 30 * 60 * 1000;

export class Room {
  constructor(state) {
    this.state = state;
    this.room = null;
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
    return (this.room = r);
  }

  async fetch(req) {
    const url = new URL(req.url);
    if (url.pathname === "/create") {
      await this.state.storage.put("created", true);
      await this.state.storage.setAlarm(Date.now() + IDLE_MS);
      return new Response("ok");
    }
    if (req.headers.get("Upgrade") !== "websocket") return new Response("expected websocket", { status: 426 });
    if (!(await this.state.storage.get("created"))) return new Response("notfound", { status: 404 });
    await this.state.storage.deleteAlarm();
    const [client, server] = Object.values(new WebSocketPair());
    const conn = crypto.randomUUID();
    this.state.acceptWebSocket(server, [conn]);
    server.serializeAttachment({ conn, pending: true });
    return new Response(null, { status: 101, webSocket: client });
  }

  find(conn) { return this.state.getWebSockets(conn)[0]; }

  apply(ev) {
    const res = reduce(this.load(), ev, Date.now());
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
    return res;
  }

  webSocketMessage(ws, data) {
    const conn = ws.deserializeAttachment()?.conn;
    if (typeof data !== "string") return ws.send('{"t":"error","code":"bad"}');
    const res = this.apply({ type: "message", conn, raw: data });
    const me = res.room.members.find((m) => m.conn === conn);
    if (res.joined && me) ws.serializeAttachment(me);
    if (res.out.some((o) => o.to === conn && o.msg?.code === "full")) ws.close(1000, "full");
  }

  async webSocketClose(ws) {
    const conn = ws.deserializeAttachment()?.conn;
    const res = this.apply({ type: "leave", conn });
    if (res.empty || !this.state.getWebSockets().some((w) => w !== ws)) {
      await this.state.storage.setAlarm(Date.now() + IDLE_MS);
    }
  }

  webSocketError(ws) { return this.webSocketClose(ws); }

  async alarm() {
    if (this.state.getWebSockets().length === 0) {
      this.room = null;
      await this.state.storage.deleteAll();
    }
  }
}
