#!/usr/bin/env bash
# Checks from outside that HTTPS works with a trusted certificate: check-public.sh ADDRESS
# The first certificate can take a few minutes.
set -euo pipefail
for _ in $(seq 1 20); do
  if curl -fsS --max-time 10 -o /dev/null "https://${1:?}/healthz"; then
    echo "HTTPS works with a trusted certificate"
    exit 0
  fi
  sleep 15
done
echo "::error::The release is running, but HTTPS does not answer with a trusted certificate."
exit 1
