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
