#!/usr/bin/env bash
# Creates the view "Log hệ thống" so that Discover works right away.
set -euo pipefail
curl -fsS -o /dev/null -X POST http://kibana:5601/api/data_views/data_view \
  -H 'kbn-xsrf: true' -H 'Content-Type: application/json' -d '{
    "override": true,
    "data_view": {"id": "cinema-logs", "name": "Log hệ thống", "title": "logs-cinema-*", "timeFieldName": "@timestamp"}
  }'
curl -fsS -o /dev/null -X POST http://kibana:5601/api/data_views/default \
  -H 'kbn-xsrf: true' -H 'Content-Type: application/json' -d '{"data_view_id": "cinema-logs", "force": true}'
echo "Kibana is ready"
