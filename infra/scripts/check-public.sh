#!/usr/bin/env bash
# Checks from outside that HTTPS works with a trusted certificate: check-public.sh ADDRESS
# For a domain, its www name must lead there too. The first certificate can take a few minutes.
set -euo pipefail
address="${1:?usage: check-public.sh ADDRESS}"
urls=("https://$address/healthz")
[[ "$address" =~ [a-z] ]] && urls+=("https://www.$address/healthz")
for _ in $(seq 1 20); do
  if curl -fsSL --max-time 10 -o /dev/null "${urls[@]}"; then
    echo "HTTPS works with a trusted certificate: ${urls[*]}"
    exit 0
  fi
  sleep 15
done
echo "::error::The release is running, but HTTPS does not answer with a trusted certificate."
exit 1
