#!/usr/bin/env bash
# Checks a running system through its public entry point: smoke-test.sh http://localhost:8080
set -euo pipefail
base="${1:?usage: smoke-test.sh BASE_URL}"
failed=0
# Extra curl options, for example -k before the server has a trusted certificate.
read -ra options <<<"${CURL_OPTIONS:-}"

expect() {
  local name="$1" want="$2" path="$3"
  shift 3
  local got
  got="$(curl -sS -o /dev/null -w '%{http_code}' --max-time 10 "${options[@]}" "$@" "$base$path" || true)"
  if [[ "$got" == "$want" ]]; then
    echo "ok    $name"
  else
    echo "FAIL  $name: expected $want, got ${got:-no response}"
    failed=1
  fi
}

expect "gateway is up" 200 /healthz
expect "movies are public" 200 /api/v1/movies
expect "genres are public" 200 /api/v1/genres
expect "cinemas are public" 200 /api/v1/cinemas
expect "showtimes are public" 200 /api/v1/showtimes
expect "sign-in is reachable" 400 /api/v1/auth/login -X POST -H 'Content-Type: application/json' -d '{}'
expect "bookings need a token" 401 /api/v1/bookings
expect "payments need a token" 401 /api/v1/payments/00000000-0000-0000-0000-000000000000
expect "profile needs a token" 401 /api/v1/users/me
expect "writing needs a token" 401 /api/v1/movies -X POST -H 'Content-Type: application/json' -d '{}'
expect "actuator is private" 404 /actuator/health
expect "internal endpoints are private" 404 /internal/jwks
expect "unknown API paths are not the web app" 404 /api/v1/nothing
expect "the web app is served" 200 /
expect "web app pages load directly" 200 /movies/00000000-0000-0000-0000-000000000000
expect "the showtimes page loads directly" 200 /lich-chieu
expect "monitoring needs an administrator" 401 /grafana/

headers="$(curl -sS -D - -o /dev/null --max-time 10 "${options[@]}" \
  -H 'X-Correlation-ID: smoke-test-1' "$base/api/v1/genres" || true)"
if [[ "${headers,,}" == *'x-correlation-id: smoke-test-1'* ]]; then
  echo "ok    correlation ID is returned"
else
  echo "FAIL  correlation ID is returned"
  failed=1
fi

exit "$failed"
