#!/usr/bin/env bash
# Builds images from jars already produced by ./gradlew bootJar, and the web app.
# build-images.sh [COMPONENT...]; without arguments, everything that has a jar and the web app.
set -euo pipefail
cd "$(dirname "$0")/../.."
prefix="${IMAGE_PREFIX:-cinema}"
tag="${IMAGE_TAG:-local}"

# Links the packages to the repository on GitHub.
labels=()
if [[ -n "${GITHUB_REPOSITORY:-}" ]]; then
  labels=(--label "org.opencontainers.image.source=https://github.com/$GITHUB_REPOSITORY"
    --label "org.opencontainers.image.revision=$GITHUB_SHA")
fi

components=("$@")
if [[ $# -eq 0 ]]; then
  for jar in services/*/build/libs/app.jar; do components+=("$(echo "$jar" | cut -d/ -f2)"); done
  components+=(web)
fi

for component in "${components[@]}"; do
  echo "Building $prefix/$component:$tag"
  if [[ "$component" == web ]]; then
    # The web app is built inside Docker, so the runner needs no Node.js.
    docker build -q -f infra/docker/web.Dockerfile "${labels[@]}" -t "$prefix/web:$tag" .
  else
    docker build -q -f infra/docker/service.Dockerfile --build-arg "SERVICE=$component" "${labels[@]}" -t "$prefix/$component:$tag" .
  fi
done
