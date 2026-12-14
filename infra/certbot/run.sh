#!/bin/sh
# Certificates for IP addresses last six days, so this checks for renewal several times a day.
set -u

# Nginx cannot start without a certificate, and Let's Encrypt cannot check us without Nginx.
if [ ! -s /tls/fullchain.pem ]; then
  openssl req -x509 -newkey rsa:2048 -nodes -days 30 -subj /CN=placeholder \
    -keyout /tls/privkey.pem -out /tls/placeholder.pem 2>/dev/null
  chown 101:101 /tls/privkey.pem
  chmod 600 /tls/privkey.pem
  mv /tls/placeholder.pem /tls/fullchain.pem
fi

until wget -q -O /dev/null http://nginx:8080/healthz; do sleep 2; done

while true; do
  # ACME_OPTIONS is split into words on purpose; it is only used for testing.
  # shellcheck disable=SC2086
  if certbot certonly --non-interactive --agree-tos --register-unsafely-without-email \
    --webroot --webroot-path /webroot --ip-address "$PUBLIC_IP" --cert-name cinema \
    --preferred-profile shortlived --keep-until-expiring \
    --deploy-hook "sh /certbot/install.sh" ${ACME_OPTIONS:-}; then
    sleep 6h
  else
    echo "Certificate request failed; trying again in one hour"
    sleep 1h
  fi
done
