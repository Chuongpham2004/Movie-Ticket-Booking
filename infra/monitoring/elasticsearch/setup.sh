#!/usr/bin/env bash
# Log entries are kept for five days. Safe to run again.
set -euo pipefail
es=http://elasticsearch:9200
send() { curl -fsS -o /dev/null -X "$1" "$es/$2" -H 'Content-Type: application/json' -d "$3"; }

send PUT _index_template/logs-cinema '{
  "index_patterns": ["logs-cinema-*"],
  "priority": 500,
  "data_stream": {},
  "composed_of": ["ecs@mappings"],
  "template": {
    "settings": {"number_of_shards": 1, "number_of_replicas": 0, "mapping.ignore_malformed": true},
    "lifecycle": {"data_retention": "5d"},
    "mappings": {"properties": {
      "@timestamp": {"type": "date_nanos"},
      "message": {"type": "text"},
      "correlationId": {"type": "keyword"},
      "compose_service": {"type": "keyword"},
      "duration_seconds": {"type": "float"}
    }}
  }
}'
curl -fsS -o /dev/null "$es/_data_stream/logs-cinema-default" 2>/dev/null || send PUT _data_stream/logs-cinema-default ''
echo "Log storage is ready"
