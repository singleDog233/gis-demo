#!/usr/bin/env bash
set -euo pipefail
release=/opt/water-demo/releases/20261202-api-01
previous=$(readlink -f /opt/water-demo/current)
backup=/var/backups/water-demo/Caddyfile.20261202-api-01
test "$previous" = /opt/water-demo/releases/20261202-offline-01
test ! -e "$release"
test ! -e "$backup"
test ! -e /etc/water-demo/api.env
test ! -e /opt/water-demo/api-current
install -d -m 755 "$release"
python3 -m zipfile -e /tmp/water-demo-20261202-api-01.zip "$release"
test -s "$release/backend/water-api.jar"
caddy validate --config "$release/deploy/Caddyfile" --adapter caddyfile
install -d -m 700 /var/backups/water-demo
sudo -u postgres pg_dump -Fc water_demo > /var/backups/water-demo/water_demo_before_20261202-api-01.dump
chmod 600 /var/backups/water-demo/water_demo_before_20261202-api-01.dump
sudo -u postgres psql -v ON_ERROR_STOP=1 -d water_demo < "$release/database/05_api.sql"
id water-api >/dev/null 2>&1 || useradd --system --home /opt/water-demo --shell /usr/sbin/nologin water-api
python3 "$release/deploy/configure-api.py"
ln -s "$release/backend" /opt/water-demo/api-current
install -m 644 "$release/deploy/water-api.service" /etc/systemd/system/water-api.service
systemctl daemon-reload
systemctl enable --now water-api
healthy=false
for attempt in $(seq 1 30); do
 if curl --fail --silent http://127.0.0.1:8081/api/health >/dev/null; then healthy=true; break; fi
 sleep 1
done
if [ "$healthy" != true ]; then
 systemctl stop water-api
 echo 'API startup failed; frontend remains on previous release.' >&2
 exit 1
fi
python3 "$release/scripts/check-api.py" --base http://127.0.0.1:8081
cp -p /etc/caddy/Caddyfile "$backup"
rollback() {
 trap - ERR
 cp -p "$backup" /etc/caddy/Caddyfile
 ln -s "$previous" /opt/water-demo/current-api-rollback
 mv -Tf /opt/water-demo/current-api-rollback /opt/water-demo/current
 systemctl reload caddy
}
trap rollback ERR
install -m 644 "$release/deploy/Caddyfile" /etc/caddy/Caddyfile
systemctl reload caddy
ln -s "$release" /opt/water-demo/current-api-next
mv -Tf /opt/water-demo/current-api-next /opt/water-demo/current
curl --fail --silent --show-error http://127.0.0.1:8080/api/health
python3 "$release/scripts/check-api.py" --base http://127.0.0.1:8080
cp "$release/docs/server-deployment.md" /opt/water-demo/DEPLOYMENT.md
trap - ERR
printf '\nPublished API release: %s\nPrevious: %s\n' "$release" "$previous"
