#!/usr/bin/env bash
# Fails when an image has a HIGH or CRITICAL vulnerability that already has a fix.
# scan-images.sh [COMPONENT...]; without arguments, all of them.
set -euo pipefail
cd "$(dirname "$0")/../.."
# Stops Git Bash on Windows from rewriting the paths inside the container.
export MSYS_NO_PATHCONV=1
prefix="${IMAGE_PREFIX:-cinema}"
tag="${IMAGE_TAG:-local}"
trivy="aquasec/trivy:${TRIVY_VERSION:-0.77.0}"
reports="build/reports/trivy"
mkdir -p "$reports"
failed=0

[[ $# -gt 0 ]] || set -- services/*/ web
for dir in "$@"; do
  service="$(basename "$dir")"
  echo "Scanning $prefix/$service:$tag"
  if ! docker run --rm -v /var/run/docker.sock:/var/run/docker.sock -v cinema-trivy-cache:/root/.cache \
    "$trivy" image --quiet --scanners vuln --severity HIGH,CRITICAL --ignore-unfixed --exit-code 1 \
    "$prefix/$service:$tag" | tee "$reports/$service.txt"; then
    failed=1
  fi
done

exit "$failed"
