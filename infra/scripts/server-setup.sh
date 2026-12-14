#!/usr/bin/env bash
# Prepares a new server once: sudo bash server-setup.sh. Safe to run again.
set -euo pipefail
[[ $EUID == 0 ]] || { echo "Run this with sudo"; exit 1; }
user="${SUDO_USER:?run this with sudo from the deployment account}"
home="$(getent passwd "$user" | cut -d: -f6)"

if [[ -z "$(swapon --show --noheadings)" ]]; then
  fallocate -l 4G /swapfile
  chmod 600 /swapfile
  mkswap /swapfile >/dev/null
  swapon /swapfile
  grep -q '^/swapfile ' /etc/fstab || echo '/swapfile none swap sw 0 0' >>/etc/fstab
fi

# Use swap only under pressure; Elasticsearch needs the larger map count.
printf 'vm.swappiness=10\nvm.max_map_count=262144\n' >/etc/sysctl.d/90-cinema.conf
sysctl -q -p /etc/sysctl.d/90-cinema.conf

command -v cron >/dev/null || { apt-get update -q && apt-get install -y -q cron; }
systemctl enable -q --now cron
install -d -o "$user" -g "$user" -m 700 "$home/cinema" "$home/cinema/backups"
echo "30 19 * * * $user bash $home/cinema/infra/scripts/backup.sh >>$home/cinema/backups/backup.log 2>&1" \
  >/etc/cron.d/cinema-backup

echo "Swap:"
swapon --show
echo "Map count: $(sysctl -n vm.max_map_count)"
echo "Programs already using port 80 or 443 (there should be none before the first deployment):"
ss -ltnpH '( sport = :80 or sport = :443 )'
echo "Ready"
