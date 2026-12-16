# FuwaStream VPS Monitoring (Grafana Alloy -> Grafana Cloud)

Egress-only monitoring for the FuwaStream account VPS (no new inbound firewall ports).

## Setup on VPS
```bash
sudo GRAFANA_CLOUD_RW_URL="https://prometheus-....grafana.net/api/prom/push" \
     GRAFANA_CLOUD_RW_USERNAME="123456" \
     GRAFANA_CLOUD_API_KEY="glc_..." \
     bash /srv/fuwastream/server/monitoring/install.sh
```

Credentials are stored in `/etc/default/alloy` (`chmod 600`) and never committed to git.
Recommended Grafana Cloud dashboards:
- Host: Node Exporter Full (ID `1860`, job `integrations/node_exporter`)
- Docker: cAdvisor (ID `14282`, job `fuwastream-docker`, filter `fuwa-.*`)
- Alert rules: see `alerts.yaml`
