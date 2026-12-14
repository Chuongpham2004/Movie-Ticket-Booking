#!/usr/bin/env bash
# Creates infra/compose/.env with random secrets. Safe to run again: it only adds settings that are
# new in .env.example and never changes existing ones. Takes another target file as an argument.
set -euo pipefail
target="$(realpath -m "${1:-$(dirname "$0")/../compose/.env}")"
cd "$(dirname "$0")/../compose"
umask 077
touch "$target"

while IFS= read -r line; do
  [[ "$line" =~ ^([A-Z_]+)=(.*)$ ]] || continue
  key="${BASH_REMATCH[1]}"
  value="${BASH_REMATCH[2]}"
  grep -q "^$key=" "$target" && continue
  case "$value" in
    change-me) value="$(openssl rand -hex 16)" ;;
    generate-rsa-key)
      # genpkey's own DER output is the older PKCS#1 format, which Java cannot read.
      value="$(openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 2>/dev/null |
        openssl pkcs8 -topk8 -nocrypt -outform DER | openssl base64 -A)"
      ;;
  esac
  echo "$key=$value" >>"$target"
  echo "added $key"
done <.env.example
