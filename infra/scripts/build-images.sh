#!/usr/bin/env bash
# Builds one image per service from jars already produced by ./gradlew bootJar.
set -euo pipefail
cd "$(dirname "$0")/../.."
prefix="${IMAGE_PREFIX:-cinema}"
tag="${IMAGE_TAG:-local}"

for jar in services/*/build/libs/app.jar; do
  service="$(echo "$jar" | cut -d/ -f2)"
  echo "Building $prefix/$service:$tag"
  docker build -q -f infra/docker/service.Dockerfile --build-arg "SERVICE=$service" -t "$prefix/$service:$tag" .
done
