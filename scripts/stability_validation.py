"""有界长稳验证：虚构专用排班，运行时长明确记录，不等同医院生产验收。"""
from verification_client import *
import argparse, concurrent.futures, uuid, threading

parser = argparse.ArgumentParser()
parser.add_argument('--seconds', type=int, default=600)
parser.add_argument('--concurrency', type=int, default=10)
args = parser.parse_args()
if not 30 <= args.seconds <= 3600 or not 1 <= args.concurrency <= 30:
    parser.error('seconds须为30～3600，concurrency须为1～30')
admin = Client('admin')
schedule, slot = fixture(admin, '虚构长稳' + uuid.uuid4().hex[:8], args.concurrency)
clients = [Client('patient') for _ in range(args.concurrency)]
profiles = [c.call('/patient/profiles', {'name': '虚构长稳', 'relationship': 'OTHER', 'consent': True})['id'] for c in clients]
barrier = threading.Barrier(args.concurrency + 1)

def worker(index):
    client = clients[index]
    latencies, errors = [], {}
    barrier.wait()
    deadline = time.monotonic() + args.seconds
    while time.monotonic() < deadline:
        started = time.perf_counter()
        try:
            client.call('/schedules/page?page=1&size=20')
            appointment = client.call('/patient/appointments', {
                'slotId': slot['id'], 'patientId': profiles[index], 'requestKey': uuid.uuid4().hex})
            # 使用真实取消事务释放容量；失败保留在最终容量检查中，不掩盖错误。
            client.call('/patient/appointments/' + str(appointment['id']) + '/cancel', {})
        except Exception as error:
            key = str(error.code) if isinstance(error, urllib.error.HTTPError) else type(error).__name__
            errors[key] = errors.get(key, 0) + 1
        latencies.append((time.perf_counter() - started) * 1000)
        time.sleep(.05)
    return latencies, errors

started = time.monotonic()
samples = []
with concurrent.futures.ThreadPoolExecutor(max_workers=args.concurrency) as pool:
    futures = [pool.submit(worker, i) for i in range(args.concurrency)]
    barrier.wait()
    while not all(f.done() for f in futures):
        sample = admin.call('/admin/diagnostics')
        samples.append({key: sample[key] for key in ['poolActive', 'poolTotal', 'poolWaiting', 'database']})
        print(json.dumps({'elapsed_seconds': round(time.monotonic() - started), **samples[-1]}), flush=True)
        time.sleep(10)
    results = [f.result() for f in futures]
values = sorted(value for values, _ in results for value in values)
errors = {}
for _, found in results:
    for key, count in found.items():
        errors[key] = errors.get(key, 0) + count
capacity = sql(f"SELECT reserved||':'||(SELECT count(*) FROM appointment WHERE slot_id={int(slot['id'])} AND status<>'CANCELLED') FROM appointment_slot WHERE id={int(slot['id'])}")
report = {'duration_seconds': round(time.monotonic() - started, 2), 'concurrency': args.concurrency,
          'cycles': len(values), 'errors': errors, 'cycle_p95_ms': round(values[int(len(values)*.95)], 2),
          'capacity_check': capacity, 'diagnostic_samples': samples,
          'scope': '本机有界连续负载；每循环查排班、预约及取消，含50ms思考时间；不等同数小时或医院生产长稳'}
(ROOT / '.local/stability-result.json').write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding='utf-8')
assert not errors, errors
assert capacity == '0:0', capacity
print('PASS: bounded stability validation', flush=True)
