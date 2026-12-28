"""Checks the six technical risks of the course outline (section 9) on the local Compose system.

Start the system, run infra/scripts/e2e-test.sh so that a showtime is on sale, then:
    python infra/scripts/risk-test.py
Takes about a minute. It edits data and stops movie-service, so never run it against production.
Risk 6 needs Prometheus from infra/monitoring; without it that part is reported as skipped.
"""
import base64, json, re, subprocess, sys, time, urllib.error, urllib.parse, urllib.request, uuid
from collections import Counter
from concurrent.futures import ThreadPoolExecutor

sys.stdout.reconfigure(encoding='utf8')
GATEWAY = 'http://localhost:8080'
API = GATEWAY + '/api/v1'
SERVICES = ['identity', 'movie', 'cinema', 'schedule', 'booking', 'payment', 'notification']
env = dict(l.strip().split('=', 1) for l in open('infra/compose/.env', encoding='utf8') if '=' in l and not l.startswith('#'))
started = time.time()
results = {'ok': 0, 'FAIL': 0, 'skip': 0}


def report(kind, what):
    results[kind] += 1
    print(f'   {kind:4} {what}', flush=True)


def check(passed, what, detail=''):
    report('ok' if passed else 'FAIL', what if passed or detail == '' else f'{what}: {detail}')


def compose(*args):
    r = subprocess.run(['docker', 'compose', '-f', 'infra/compose/compose.yaml', *args], capture_output=True, text=True, encoding='utf8')
    if r.returncode:
        raise RuntimeError(r.stderr.strip()[-300:])
    return r.stdout.strip()


def sql(db, query):
    return compose('exec', '-T', 'postgres', 'psql', '-U', 'postgres', '-d', db, '-v', 'ON_ERROR_STOP=1', '-Atc', query)


def request(method, url, body=None, headers=None):
    r = urllib.request.Request(url, method=method, headers=headers or {}, data=None if body is None else json.dumps(body).encode())
    if body is not None:
        r.add_header('Content-Type', 'application/json')
    try:
        with urllib.request.urlopen(r, timeout=20) as x:
            return x.status, json.loads(x.read() or b'null')
    except urllib.error.HTTPError as e:
        text = e.read()
        try:
            return e.code, json.loads(text)
        except ValueError:
            return e.code, None


def call(method, path, body=None, token=None, key=None):
    headers = {}
    if token: headers['Authorization'] = 'Bearer ' + token
    if key: headers['Idempotency-Key'] = key
    return request(method, API + path, body, headers)


def wait(condition, what, seconds=30):
    begin = time.time()
    while time.time() - begin < seconds:
        if condition():
            return report('ok', f'{what} ({time.time() - begin:.0f}s)')
        time.sleep(.5)
    report('FAIL', f'{what}: not within {seconds}s')


def account():
    email, password = f'risk-{uuid.uuid4().hex[:8]}@example.com', 'secret-' + uuid.uuid4().hex
    code, _ = call('POST', '/auth/register', {'email': email, 'password': password, 'fullName': 'Risk Test'})
    assert code == 201, f'register answered {code}'
    code, tokens = call('POST', '/auth/login', {'email': email, 'password': password})
    assert code == 200, f'login answered {code}'
    return {'email': email, 'password': password, 'access': tokens['accessToken'], 'refresh': tokens['refreshToken']}


def prometheus(query):
    try:
        _, answer = request('GET', 'http://127.0.0.1:9090/api/v1/query?query=' + urllib.parse.quote(query))
        found = answer['data']['result']
        return float(found[0]['value'][1]) if found else None
    except OSError:
        return None


METRICS = {name: f'sum(cinema_bookings_total{{status="{name}"}})' for name in ('pending_payment', 'confirmed', 'payment_failed', 'expired')}
METRICS['seat_conflicts'] = 'sum(cinema_seat_conflicts_total)'
expected = Counter()
before = {name: prometheus(query) for name, query in METRICS.items()}

show = sql('booking', """select s.id from showtime s join showtime_seat t on t.showtime_id = s.id
    where s.starts_at > now() + interval '1 hour' and not s.cancelled group by 1
    order by count(*) filter (where t.status = 'AVAILABLE') desc limit 1""")
assert show, 'no showtime on sale: run infra/scripts/e2e-test.sh first'
an, binh = account(), account()
free = lambda: [s['seatId'] for s in call('GET', f'/showtimes/{show}/seats')[1] if s['available']]
assert len(free()) >= 6, 'fewer than 6 free seats: run infra/scripts/e2e-test.sh for a new showtime'
status = lambda b: call('GET', '/bookings/' + b, token=an['access'])[1]['status']
seat_of = lambda b: sql('booking', f"select coalesce(string_agg(status, ','), 'none') from showtime_seat where booking_id = '{b}'")
confirm = lambda b, outcome='SUCCESS': call('POST', f'/payments/{b}/confirm', {'outcome': outcome}, an['access'])


def book(user, seats):
    code, body = call('POST', '/bookings', {'showtimeId': show, 'seatIds': seats}, user['access'], uuid.uuid4().hex)
    if code == 201: expected['pending_payment'] += 1
    if code == 409: expected['seat_conflicts'] += 1
    return code, body


def hold():
    seat = free()[0]
    code, b = book(an, [seat])
    assert code == 201, (code, b)
    while call('GET', f"/payments/{b['id']}", token=an['access'])[0] != 200: time.sleep(.2)
    return b['id'], seat


print('1. Two people choose the same seat')
with ThreadPoolExecutor(30) as pool:
    seat = free()[0]
    codes = Counter(c for c, _ in pool.map(lambda i: book((an, binh)[i % 2], [seat]), range(30)))
    check(codes == {201: 1, 409: 29}, '30 requests at once for one seat: 1 wins, 29 are told it is taken', dict(codes))
    owners = sql('booking', f"select count(distinct b.booking_id) from booking_seat b join booking k on k.id = b.booking_id where k.showtime_id = '{show}' and b.seat_id = '{seat}' and k.status in ('PENDING_PAYMENT', 'CONFIRMED')")
    check(owners == '1', 'the database holds one booking for that seat', owners)
    time.sleep(2)  # Lets the gateway's rate limit recover.
    pair = free()[:2]
    codes = Counter(c for c, _ in pool.map(lambda i: book((an, binh)[i % 2], pair[::-1] if i % 2 else pair), range(20)))
    check(codes == {201: 1, 409: 19}, '20 requests for two seats in opposite order: no deadlock, no half booking', dict(codes))
time.sleep(2)

print('2. Seats are released when payment fails or never comes')
b, seat = hold()
check(confirm(b, 'FAILURE')[0] == 200, 'the payment is made to fail')
expected['payment_failed'] += 1
wait(lambda: status(b) == 'PAYMENT_FAILED' and seat in free(), 'the seat is free again after the failure')
b, seat = hold()
check(seat not in free(), 'another seat is held')
sql('booking', f"update booking set expires_at = now() where id = '{b}'")
expected['expired'] += 1
wait(lambda: status(b) == 'EXPIRED' and seat in free(), 'the seat is free again after the deadline')
wait(lambda: sql('payment', f"select status from payment where booking_id = '{b}'") == 'CANCELLED', 'its payment is closed')
check(confirm(b)[0] == 409, 'paying for it now is refused')

print('3. Payment events arrive twice or late')
b, seat = hold()
check([confirm(b)[0], confirm(b)[0]] == [200, 200], 'the customer pays twice')
expected['confirmed'] += 1
wait(lambda: status(b) == 'CONFIRMED', 'the booking is confirmed')
ticket = sql('booking', f"select ticket_code from booking where id = '{b}'")
check(sql('payment', f"select count(*) from outbox_event where type = 'payment.succeeded' and body::json ->> 'aggregateId' = '{b}'") == '1', 'only one payment.succeeded was sent')
event = json.loads(sql('payment', f"select body from outbox_event where type = 'payment.succeeded' and body::json ->> 'aggregateId' = '{b}'"))
credentials = base64.b64encode(f"{env['RABBITMQ_USER']}:{env['RABBITMQ_PASSWORD']}".encode()).decode()


def publish(message):
    code, answer = request('POST', 'http://127.0.0.1:15672/api/exchanges/%2F/cinema.events/publish',
        {'properties': {'content_type': 'application/json', 'delivery_mode': 2}, 'routing_key': message['type'],
         'payload': json.dumps(message), 'payload_encoding': 'string'}, {'Authorization': 'Basic ' + credentials})
    assert code == 200 and answer['routed'], (code, answer)


processed = lambda m: sql('booking', f"select count(*) from processed_message where message_id = '{m['messageId']}'") == '1'
copy = {**event, 'messageId': str(uuid.uuid4())}
publish(event)  # Redelivered by the broker: the same message ID.
publish(copy)   # Sent again by the payment side: a new ID for the same payment.
wait(lambda: processed(copy), 'the event is delivered twice more')
check(sql('booking', f"select status || ' ' || saga_state || ' ' || ticket_code from booking where id = '{b}'") == f'CONFIRMED COMPLETED {ticket}', 'the booking and its ticket code did not change')
check(sql('notification', f"select count(*) from notification where booking_id = '{b}'") == '1', 'there is one ticket email')
# A late payment: the booking expired, but the payment side had already taken the money.
b, seat = hold()
sql('booking', f"update booking set expires_at = now() where id = '{b}'")
expected['expired'] += 1
wait(lambda: status(b) == 'EXPIRED', 'another booking expires')
wait(lambda: sql('payment', f"select status from payment where booking_id = '{b}'") == 'CANCELLED', 'its payment is closed')
sql('payment', f"update payment set status = 'SUCCEEDED' where booking_id = '{b}'")
publish({**event, 'messageId': str(uuid.uuid4()), 'aggregateId': b, 'payload': {**event['payload'], 'bookingId': b}})
wait(lambda: sql('booking', f"select saga_state from booking where id = '{b}'") == 'COMPENSATED', 'the late payment leads to a refund')
check(sql('payment', f"select status from payment where booking_id = '{b}'") == 'REFUNDED', 'the money went back')
check(seat_of(b) == 'none', 'the late payment did not take the seat back')
dead = [l for l in compose('exec', '-T', 'rabbitmq', 'rabbitmqctl', '-q', 'list_queues', 'name', 'messages').splitlines() if '.dlq' in l and l.split()[-1] != '0']
check(not dead, 'no event ended in a dead-letter queue', dead)

print('4. Secrets stay out of logs and answers')
code, wrong = call('POST', '/auth/login', {'email': an['email'], 'password': 'wrong-' + an['password']})
check(code == 401 and an['password'] not in json.dumps(wrong), 'a wrong password is refused and not repeated', code)
code, answer = call('GET', '/bookings', token=an['access'][:-6] + 'xxxxxx')
check(code == 401, 'a token with a changed signature is refused', code)
check(call('GET', '/bookings/' + b, token=binh['access'])[0] == 404, "one customer cannot read another's booking")
check(call('POST', '/genres', {'name': 'x'}, an['access'])[0] in (403, 404, 405), 'a customer has no administrator rights')
logs = compose('logs', '--no-color', '--since', str(int(started) - 5))
check('Booking' in logs and len(logs) > 10_000, f'{len(logs) // 1000} kB of logs from this run were read')
secrets = {f'the {k} of a customer': v for k, v in an.items()}
secrets |= {k: v for k, v in env.items() if re.search('PASSWORD|SECRET|PRIVATE_KEY', k) and len(v) >= 8}
leaked = [name for name, value in secrets.items() if value in logs]
check(not leaked, f'none of {len(secrets)} passwords, keys, tokens and addresses is in the logs', leaked)
check(not re.search(r'eyJ[\w-]{20,}\.', logs), 'no other token is in the logs')

print('5. A broken release is noticed after deployment')
smoke = lambda: subprocess.run(['bash', 'infra/scripts/smoke-test.sh', GATEWAY], capture_output=True, text=True, encoding='utf8')
healthy = smoke()
check(healthy.returncode == 0, f"the smoke test passes on a healthy system ({healthy.stdout.count('ok ')} checks)", healthy.stdout)
compose('stop', '-t', '5', 'movie-service')
try:
    broken = smoke()
    check(broken.returncode != 0 and 'FAIL  movies are public' in broken.stdout, 'it fails when movie-service is down, which makes deploy.sh roll back', broken.stdout)
finally:
    compose('up', '-d', '--wait', 'movie-service')
check(smoke().returncode == 0, 'it passes again after recovery')

print('6. Dashboards show what really happened')
if None in before.values():
    report('skip', 'Prometheus is not running on 127.0.0.1:9090')
else:
    change = lambda: {name: round((prometheus(query) or 0) - before[name]) for name, query in METRICS.items()}
    want = {name: expected[name] for name in METRICS}
    begin = time.time()
    while change() != want and time.time() - begin < 45: time.sleep(2)
    check(change() == want, f'Prometheus counted exactly what this script did: {want}', change())
    check(prometheus('count(up{job="services"})') == len(SERVICES), f'all {len(SERVICES)} services are scraped')
panels = [p for name in ('overview', 'services', 'booking')
          for p in json.load(open(f'infra/monitoring/grafana/dashboards/{name}.json', encoding='utf8'))['panels'] if p.get('targets')]
check(all(p['datasource']['type'] == 'prometheus' for p in panels), f'all {len(panels)} panels read Prometheus, none uses sample data')

print(f"\n{results['ok']} ok, {results['FAIL']} failed, {results['skip']} skipped in {time.time() - started:.0f}s")
sys.exit(results['FAIL'] > 0)
