#!/usr/bin/env bash
# Runs the Postman collection against a running system: e2e-test.sh http://localhost:8080
# Creates data, so do not point it at production.
set -euo pipefail
base="${1:?usage: e2e-test.sh BASE_URL}"
cd "$(dirname "$0")/../.."

setting() { grep "^$1=" infra/compose/.env | cut -d= -f2-; }

postman collection run "postman/collections/Cinema" \
  --env-var "base_url=$base" \
  --env-var "admin_email=$(setting ADMIN_EMAIL)" \
  --env-var "admin_password=$(setting ADMIN_PASSWORD)"

# Emails are sent in the background; Mailpit only exists in the demo setup.
for _ in $(seq 1 15); do
  inbox="$(curl -fsS "http://127.0.0.1:8025/api/v1/messages?limit=20" || true)"
  if [[ "$inbox" == *'"Subject":"Vé xem phim của bạn: E2E '* \
     && "$inbox" == *'"Subject":"Suất chiếu đã bị hủy: E2E '* ]]; then
    echo "ok    ticket and cancellation emails arrived"
    exit 0
  fi
  sleep 1
done
echo "FAIL  ticket or cancellation email did not arrive"
exit 1
