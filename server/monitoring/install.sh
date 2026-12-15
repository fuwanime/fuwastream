#!/usr/bin/env bash
# FuwaStream VPS — Install Grafana Alloy (Debian/Ubuntu, systemd)
# Egress HTTPS only -> Grafana Cloud Prometheus remote_write.
set -euo pipefail

if [[ $EUID -ne 0 ]]; then
  echo "Run as root/sudo." >&2
  exit 1
fi

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ENV_FILE=/etc/default/alloy

if ! command -v alloy >/dev/null 2>&1; then
  apt-get update
  apt-get install -y gpg wget curl
  mkdir -p /etc/apt/keyrings
  wget -q -O - https://apt.grafana.com/gpg.key | gpg --dearmor | tee /etc/apt/keyrings/grafana.gpg >/dev/null
  echo "deb [signed-by=/etc/apt/keyrings/grafana.gpg] https://apt.grafana.com stable main" > /etc/apt/sources.list.d/grafana.list
  apt-get update
  apt-get install -y alloy
fi

EXISTING_URL=$(grep "^GRAFANA_CLOUD_RW_URL=" "$ENV_FILE" 2>/dev/null | cut -d= -f2- || true)
EXISTING_USER=$(grep "^GRAFANA_CLOUD_RW_USERNAME=" "$ENV_FILE" 2>/dev/null | cut -d= -f2- || true)
EXISTING_KEY=$(grep "^GRAFANA_CLOUD_API_KEY=" "$ENV_FILE" 2>/dev/null | cut -d= -f2- || true)

GRAFANA_CLOUD_RW_URL="${GRAFANA_CLOUD_RW_URL:-${GCLOUD_HOSTED_METRICS_URL:-${EXISTING_URL}}}"
GRAFANA_CLOUD_RW_USERNAME="${GRAFANA_CLOUD_RW_USERNAME:-${GCLOUD_HOSTED_METRICS_ID:-${EXISTING_USER}}}"
GRAFANA_CLOUD_API_KEY="${GRAFANA_CLOUD_API_KEY:-${GCLOUD_RW_API_KEY:-${EXISTING_KEY}}}"

if [[ -z "$GRAFANA_CLOUD_RW_URL" || -z "$GRAFANA_CLOUD_RW_USERNAME" || -z "$GRAFANA_CLOUD_API_KEY" ]]; then
  echo "ERROR: Set GRAFANA_CLOUD_RW_URL, GRAFANA_CLOUD_RW_USERNAME, and GRAFANA_CLOUD_API_KEY (or GCLOUD_* equivalents)." >&2
  exit 1
fi

touch "$ENV_FILE"
for kv in \
  "GRAFANA_CLOUD_RW_URL=$GRAFANA_CLOUD_RW_URL" \
  "GRAFANA_CLOUD_RW_USERNAME=$GRAFANA_CLOUD_RW_USERNAME" \
  "GRAFANA_CLOUD_API_KEY=$GRAFANA_CLOUD_API_KEY"; do
  key="${kv%%=*}"
  sed -i "/^${key}=/d" "$ENV_FILE"
  echo "$kv" >> "$ENV_FILE"
done
chmod 600 "$ENV_FILE"

mkdir -p /etc/alloy
install -m 644 "$SCRIPT_DIR/config.alloy" /etc/alloy/config.alloy
alloy fmt /etc/alloy/config.alloy >/dev/null

mkdir -p /etc/systemd/system/alloy.service.d
cat > /etc/systemd/system/alloy.service.d/override.conf <<'EOF'
[Service]
User=root
Group=root
EOF

systemctl daemon-reload
systemctl enable --now alloy
systemctl restart alloy
systemctl --no-pager --lines=5 status alloy || true
