#!/usr/bin/env bash
# Packs what the server needs for one release: make-bundle.sh IMAGE_PREFIX OUTPUT
# images.txt names the exact image of every component; most are the same as in the release before.
set -euo pipefail
prefix="${1:?}" output="$(realpath -m "${2:?}")"
cd "$(dirname "$0")/../.."
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
bash infra/scripts/image-tags.sh | while read -r component tag; do echo "$prefix/$component:$tag"; done >"$work/images.txt"
# Only committed files, so a local .env can never get in.
git archive HEAD infra | tar -x -C "$work"
tar -czf "$output" -C "$work" images.txt infra
