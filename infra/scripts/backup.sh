#!/usr/bin/env bash
# Runs on the server: saves every database to backups/ and keeps the newest 14 files.
# Deployments run it, and so does cron every night.
set -euo pipefail
cd "${CINEMA_HOME:-$HOME/cinema}"
umask 077
mkdir -p backups
file="backups/$(date -u +%Y%m%dT%H%M%SZ).sql.gz"
trap 'rm -f "$file.part"' EXIT

docker compose --env-file .env -f infra/compose/compose.yaml -f infra/compose/compose.prod.yaml \
  exec -T postgres pg_dumpall -U postgres --clean --if-exists </dev/null | gzip >"$file.part"
# pg_dumpall writes this near the end, so a cut-off dump is noticed.
[[ "$(gzip -dc "$file.part" | tail -8)" == *"database cluster dump complete"* ]] ||
  { echo "The dump is incomplete"; exit 1; }
mv "$file.part" "$file"
echo "Saved $file ($(du -h "$file" | cut -f1))"

find backups -name '*.sql.gz' | sort -r | tail -n +15 | xargs -r rm -f
