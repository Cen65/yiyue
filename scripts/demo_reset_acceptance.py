"""验收独立acceptance实例的无删除重置；不操作默认实例。先按文档启动acceptance。"""
from verification_client import *
import uuid, re
import verification_client
verification_client.BASE = 'http://127.0.0.1:18081'
old_session = Client('patient')

marker = ROOT / '.local/acceptance/database.txt'
old_database = marker.read_text().strip()
assert re.fullmatch(r'yiyue_demo_[a-f0-9]{32}', old_database), '只允许独立演示库'
os.environ['YIYUE_VERIFY_PG_PORT'] = '55435'
os.environ['YIYUE_VERIFY_DB'] = old_database
before = sql('SELECT count(*) FROM appointment')

def control(script, *arguments):
    # 固定脚本和参数，不拼接shell；项目凭证始终由本地.env读取。
    subprocess.run(['pwsh', '-NoProfile', '-File', str(ROOT / 'scripts' / script),
                    '-InstanceName', 'acceptance', *arguments], check=True)

control('Stop-Local.ps1')
control('Start-Local.ps1', '-FreshDemo', '-ProductionWeb', '-PostgresPort', '55435',
        '-RedisPort', '56380', '-ServerPort', '18081', '-WebPort', '15174')
new_database = marker.read_text().strip()
assert new_database != old_database
assert sql('SELECT count(*) FROM appointment') == before, '旧库数据发生变化'
os.environ['YIYUE_VERIFY_DB'] = new_database
assert sql('SELECT count(*) FROM appointment') == '0'
assert sql('SELECT count(*) FROM tenant') == '2'
assert int(sql('SELECT count(*) FROM clinic_schedule')) > 0
try:
    old_session.call('/auth/me')
    raise AssertionError('重置前会话仍能访问新库')
except urllib.error.HTTPError as error:
    assert error.code == 401, error.code
patient = Client('patient')
schedules = patient.call('/schedules/page?page=1&size=20')['records']
slots = patient.call('/slots?scheduleId=' + str(schedules[0]['id']))
appointment = patient.call('/patient/appointments', {'slotId': slots[0]['id'], 'requestKey': uuid.uuid4().hex})
patient.call('/patient/appointments/' + str(appointment['id']) + '/cancel', {})
assert sql('SELECT sum(reserved) FROM appointment_slot') == '0'
report = {'fresh_database': True, 'old_database_preserved': True, 'seeded_tenants': 2,
          'old_session_rejected': True,
          'booking_cancel_passed': True, 'scope': '独立acceptance实例；不删除历史库，非Docker验收'}
(ROOT / '.local/demo-reset-result.json').write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding='utf-8')
print('PASS: isolated demo reset', flush=True)
