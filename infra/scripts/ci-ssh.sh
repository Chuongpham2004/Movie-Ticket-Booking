#!/usr/bin/env bash
# Runs in GitHub Actions: makes "ssh vps" work. Only the server key saved in KNOWN_HOSTS is accepted.
set -euo pipefail
: "${SSH_KEY:?add the secret VPS_SSH_KEY}" "${KNOWN_HOSTS:?add the secret VPS_KNOWN_HOSTS}"
: "${HOST:?add the secret VPS_HOST}" "${VPS_USER:?}" "${PORT:?}"
umask 077
mkdir -p ~/.ssh
printf '%s\n' "$SSH_KEY" >~/.ssh/deploy
printf '%s\n' "$KNOWN_HOSTS" >~/.ssh/known_hosts
cat >~/.ssh/config <<CONFIG
Host vps
  HostName $HOST
  User $VPS_USER
  Port $PORT
  IdentityFile ~/.ssh/deploy
  IdentitiesOnly yes
  StrictHostKeyChecking yes
  ServerAliveInterval 30
CONFIG
