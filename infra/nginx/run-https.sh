#!/bin/sh
# Starts Nginx and reloads it whenever the certificate changes.
touch /tmp/loaded
while sleep 30; do
  if [ /tls/fullchain.pem -nt /tmp/loaded ]; then
    touch /tmp/loaded
    nginx -c /etc/nginx/cinema/nginx.conf -s reload
  fi
done &
exec nginx -c /etc/nginx/cinema/nginx.conf -g 'daemon off;'
