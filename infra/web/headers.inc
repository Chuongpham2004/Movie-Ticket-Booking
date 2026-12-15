# Only this site's own files run, plus Cloudflare's captcha on sign-in and sign-up. Posters may come
# from any HTTPS site; trailers play in YouTube's privacy-enhanced player; Grafana is framed from the
# same origin.
add_header Content-Security-Policy "default-src 'self'; script-src 'self' https://challenges.cloudflare.com; img-src 'self' data: https:; style-src 'self' 'unsafe-inline'; frame-src 'self' https://www.youtube-nocookie.com https://challenges.cloudflare.com; frame-ancestors 'self'; object-src 'none'; base-uri 'self'; form-action 'self'" always;
add_header X-Content-Type-Options nosniff always;
add_header Referrer-Policy same-origin always;
