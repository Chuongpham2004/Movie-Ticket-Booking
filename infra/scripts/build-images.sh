#!/usr/bin/env bash
# Builds one image per service from jars already produced by ./gradlew bootJar, and the web app.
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

for jar in services/*/build/libs/app.jar; do
  service="$(echo "$jar" | cut -d/ -f2)"
  echo "Building $prefix/$service:$tag"
  docker build -q -f infra/docker/service.Dockerfile --build-arg "SERVICE=$service" "${labels[@]}" -t "$prefix/$service:$tag" .
done

# The web app is built inside Docker, so the runner needs no Node.js.
echo "Building $prefix/web:$tag"
docker build -q -f infra/docker/web.Dockerfile "${labels[@]}" -t "$prefix/web:$tag" .
