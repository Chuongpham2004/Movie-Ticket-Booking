#!/bin/sh
# Certbot runs this after each new certificate. Nginx notices the change within 30 seconds.
set -eu
install -o 101 -g 101 -m 600 "$RENEWED_LINEAGE/privkey.pem" /tls/privkey.pem.new
install -o 101 -g 101 -m 644 "$RENEWED_LINEAGE/fullchain.pem" /tls/fullchain.pem.new
mv /tls/privkey.pem.new /tls/privkey.pem
mv /tls/fullchain.pem.new /tls/fullchain.pem
