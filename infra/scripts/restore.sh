#!/usr/bin/env bash
# Restores a backup made by backup.sh.
#
#   restore.sh FILE           Trial: loads FILE into a throwaway PostgreSQL with no network and
#                             reports tables, rows and schema version of every database. Changes
#                             nothing; run it to know a backup is usable.
#   restore.sh --apply FILE   Runs the trial, saves the current data, stops the services, replaces
#                             every database with FILE, starts the services and runs the smoke test.
#
# Runs on the server from ~/cinema (or CINEMA_HOME). The trial also runs on a developer machine.
set -euo pipefail
# Stops Git Bash on Windows from rewriting the paths inside the container.
export MSYS_NO_PATHCONV=1
apply=false
if [[ "${1:-}" == "--apply" ]]; then
  apply=true
  shift
fi
file="$(realpath "${1:?usage: restore.sh [--apply] BACKUP.sql.gz}")"
[[ -s "$file" ]] || { echo "No such backup: $file"; exit 1; }
cd "${CINEMA_HOME:-$HOME/cinema}" 2>/dev/null || cd "$(dirname "$0")/../.."

image="$(grep -m1 -oE 'image: postgres:[^ ]+' infra/compose/compose.yaml | cut -d' ' -f2)"
databases=(identity movie cinema schedule booking payment notification)

# ---- trial
trial="cinema-restore-trial-$$"
trap 'docker rm -f "$trial" >/dev/null 2>&1 || true' EXIT
echo "== Trial: loading $(basename "$file") into a throwaway $image"
docker run -d --name "$trial" --network none -e POSTGRES_PASSWORD=trial \
  --tmpfs /var/lib/postgresql/data "$image" >/dev/null
for _ in $(seq 1 60); do
  docker exec "$trial" pg_isready -U postgres -q 2>/dev/null && break
  sleep 1
done
# Prints the errors of loading a dump. The dump recreates the role it is loaded as; those two
# errors are expected and harmless.
load_errors() {
  grep ERROR | grep -v 'current user cannot be dropped\|role "postgres" already exists' || true
}
errors="$(gzip -dc "$file" | docker exec -i "$trial" psql -U postgres -d postgres -q -X 2>&1 >/dev/null | load_errors)"
if [[ -n "$errors" ]]; then
  echo "$errors" | head -5
  echo "== Trial failed: the backup does not load cleanly"
  exit 1
fi

query() { docker exec "$trial" psql -U postgres -d "$1" -tAX -c "$2"; }
failed=0
printf '%-14s %8s %10s %8s\n' database tables rows schema
for db in "${databases[@]}"; do
  if [[ "$(query postgres "SELECT count(*) FROM pg_database WHERE datname = '$db'")" != 1 ]]; then
    printf '%-14s missing\n' "$db"
    failed=1
    continue
  fi
  tables="$(query "$db" "SELECT count(*) FROM pg_tables WHERE schemaname = 'public'")"
  rows="$(query "$db" "SELECT coalesce(sum((xpath('/row/c/text()', query_to_xml(format('SELECT count(*) AS c FROM %I.%I', schemaname, tablename), false, true, '')))[1]::text::bigint), 0) FROM pg_tables WHERE schemaname = 'public'")"
  schema="$(query "$db" "SELECT 'V' || version FROM flyway_schema_history WHERE success ORDER BY installed_rank DESC LIMIT 1" 2>/dev/null || echo '?')"
  printf '%-14s %8s %10s %8s\n' "$db" "$tables" "$rows" "$schema"
done
[[ "$failed" == 0 ]] || { echo "== Trial failed: a database is missing"; exit 1; }
echo "== Trial passed"
$apply || exit 0

# ---- apply
compose() { docker compose --env-file .env -f infra/compose/compose.yaml -f infra/compose/compose.prod.yaml "$@"; }
mapfile -t services < <(compose config --services | grep -- '-service$')

echo "== Saving the current data first"
bash infra/scripts/backup.sh
echo "== Stopping the services; the site answers 502 until they are back"
compose stop "${services[@]}"
echo "== Replacing the databases"
errors="$(gzip -dc "$file" | compose exec -T postgres psql -U postgres -d postgres -q -X 2>&1 >/dev/null | load_errors)"
if [[ -n "$errors" ]]; then
  echo "$errors" | head -5
  echo "== Errors while loading; the copy saved above is the way back"
  exit 1
fi
echo "== Starting the services"
for service in "${services[@]}"; do
  compose up -d --wait --wait-timeout 240 "$service"
done
CURL_OPTIONS=-k bash infra/scripts/smoke-test.sh https://127.0.0.1
echo "== Restored $(basename "$file")"
