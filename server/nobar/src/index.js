import { Room } from "./room.js";
import { Lobby } from "./lobby.js";
export { Room, Lobby };

const ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
const CODE_RE = new RegExp(`^[${ALPHABET}]{6}$`);

function newCode() {
  const b = crypto.getRandomValues(new Uint8Array(6));
  return Array.from(b, (x) => ALPHABET[x % ALPHABET.length]).join(""); // tiny modulo bias is fine for room codes
}

const json = (o, status = 200) => new Response(JSON.stringify(o), { status, headers: { "content-type": "application/json" } });

export default {
  async fetch(req, env) {
    const { pathname } = new URL(req.url);
    if (pathname === "/room" && req.method === "POST") {
      const code = newCode();
      await env.ROOM.get(env.ROOM.idFromName(code)).fetch(`https://do/create?code=${code}`);
      return json({ code });
    }
    if (pathname === "/rooms" && req.method === "GET") {
      return env.LOBBY.get(env.LOBBY.idFromName("lobby")).fetch("https://lobby/list");
    }
    const m = pathname.match(/^\/room\/([^/]+)$/);
    if (m && req.method === "GET" && req.headers.get("Upgrade") === "websocket") {
      const code = m[1].toUpperCase();
      if (!CODE_RE.test(code)) return json({ error: "notfound" }, 404);
      return env.ROOM.get(env.ROOM.idFromName(code)).fetch(req);
    }
    return new Response("not found", { status: 404 });
  },
};
