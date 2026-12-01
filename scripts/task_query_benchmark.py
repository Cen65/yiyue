"""已完成任务分页的前后对照；闭环顺序请求，不当作医院容量结论。"""
from verification_client import *
import argparse,time,statistics
parser=argparse.ArgumentParser();parser.add_argument('label',choices=['before','after']);args=parser.parse_args()
client=Client('admin');url='/admin/tasks?kind=NOTIFICATION&page=1'
for _ in range(5):page=client.call(url)
assert page['records'] and all(row['status']=='DONE' for row in page['records'])
time.sleep(2)
commits_before=int(sql("SELECT xact_commit FROM pg_stat_database WHERE datname=current_database()"))
values=[]
for _ in range(100):
 start=time.perf_counter();result=client.call(url);values.append((time.perf_counter()-start)*1000)
 assert result['total']==page['total'] and result['records']==page['records']
time.sleep(2)
commits_after=int(sql("SELECT xact_commit FROM pg_stat_database WHERE datname=current_database()"))
values.sort();report={'label':args.label,'requests':100,'records_per_page':len(page['records']),'p50_ms':round(values[50],2),'p95_ms':round(values[95],2),'database_transaction_delta':commits_after-commits_before,'audit_rows':int(sql('SELECT count(*) FROM audit_event')),'scope':'本地顺序请求；事务差值含后台及采样连接，不等于精确SQL条数'}
(ROOT/f'.local/task-query-{args.label}.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8')
print(json.dumps(report,ensure_ascii=False))
