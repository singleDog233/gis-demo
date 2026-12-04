#!/usr/bin/env bash
# 以 root 运行：增量迁移及发布工作台，不重播种子，不修改现有端口或凭证。
set -euo pipefail
release_id="${1:?usage: upgrade-modules.sh release-id archive.zip}"
archive="${2:?archive.zip is required}"
[[ "$release_id" =~ ^[0-9]{8}-modules-[0-9]{2}$ ]]
release="/opt/water-demo/releases/$release_id"
previous=$(readlink -f /opt/water-demo/current)
previous_api=$(readlink -f /opt/water-demo/api-current)
[[ "$previous" == /opt/water-demo/releases/* && "$previous_api" == /opt/water-demo/releases/*/backend ]]
test ! -e "$release"
test -f "$archive"
test -f /etc/water-demo/api.env
install -d -m 755 "$release"
python3 -m zipfile -e "$archive" "$release"
test -s "$release/backend/water-api.jar"
test -s "$release/dist/index.html"
test -s "$release/database/06_modules.sql"
backup="/var/backups/water-demo/water_demo_before_$release_id.dump"
install -d -m 700 /var/backups/water-demo
test ! -e "$backup"
sudo -u postgres pg_dump -Fc water_demo > "$backup"
chmod 600 "$backup"
test -s "$backup"
# 06 自带事务，保留原有资产、样本与告警处置，新增表可供旧版本忽略。
sudo -u postgres psql -v ON_ERROR_STOP=1 -d water_demo < "$release/database/06_modules.sql"
rollback() {
  trap - ERR
  ln -s "$previous_api" /opt/water-demo/api-modules-rollback
  mv -Tf /opt/water-demo/api-modules-rollback /opt/water-demo/api-current
  ln -s "$previous" /opt/water-demo/frontend-modules-rollback
  mv -Tf /opt/water-demo/frontend-modules-rollback /opt/water-demo/current
  systemctl restart water-api
  echo "Publication failed; previous release restored. Additive schema and backup retained: $backup" >&2
}
trap rollback ERR
ln -s "$release/backend" /opt/water-demo/api-modules-next
mv -Tf /opt/water-demo/api-modules-next /opt/water-demo/api-current
systemctl restart water-api
healthy=false
for attempt in $(seq 1 40); do
  if curl --fail --silent http://127.0.0.1:8081/api/health >/dev/null; then healthy=true; break; fi
  sleep 1
done
test "$healthy" = true
# 只读检查；写链路已在隔离库验证，线上不插入测试账号或测试告警。
python3 "$release/scripts/check-api.py" --base http://127.0.0.1:8081
python3 "$release/deploy/check-workspace.py"
ln -s "$release" /opt/water-demo/frontend-modules-next
mv -Tf /opt/water-demo/frontend-modules-next /opt/water-demo/current
curl --fail --silent --show-error http://127.0.0.1:8080/api/health
curl --fail --silent http://127.0.0.1:8080/ >/dev/null
trap - ERR
printf '\nPublished: %s\nPrevious frontend: %s\nPrevious API: %s\nBackup: %s\n' "$release" "$previous" "$previous_api" "$backup"
