"""Puts the films now showing on sale for the coming days, through the public API.

    python infra/scripts/demo-showtimes.py https://chieubong.tech --days 3 --dry-run
    python infra/scripts/demo-showtimes.py https://chieubong.tech --days 3

Asks for an administrator's access token, because sign-in has a captcha. To get one: sign in on the
web site, open DevTools (F12) > Network, open the admin page, pick a request to /api/v1/ and copy
what follows "Bearer " in its Authorization header. It works for 15 minutes; do not share it.
Safe to run again: a room that is already in use at that time is skipped.
"""
import argparse, getpass, json, os, sys, time, urllib.error, urllib.request
from datetime import datetime, timedelta, timezone

sys.stdout.reconfigure(encoding='utf8')
VIETNAM = timezone(timedelta(hours=7))
STARTS = ['09:30', '13:00', '16:00', '19:00', '21:00']
PRICES = {'STANDARD': 85_000, 'VIP': 105_000, 'COUPLE': 220_000}

options = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
options.add_argument('base', help='for example https://chieubong.tech')
options.add_argument('--days', type=int, default=3, choices=range(1, 15), metavar='1-14', help='days to fill, today included')
options.add_argument('--dry-run', action='store_true', help='only show what would be created')
options = options.parse_args()


def call(method, path, body=None, token=None):
    # Cloudflare turns Python's default User-Agent away.
    headers = {'User-Agent': 'demo-showtimes', 'Content-Type': 'application/json'}
    if token: headers['Authorization'] = 'Bearer ' + token
    data = None if body is None else json.dumps(body).encode()
    try:
        with urllib.request.urlopen(urllib.request.Request(options.base.rstrip('/') + '/api/v1' + path, data, headers, method=method), timeout=20) as r:
            return r.status, json.load(r)
    except urllib.error.HTTPError as e:
        text = e.read()
        try:
            return e.code, json.loads(text)
        except ValueError:
            return e.code, {}


def get(path):
    code, body = call('GET', path)
    if code != 200: sys.exit(f'GET {path} answered {code}')
    return body


# Left behind by e2e-test.sh on a developer's machine.
real = lambda name: not name.startswith('E2E ')
films = [m for m in get('/movies?status=NOW_SHOWING&size=100')['items'] if real(m['title'])]
rooms = [(c['name'], r) for c in get('/cinemas') if real(c['name']) for r in c['rooms']]
# The API wants a price for exactly the seat types a room has.
prices = {r['id']: {s['type']: PRICES[s['type']] for s in get('/rooms/' + r['id'])['seats']} for _, r in rooms}
if not films or not rooms: sys.exit('There is no film now showing, or no room')

now = datetime.now(VIETNAM)
plan = []
for day in range(options.days):
    for hour, start in enumerate(STARTS):
        at = datetime.combine(now.date() + timedelta(days=day), datetime.strptime(start, '%H:%M').time(), VIETNAM)
        for number, (cinema, room) in enumerate(rooms):
            if at > now + timedelta(minutes=30):
                plan.append((at, cinema, room, films[(day + hour * len(rooms) + number) % len(films)]))

print(f'{len(films)} films, {len(rooms)} rooms, {len(plan)} showtimes until {plan[-1][0]:%d/%m %H:%M}' if plan else 'Nothing left to plan')
if options.dry_run or not plan:
    for at, cinema, room, film in plan: print(f"  {at:%d/%m %H:%M}  {room['name']:8} {film['title']}")
    sys.exit()

token = os.environ.get('ADMIN_TOKEN') or getpass.getpass('Access token (not shown): ')
created = skipped = 0
for at, cinema, room, film in plan:
    code, answer = call('POST', '/showtimes', {'movieId': film['id'], 'roomId': room['id'], 'startsAt': at.astimezone(timezone.utc).strftime('%Y-%m-%dT%H:%M:%SZ'), 'prices': prices[room['id']]}, token.strip())
    if code == 201: created += 1
    elif code == 409: skipped += 1
    else: sys.exit(f"{at:%d/%m %H:%M} {film['title']}: {code} {answer.get('code', '')} {answer.get('detail', '')} ({created} created before this)")
    time.sleep(.1)  # Stays under the gateway's rate limit.
print(f'{created} created, {skipped} already there')
