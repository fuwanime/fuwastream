# Custom Caddy image: official Caddy + caddy-ratelimit plugin (per-IP rate limiting).
# Built by docker compose; see docker-compose.yml service "caddy".
FROM caddy:2.11.9-builder AS builder

RUN xcaddy build v2.11.9 \
    --with github.com/mholt/caddy-ratelimit@v0.1.0

FROM caddy:2-alpine

COPY --from=builder /usr/bin/caddy /usr/bin/caddy
