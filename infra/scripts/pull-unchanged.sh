#!/usr/bin/env bash
# Gets the images CI did not build, so the whole system can be tested:
# pull-unchanged.sh IMAGE_PREFIX [BUILT_COMPONENT...]
set -euo pipefail
prefix="${1:?usage: pull-unchanged.sh IMAGE_PREFIX [BUILT_COMPONENT...]}"
shift
built=" $* "
tags="$(bash "$(dirname "$0")/image-tags.sh")"
while read -r component tag; do
  [[ "$built" != *" $component "* ]] || continue
  echo "Pulling $prefix/$component:$tag"
  docker pull -q "$prefix/$component:$tag" </dev/null
  docker tag "$prefix/$component:$tag" "cinema/$component:local"
done <<<"$tags"
