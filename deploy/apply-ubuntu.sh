#!/usr/bin/env bash
set -euo pipefail
umask 022
release_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
if [ "$(id -u)" != 0 ]; then
    printf 'Run this script with sudo.\n' >&2
    exit 1
fi
case "$release_dir" in
    /opt/water-demo/releases/*) ;;
    *) printf 'Release must be inside /opt/water-demo/releases/.\n' >&2; exit 1 ;;
esac
test -s "$release_dir/dist/index.html"
command -v caddy >/dev/null
export DEBIAN_FRONTEND=noninteractive
apt-get update
apt-get install -y postgresql-16 postgresql-16-postgis-3 postgresql-16-postgis-3-scripts
systemctl enable --now postgresql
cluster_dir=/etc/postgresql/16/main
install -d -m 755 "$cluster_dir/conf.d"
printf "listen_addresses = 'localhost'\npassword_encryption = 'scram-sha-256'\ntimezone = 'Asia/Shanghai'\n" > "$cluster_dir/conf.d/water-demo.conf"
systemctl restart postgresql@16-main
db_psql() { runuser -u postgres -- psql -X -v ON_ERROR_STOP=1 -d water_demo "$@"; }
role_exists="$(runuser -u postgres -- psql -X -d postgres -Atc "SELECT count(*) FROM pg_roles WHERE rolname='water_owner'")"
if [ "$role_exists" = 0 ]; then
    runuser -u postgres -- psql -X -v ON_ERROR_STOP=1 -d postgres -c 'CREATE ROLE water_owner NOLOGIN'
fi
database_exists="$(runuser -u postgres -- psql -X -d postgres -Atc "SELECT count(*) FROM pg_database WHERE datname='water_demo'")"
install -d -m 700 /var/backups/water-demo /etc/water-demo
if [ "$database_exists" = 0 ]; then
    runuser -u postgres -- createdb -O water_owner water_demo
else
    runuser -u postgres -- pg_dump -Fc water_demo > "/var/backups/water-demo/water_demo_$(date -u +%Y%m%dT%H%M%SZ).dump"
fi
db_psql -c 'CREATE EXTENSION IF NOT EXISTS postgis'
db_psql --single-transaction -c 'SET ROLE water_owner' -f "$release_dir/database/01_schema.sql"
db_psql --single-transaction -c 'SET ROLE water_owner' -f "$release_dir/database/02_seed_demo.sql"
db_psql --single-transaction -c 'SET ROLE water_owner' --set=as_of=2026-12-01T02:42:00Z -f "$release_dir/database/03_refresh.sql"
db_psql -f "$release_dir/database/04_demo_local_crs.sql"
reader_exists="$(db_psql -Atc "SELECT count(*) FROM pg_roles WHERE rolname='water_reader'")"
if [ "$reader_exists" = 0 ]; then
    reader_password="$(openssl rand -hex 32)"
    printf "CREATE ROLE water_reader LOGIN PASSWORD '%s';\n" "$reader_password" | db_psql
    (umask 077; printf 'PGHOST=127.0.0.1\nPGPORT=5432\nPGDATABASE=water_demo\nPGUSER=water_reader\nPGPASSWORD=%s\n' "$reader_password" > /etc/water-demo/database.env)
    unset reader_password
fi
db_psql <<'SQL'
REVOKE ALL ON DATABASE water_demo FROM PUBLIC;
GRANT CONNECT ON DATABASE water_demo TO water_reader;
GRANT USAGE ON SCHEMA public,water_ref,water_ods,water_dwd,water_dws,water_ads,water_ops TO water_reader;
GRANT SELECT ON ALL TABLES IN SCHEMA water_ref,water_ods,water_dwd,water_dws,water_ads,water_ops TO water_reader;
ALTER DEFAULT PRIVILEGES FOR ROLE water_owner IN SCHEMA water_ref,water_ods,water_dwd,water_dws,water_ads,water_ops GRANT SELECT ON TABLES TO water_reader;
REVOKE EXECUTE ON FUNCTION water_ops.refresh_warehouse(timestamptz) FROM PUBLIC;
ALTER ROLE water_reader SET default_transaction_read_only=on;
SQL
db_psql -f "$release_dir/deploy/verify.sql"
set -a
source /etc/water-demo/database.env
set +a
psql -X -v ON_ERROR_STOP=1 -Atc "SELECT count(*) FROM water_ads.point_status('2026-12-01T02:42:00Z')"
unset PGPASSWORD PGHOST PGPORT PGDATABASE PGUSER
caddy validate --config "$release_dir/deploy/Caddyfile" --adapter caddyfile
backup_suffix="$(date -u +%Y%m%dT%H%M%SZ)"
cp -a /etc/caddy/Caddyfile "/var/backups/water-demo/Caddyfile.$backup_suffix"
previous_release="$(readlink -f /opt/water-demo/current 2>/dev/null || true)"
ln -s "$release_dir" /opt/water-demo/current.next
mv -Tf /opt/water-demo/current.next /opt/water-demo/current
install -m 644 "$release_dir/deploy/Caddyfile" /etc/caddy/Caddyfile
if ! systemctl reload caddy; then
    cp -a "/var/backups/water-demo/Caddyfile.$backup_suffix" /etc/caddy/Caddyfile
    if [ -n "$previous_release" ]; then
        ln -s "$previous_release" /opt/water-demo/rollback.next
        mv -Tf /opt/water-demo/rollback.next /opt/water-demo/current
    fi
    systemctl reload caddy
    exit 1
fi
systemctl enable caddy
curl --fail --silent --show-error http://127.0.0.1:8080/healthz
curl --fail --silent --show-error --output /dev/null http://127.0.0.1:8080/
printf '\nApplication and initialized database verified. Release: %s\n' "$release_dir"
