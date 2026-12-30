#!/usr/bin/env bash
# Prints "component tag" for every image, or only the tag: image-tags.sh [COMPONENT]
# The tag is a hash of the committed files the image and its tests are made from. The same tag
# therefore means the same source, and an image that is already in the registry needs no new build.
set -euo pipefail
cd "$(dirname "$0")/../.."

inputs() {
  echo .dockerignore infra/scripts/build-images.sh
  if [[ "$1" == web ]]; then
    echo frontend infra/web infra/docker/web.Dockerfile
    return
  fi
  echo "services/$1" libs/web build-logic gradle gradle.properties settings.gradle infra/docker/service.Dockerfile
  # Tests of these services also read the event contracts.
  if grep -q ':libs:messaging' "services/$1/build.gradle"; then
    echo libs/messaging contracts/events
  fi
}

tag() {
  local paths files
  read -ra paths <<<"$(inputs "$1" | tr '\n' ' ')"
  files="$(git ls-tree -r HEAD -- "${paths[@]}")"
  [[ -n "$files" ]] || { echo "No committed files for $1" >&2; exit 1; }
  echo "src-$(sha256sum <<<"$files" | cut -c1-20)"
}

if [[ $# -gt 0 ]]; then
  [[ "$1" == web || -d "services/$1" ]] || { echo "No such component: $1" >&2; exit 1; }
  tag "$1"
else
  for dir in services/*/ web; do
    component="$(basename "$dir")"
    value="$(tag "$component")"
    echo "$component $value"
  done
fi
