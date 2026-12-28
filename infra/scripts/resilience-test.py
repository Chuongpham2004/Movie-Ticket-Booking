"""Breaks the local Compose system in the middle of bookings and checks that the saga recovers.

Run infra/scripts/e2e-test.sh first so that a showtime is on sale, then:
    python infra/scripts/resilience-test.py
It stops containers and edits data, so never run it against production.
"""
import json, subprocess, sys, time, urllib.error, urllib.request, uuid

sys.stdout.reconfigure(encoding='utf8')
failed = False
B='http://localhost:8080/api/v1'
env=dict(l.strip().split('=',1) for l in open('infra/compose/.env') if '=' in l and not l.startswith('#'))
def dc(*a): return subprocess.run(['docker','compose','-f','infra/compose/compose.yaml',*a],capture_output=True,text=True,encoding='utf8').stdout.strip()
def sql(db,q): return dc('exec','-T','postgres','psql','-U','postgres','-d',db,'-Atc',q)
def call(m,p,body=None,token=None,key=None):
    r=urllib.request.Request(B+p,method=m,data=None if body is None else json.dumps(body).encode())
    if body is not None: r.add_header('Content-Type','application/json')
    if token: r.add_header('Authorization','Bearer '+token)
    if key: r.add_header('Idempotency-Key',key)
    try:
        with urllib.request.urlopen(r,timeout=20) as x: return x.status,json.load(x)
    except urllib.error.HTTPError as e:
        t=e.read()
        try: return e.code,json.loads(t)
        except ValueError: return e.code,None
def wait(f,what,s=90):
    global failed
    t=time.time()
    while time.time()-t<s:
        try:
            if f(): print(f'   ok   {what} ({time.time()-t:.0f}s)'); return
        except Exception: pass
        time.sleep(.5)
    failed = True
    print('   FAIL',what)
u=f'chaos-{uuid.uuid4().hex[:8]}@example.com'
call('POST','/auth/register',{'email':u,'password':'chaos-password','fullName':'Chaos'})
T=call('POST','/auth/login',{'email':u,'password':'chaos-password'})[1]['accessToken']
show=sql('booking',"select t.showtime_id from showtime_seat t join showtime s on s.id=t.showtime_id where s.starts_at>now()+interval '1 hour' and not s.cancelled group by 1 order by count(*) filter (where t.status='AVAILABLE') desc limit 1")
assert show,'no showtime on sale: run infra/scripts/e2e-test.sh first'
free=lambda:[s['seatId'] for s in call('GET',f'/showtimes/{show}/seats')[1] if s['available']]
def hold():
    c,b=call('POST','/bookings',{'showtimeId':show,'seatIds':[free()[0]]},T,uuid.uuid4().hex); assert c==201,(c,b); return b['id']
status=lambda i:call('GET','/bookings/'+i,token=T)[1]['status']
pay=lambda i:call('POST',f'/payments/{i}/confirm',{'outcome':'SUCCESS'},T)
print('1. booking-service is killed while a payment is being made')
b=hold(); wait(lambda:call('GET',f'/payments/{b}',token=T)[0]==200,'payment created')
dc('kill','booking-service'); print('   pay ->',pay(b)[0]); dc('up','-d','booking-service'); wait(lambda:status(b)=='CONFIRMED','booking confirmed after restart')
print('2. RabbitMQ is stopped when seats are held')
dc('stop','rabbitmq'); b=hold(); print('   held while the broker is down'); dc('start','rabbitmq')
wait(lambda:call('GET',f'/payments/{b}',token=T)[0]==200,'payment created after the broker returns',150); pay(b); wait(lambda:status(b)=='CONFIRMED','booking confirmed')
print('3. payment-service is down when seats are held')
dc('stop','payment-service'); b=hold(); dc('start','payment-service'); wait(lambda:pay(b)[0]==200,'paid after restart'); wait(lambda:status(b)=='CONFIRMED','booking confirmed')
print('4. payment arrives after the hold expired')
b=hold(); wait(lambda:call('GET',f'/payments/{b}',token=T)[0]==200,'payment created')
dc('stop','booking-service'); pay(b); dc('stop','rabbitmq')
sql('booking',f"update booking set expires_at=now() where id='{b}'")
dc('start','booking-service'); wait(lambda:status(b)=='EXPIRED','seat released'); dc('start','rabbitmq')
wait(lambda:sql('booking',f"select saga_state from booking where id='{b}'")=='COMPENSATED','money refunded',150); print('   payment:',sql('payment',f"select status from payment where booking_id='{b}'"))
print('5. mail server is down')
dc('stop','mailpit'); b=hold(); wait(lambda:pay(b)[0]==200,'paid'); wait(lambda:status(b)=='CONFIRMED','confirmed without email')
wait(lambda:int(sql('notification',f"select attempts from notification where booking_id='{b}'"))>0,'first email attempt failed'); dc('start','mailpit')
wait(lambda:sql('notification',f"select status from notification where booking_id='{b}'")=='SENT','email sent later',60)
print('6. afterwards')
wait(lambda:sql('booking',"select count(*) from showtime_seat s join booking b on b.id=s.booking_id where (s.status='BOOKED')<>(b.status='CONFIRMED')")=='0','every seat matches its booking',5)
wait(lambda:all(l.split()[-1]=='0' for l in dc('exec','-T','rabbitmq','rabbitmqctl','-q','list_queues','name','messages').splitlines() if '.dlq' in l),'dead-letter queues are empty',5)
wait(lambda:all(sql(d,'select count(*) from outbox_event where published_at is null')=='0' for d in('schedule','booking','payment')),'every event was published')
sys.exit(failed)
