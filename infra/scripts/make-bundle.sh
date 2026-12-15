#!/usr/bin/env bash
# Packs what the server needs for one release: make-bundle.sh IMAGE_PREFIX RELEASE OUTPUT
set -euo pipefail
prefix="${1:?}" release="${2:?}" output="$(realpath -m "${3:?}")"
cd "$(dirname "$0")/../.."
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
for service in services/*/ web; do echo "$prefix/$(basename "$service"):$release"; done >"$work/images.txt"
# Only committed files, so a local .env can never get in.
git archive HEAD infra | tar -x -C "$work"
tar -czf "$output" -C "$work" images.txt infra
