#!/usr/bin/env bash
# Runs on the server: deploy.sh RELEASE, where RELEASE is sha-<commit> or "previous".
# The bundle releases/RELEASE.tgz must already be there. If the new release does not become healthy,
# the one that ran before is restored and the script still fails, so the workflow turns red.
#
# Settings: IMAGE_PREFIX and PUBLIC_IP (needed on the first deployment, then remembered),
# PUBLIC_DOMAIN (remembered; an empty value removes it), CLOUDFLARE_ONLY (true or false, remembered), and
# REGISTRY_USER with the registry token on standard input when images are private.
set -euo pipefail

root="${CINEMA_HOME:-$HOME/cinema}"
release="${1:?usage: deploy.sh RELEASE}"
keep=5
umask 077
mkdir -p "$root"/{releases,backups,infra}
cd "$root"

exec 9>deploy.lock
flock -n 9 || { echo "Another deployment is running"; exit 1; }

read_file() { cat "$1" 2>/dev/null || true; }
current="$(read_file releases/current)"
if [[ "$release" == previous ]]; then
  release="$(read_file releases/previous)"
  [[ -n "$release" ]] || { echo "There is no previous release"; exit 1; }
fi
[[ "$release" =~ ^sha-[0-9a-f]{40}$ ]] || { echo "Not a release name: $release"; exit 1; }
[[ -s "releases/$release.tgz" ]] || { echo "No bundle for $release"; exit 1; }

setting() { sed -n "s/^$1=//p" .env | tail -1; }
set_setting() {
  sed -i "/^$1=/d" .env
  echo "$1=$2" >>.env
}
touch .env
prefix="${IMAGE_PREFIX:-$(setting IMAGE_PREFIX)}"
address="${PUBLIC_IP:-$(setting PUBLIC_IP)}"
: "${prefix:?set IMAGE_PREFIX}" "${address:?set PUBLIC_IP}"
domain="${PUBLIC_DOMAIN-$(setting PUBLIC_DOMAIN)}"
[[ "$domain" =~ ^([a-z0-9-]+\.)+[a-z]{2,}$|^$ ]] || { echo "Not a domain name: $domain"; exit 1; }
set_setting IMAGE_PREFIX "$prefix"
set_setting PUBLIC_IP "$address"
set_setting PUBLIC_DOMAIN "$domain"
cloudflare_only="${CLOUDFLARE_ONLY-$(setting CLOUDFLARE_ONLY)}"
[[ "$cloudflare_only" =~ ^(true|false|)$ ]] || { echo "CLOUDFLARE_ONLY is true or false, not: $cloudflare_only"; exit 1; }
set_setting CLOUDFLARE_ONLY "$cloudflare_only"
# The shell's environment would win over .env.
unset IMAGE_PREFIX IMAGE_TAG PUBLIC_IP PUBLIC_DOMAIN CLOUDFLARE_ONLY

compose() {
  docker compose --env-file .env -f infra/compose/compose.yaml -f infra/compose/compose.prod.yaml "$@"
}

# Where plain HTTP sends visitors. Written for every release, also older ones that do not use it.
write_canonical_host() {
  local value
  value="$(setting PUBLIC_DOMAIN)"
  # shellcheck disable=SC2016 # These are Nginx variables.
  printf 'map $host $canonical_host {\n    default %s;\n}\n' "${value:-\$host}" >infra/nginx/https/canonical.conf
}

# Who may connect to ports 80 and 443. With CLOUDFLARE_ONLY=true: Cloudflare's ranges, from
# cloudflare.conf, and the server itself (Docker networks), for the smoke test and Prometheus.
# Written for every release; releases from before it ignore the file.
write_origin_access() {
  local range
  {
    echo '# Written by deploy.sh. 1 for a connection that is turned away.'
    # shellcheck disable=SC2016 # These are Nginx variables.
    echo 'geo $realip_remote_addr $outside_cloudflare {'
    if [[ "$(setting CLOUDFLARE_ONLY)" == true && -s infra/nginx/https/cloudflare.conf ]]; then
      echo '    default 1;'
      for range in 127.0.0.0/8 10.0.0.0/8 172.16.0.0/12 192.168.0.0/16 ::1/128 fc00::/7; do
        echo "    $range 0;"
      done
      sed -n 's/^ *set_real_ip_from \([0-9a-f.:/]*\);.*/    \1 0;/p' infra/nginx/https/cloudflare.conf
    else
      echo '    default 0;'
    fi
    echo '}'
  } >infra/nginx/https/origin.conf
}

images_of() { tar -xzOf "releases/$1.tgz" images.txt; }

# Every component has its own tag, so Compose only replaces the containers whose image changed.
# Releases from before that only read IMAGE_TAG; their images all have the release's name as tag.
set_image_tags() {
  local image name
  set_setting IMAGE_TAG "$1"
  for image in $(images_of "$1"); do
    name="${image##*/}"
    name="${name%%:*}"
    name="${name//-/_}"
    set_setting "${name^^}_TAG" "${image##*:}"
  done
}

# A subshell, so the registry token is deleted whatever happens.
pull() (
  login="$(mktemp -d)"
  trap 'rm -rf "$login"' EXIT
  if [[ -n "${REGISTRY_USER:-}" ]]; then
    docker --config "$login" login "${prefix%%/*}" -u "$REGISTRY_USER" --password-stdin >/dev/null 2>&1 ||
      { echo "Registry login failed"; exit 1; }
  fi
  for image in $(images_of "$1"); do
    docker image inspect "$image" >/dev/null 2>&1 ||
      docker --config "$login" pull -q "$image" </dev/null || exit 1
  done
)

nginx() { compose exec -T nginx nginx -c /etc/nginx/cinema/nginx.conf "$@" </dev/null; }

# One at a time: a small server cannot start every JVM at once, and the others keep working.
start_services() {
  local service
  for service in $(compose config --services | grep -- '-service$' | sort); do
    compose up -d --wait --wait-timeout 240 "$service" || return 1
  done
}

# Replaces files but keeps folders, because running containers have the folders mounted.
start() {
  find infra -type f -delete &&
    tar -xzf "releases/$1.tgz" infra &&
    write_canonical_host &&
    write_origin_access &&
    find infra -type d -exec chmod 755 {} + &&
    find infra -type f -exec chmod 644 {} + &&
    bash infra/scripts/init-env.sh .env &&
    set_image_tags "$1" &&
    compose config -q &&
    { [[ -z "$(compose ps -q --status running nginx)" ]] || nginx -t; } &&
    start_services &&
    compose up -d --wait --wait-timeout 240 --remove-orphans &&
    nginx -s reload &&
    sleep 2 &&
    # Here the question is whether the application works; the workflow checks the certificate.
    CURL_OPTIONS=-k bash infra/scripts/smoke-test.sh https://127.0.0.1
}

echo "== Downloading images of $release"
pull "$release"

if [[ -n "$current" ]]; then
  if [[ -n "$(compose ps -q --status running postgres)" ]]; then
    echo "== Backing up the databases"
    bash infra/scripts/backup.sh
  else
    echo "== PostgreSQL is not running, so there is no new backup"
  fi
fi

echo "== Starting $release (before: ${current:-nothing})"
if start "$release"; then
  if [[ "$release" != "$current" ]]; then
    [[ -z "$current" ]] || echo "$current" >releases/previous
    echo "$release" >releases/current
  fi
  echo "$(date -u +%FT%TZ) deployed $release" >>releases/history.log
else
  echo "== $release is not healthy"
  compose ps -a || true
  compose logs --tail 40 --no-color || true
  echo "$(date -u +%FT%TZ) failed $release" >>releases/history.log
  if [[ -z "$current" || "$current" == "$release" ]]; then
    echo "== Nothing to go back to"
    exit 1
  fi
  echo "== Going back to $current"
  if start "$current"; then
    echo "$(date -u +%FT%TZ) restored $current" >>releases/history.log
    echo "== $current is running again"
  else
    echo "== $current did not start either: the system needs attention"
  fi
  exit 1
fi

# Monitoring is a separate project: when it fails, the workflow turns red but the release stays.
start_monitoring() {
  CONFIG_HASH="$(find infra/monitoring -type f | sort | xargs sha256sum | sha256sum | cut -c1-12)" \
    docker compose --env-file .env -f infra/monitoring/compose.yaml \
    up -d --quiet-pull --wait --wait-timeout 420 --remove-orphans
}

# Old releases, and their images that no remaining release uses. The running one and the previous one
# always stay.
find releases -name 'sha-*.tgz' -printf '%T@ %p\n' | sort -rn | tail -n +$((keep + 1)) | cut -d' ' -f2 |
  while read -r old; do
    name="$(basename "$old" .tgz)"
    [[ "$name" != "$release" && "$name" != "$(read_file releases/previous)" ]] || continue
    images="$(images_of "$name")"
    rm -f "$old"
    kept="$(for bundle in releases/sha-*.tgz; do images_of "$(basename "$bundle" .tgz)"; done)"
    for image in $images; do
      grep -qxF "$image" <<<"$kept" || docker image rm "$image" >/dev/null 2>&1 || true
    done
  done
echo "== $release is live"

if [[ -f infra/monitoring/compose.yaml ]]; then
  echo "== Starting monitoring"
  start_monitoring || { echo "== The application is running, but monitoring is not healthy"; exit 1; }
  echo "== Monitoring is running"
fi
