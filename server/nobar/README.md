# FuwaStream watch-party room server

Cloudflare Worker + one Durable Object per room. Zero runtime dependencies.

## Deploy

1. `cd server/nobar`
2. `npx wrangler login`
3. `npx wrangler deploy` (prints `https://fuwastream-nobar.<account>.workers.dev`)
4. Add to the app's `sources.json`:

```json
"nb": { "enabled": true, "baseUrl": "https://<worker-host>" }
```

The migration uses `new_sqlite_classes`, which also works on the Workers Free plan.

## API

- `POST /room` returns `{"code":"ABC234"}`.
- `GET /room/:code` with `Upgrade: websocket` joins the room (404 if it was never created or has expired).
- `GET /rooms` returns `{"rooms":[{code,host,members,anime,episode,title,at}]}`: every room the host opened as public.
- Frames are JSON text; see `src/reducer.js` for the full protocol. Rooms hold up to 10 members.
  The server also sends `{"t":"control","everyone":bool}` to all members when the host toggles it,
  and `{"t":"public","on":bool}` when the host opens or hides the room in the public list. The creator
  may send `"public": true` in its `hello` frame to open the room as public from the start.
- Public rooms are mirrored into a `Lobby` Durable Object (`LOBBY` binding): a summary is
  refreshed at most once a minute, and removed when the room goes private or empties.

## Limits (free tier)

Workers Free: 100k requests/day. Durable Objects Free: 100k requests/day, 13k GB-s/day, 5 GB SQLite storage.
Incoming WebSocket messages are billed 20:1 as requests. Hibernation means idle rooms cost no duration.
Check Cloudflare's current pricing page; limits change.

## Privacy

Chat is never written to storage. The last 50 messages live in memory only (for late joiners)
and are lost when the room empties or the object is evicted. Storage holds only a "room exists" flag,
deleted 30 minutes after the room becomes empty (or was created and never joined).

## Tests

`npm test` (plain `node --test`, no wrangler needed).
