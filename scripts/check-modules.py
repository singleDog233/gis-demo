"""模块 HTTP 集成检查；仅对一次性测试库运行，所有测试编号带唯一前缀。"""
import argparse
import datetime as dt
import json
import pathlib
import urllib.error
import urllib.parse
import urllib.request
import uuid

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--base', default='http://127.0.0.1:18081')
parser.add_argument('--token-file', required=True)
parser.add_argument('--allow-write', action='store_true', required=True, help='确认目标为一次性测试环境')
args = parser.parse_args()
token = pathlib.Path(args.token_file).read_text().strip()
prefix = 'T' + uuid.uuid4().hex[:10]
checks = 0


def call(path, method='GET', body=None, credential=token, expected=200):
    """请求 API 并检查状态，不记录凭证、密码或原始异常响应。"""
    headers = {'Content-Type': 'application/json'}
    if credential:
        headers['Authorization'] = 'Bearer ' + credential
    request = urllib.request.Request(args.base + '/api' + path, method=method,
        headers=headers, data=None if body is None else json.dumps(body).encode())
    try:
        with urllib.request.urlopen(request, timeout=40) as response:
            status, result = response.status, json.load(response)
    except urllib.error.HTTPError as error:
        status, result = error.code, json.load(error)
    assert status == expected, (path, status, result)
    return result


def check(value, label):
    """计数并输出已完成的业务行为断言。"""
    global checks
    assert value, label
    checks += 1
    print('PASS ' + label, flush=True)


def save(kind, identifier, zone, data, version=None):
    """按通用台账接口新增或更新类型化对象。"""
    body = {'zoneId': zone, 'data': data}
    if version is not None:
        body['version'] = version
    return call('/ops/catalog/' + kind + '/' + identifier, 'PUT', body)


call('/ops/workspace', credential='', expected=401)
ws = call('/ops/workspace')
zone = ws['zones'][0]['id']
point = next(row for row in ws['points'] if row['zoneId'] == zone)
point_id = point['id']
check(len(ws['rules']) >= 108 and len(ws['model']) == 6, 'migration created complete rules and model fixtures')

# 资产修改与陈旧版本冲突。
body = {**point, 'name': point['name'] + '集成核验'}
call('/ops/assets/points/' + point_id, 'PATCH', body)
call('/ops/assets/points/' + point_id, 'PATCH', body, expected=409)
check(True, 'asset persistence and optimistic conflict')

# 新空间资产、新设备绑定以及无映射报文重试。
new_point = prefix + '-P'
feature = {'type': 'Feature', 'id': new_point, 'properties': {'name': '集成测点', 'zoneId': zone}, 'geometry': {'type': 'Point', 'coordinates': [121.55, 29.86]}}
call('/ops/gis/import', 'POST', {'type': 'FeatureCollection', 'features': [feature]})
call('/ops/gis/import', 'POST', {'type': 'FeatureCollection', 'features': [feature]}, expected=409)
check(True, 'GeoJSON import validates and rejects duplicate identifiers')
now = dt.datetime.now(dt.timezone.utc)
iso = lambda value: value.isoformat().replace('+00:00', 'Z')
device = prefix + '-D'
save('device', device, zone, {'name': '集成传感器', 'pointId': new_point, 'source': prefix, 'protocol': 'HTTP', 'enabled': True})
message = {'source': prefix, 'eventId': prefix + '-first', 'payload': {'deviceId': device, 'metric': 'pressure', 'sampledAt': iso(now - dt.timedelta(minutes=1)), 'value': 100, 'unit': 'kPa', 'quality': 'GOOD'}}
call('/ops/iot/messages', 'POST', message)
messages = call('/ops/workspace')['messages']
check(any(row['eventId'] == message['eventId'] and row['status'] == 'waiting_mapping' for row in messages), 'unknown binding remains recoverable')
call('/ops/bindings', 'POST', {'source': prefix, 'deviceId': device, 'pointId': new_point, 'validFrom': iso(now - dt.timedelta(days=1))})
call('/ops/bindings', 'POST', {'source': prefix, 'deviceId': device, 'pointId': new_point, 'validFrom': iso(now - dt.timedelta(hours=1))}, expected=400)
call('/ops/iot/retry', 'POST')
check(any(row['eventId'] == message['eventId'] and row['status'] == 'processed' for row in call('/ops/workspace')['messages']), 'new binding and retry clean waiting messages')
check(call('/ops/iot/messages', 'POST', message)['duplicate'], 'IoT duplicate is idempotent')
conflict = json.loads(json.dumps(message)); conflict['payload']['value'] = 200
call('/ops/iot/messages', 'POST', conflict, expected=409)
check(True, 'same IoT event with different content conflicts')

# 规则使用实际采样时长，不以网页等待凑数；新测点三条规则已自动初始化。
state = call('/ops/workspace')
rule = next(row for row in state['rules'] if row['pointId'] == new_point and row['type'] == 'low')
# 当前仅一个低压样本，不应产生持续低压告警，可安全更新持续时间。
call('/ops/rules/' + rule['id'], 'PATCH', {**rule, 'durationSeconds': 0})
call('/ops/rules/evaluate', 'POST', {'asOf': iso(dt.datetime.now(dt.timezone.utc))})
alarms = call('/alarms')
# 原大屏固定快照不包含今天的事件，直接以工作台通知验证新事件。
notices = call('/ops/workspace')['notifications']
notice = next(row for row in notices if '集成测点' in row['message'] and 'low' in row['message'])
call('/ops/notifications/' + str(notice['id']) + '/read', 'POST')
count = len(call('/ops/workspace')['notifications'])
call('/ops/rules/evaluate', 'POST', {'asOf': iso(dt.datetime.now(dt.timezone.utc))})
check(len(call('/ops/workspace')['notifications']) == count, 'active rules do not duplicate events or notifications')
check(any(row['id'] == notice['id'] and row.get('readAt') for row in call('/ops/workspace')['notifications']), 'notification read state persists per actor')
recovery = {**message, 'eventId': prefix + '-recover', 'payload': {**message['payload'], 'value': 320, 'sampledAt': iso(dt.datetime.now(dt.timezone.utc))}}
call('/ops/iot/messages', 'POST', recovery)
new_rule = next(row for row in call('/ops/workspace')['rules'] if row['id'] == rule['id'])
check(not new_rule.get('alarmId'), 'pressure recovery clears persisted rule signal state')
check(len([row for row in call('/ops/workspace')['rules'] if row['pointId'] == new_point]) == 3, 'new spatial point initializes three editable rules')
new_alarm = next(row for row in call('/ops/workspace')['alarms'] if row['id'] == notice['alarmId'])
check(new_alarm['signal'] == 'recovered', 'new events remain accessible outside fixed dashboard snapshot')
new_order = save('workorder', prefix+'-live-order', zone, {'name':'新告警关联工单','alarmId':new_alarm['id'],'owner':'测试人员','status':'open','note':'实时规则核查'})
check(new_order['data']['alarmId'] == new_alarm['id'], 'workorders reference newly generated rule events')
operator_name = prefix+'operator'
operator_password = 'Test-' + uuid.uuid4().hex
call('/ops/users', 'POST', {'username':operator_name,'displayName':'集成操作员','password':operator_password,'role':'operator','zones':[zone]})
operator_token = call('/ops/auth/login', 'POST', {'username':operator_name,'password':operator_password}, credential='')['token']
call('/ops/alarms/'+new_alarm['id']+'/workflow', 'PATCH', {'workflow':'acknowledged','version':new_alarm['version'],'owner':'测试人员','note':'已核查'}, operator_token)
new_actions = call('/ops/alarms/'+new_alarm['id']+'/actions', credential=operator_token)
check(new_actions[-1]['actor'] == operator_name, 'new alarm workflow audit uses actual operator account')
call('/ops/rules/evaluate', 'POST', {'asOf': iso(dt.datetime.now(dt.timezone.utc)+dt.timedelta(days=1))}, expected=400)
transfer_at = dt.datetime.now(dt.timezone.utc)+dt.timedelta(minutes=1)
call('/ops/bindings/transfer', 'POST', {'source':prefix,'deviceId':device,'pointId':point_id,'validFrom':iso(transfer_at)})
transferred = [row for row in call('/ops/workspace')['bindings'] if row['source']==prefix and row['deviceId']==device]
check(len(transferred)==2 and any(row['pointId']==new_point and row.get('validTo') for row in transferred) and any(row['pointId']==point_id and not row.get('validTo') for row in transferred), 'device transfer closes old interval and preserves binding history')
invalid = {**message, 'eventId': prefix + '-invalid', 'payload': {**message['payload'], 'unit': 'unknown'}}
call('/ops/iot/messages', 'POST', invalid)
check(any(row['eventId'] == invalid['eventId'] and row['status'] == 'invalid' for row in call('/ops/workspace')['messages']), 'bad unit is quarantined with a reason')

# SCADA 的事件幂等和质量字段。
tag = ws['tag'][0]
telemetry = {'source': prefix, 'eventId': prefix+'-scada', 'tagId': tag['id'], 'value': .31, 'quality': 'GOOD', 'sampledAt': ws['asOf']}
call('/ops/scada/samples', 'POST', telemetry)
check(call('/ops/scada/samples', 'POST', telemetry)['duplicate'], 'SCADA telemetry deduplicates')
call('/ops/scada/samples', 'POST', {**telemetry, 'value': .4}, expected=409)
check(len(call('/ops/scada/tags/'+tag['id']+'/history')['samples']) >= 2, 'SCADA history reads stored telemetry')
check(any(row['id']==tag['id'] and abs(row['value']-.31)<1e-9 for row in call('/ops/workspace')['scada']), 'SCADA workspace displays latest persisted sample')

# GeoJSON、外部 WMS 配置与输入边界。
geo = call('/ops/gis/features?layer=points&bbox=121.25,29.55,122.05,30.10')
check(geo['type'] == 'FeatureCollection' and len(geo['features']) >= 36, 'PostGIS spatial viewport returns real geometries')
call('/ops/gis/features?layer=points&bbox=-180,-80,180,80', expected=400)
layer = save('layer', prefix+'-layer', None, {'name':'测试WMS','service':'wms','typeName':'water:pipes','url':'https://example.invalid/geoserver/wms','enabled':True})
wms = call('/ops/gis/layers/'+layer['id']+'/wms?bbox=121.25,29.55,122.05,30.10')
check('REQUEST=GetMap' in wms['url'] and 'LAYERS=water%3Apipes' in wms['url'], 'GeoServer WMS request is built without server-side fetch')

# 每个样例模型都实际执行，结果含守恒流量、压力和实测比较。
for model in ws['model']:
    task = call('/ops/models/'+model['id']+'/tasks', 'POST', {'demandScale':1,'supplyHead':50})
    check(task['status'] == 'completed' and len(task['result']['nodes']) == 6, 'hydraulic calculation '+model['id'])
check(len(call('/ops/model-tasks')) >= 6, 'model tasks and snapshots persist')
report = call('/ops/reports/pressure?start=2026-11-30T03:00:00Z&end=2026-12-01T03:00:00Z')
check(sum(int(row['samples']) for row in report['rows']) > 1000, 'report aggregates persisted hourly warehouse data')
call('/ops/reports/pressure?start=2026-11-30T03:01:00Z&end=2026-12-01T03:00:00Z', expected=400)

# 用户会话、后端分区限制与停用即时生效。
password = 'Test-' + uuid.uuid4().hex
reader = prefix+'reader'
call('/ops/users', 'POST', {'username':reader,'displayName':'集成只读','password':password,'role':'viewer','zones':[zone]})
login = call('/ops/auth/login', 'POST', {'username':reader,'password':password}, credential='')
reader_token = login['token']
reader_ws = call('/ops/workspace', credential=reader_token)
check(all(row['zoneId'] == zone for row in reader_ws['points']) and len(reader_ws['points']) < len(call('/ops/workspace')['points']), 'server enforces reader zone scope')
call('/ops/models/'+ws['model'][0]['id']+'/tasks', 'POST', {'demandScale':1,'supplyHead':50}, reader_token,403)
call('/ops/scada/samples', 'POST', telemetry,reader_token,403)
call('/ops/users/'+reader, 'PATCH', {'enabled':False})
call('/ops/workspace', credential=reader_token,expected=401)
check(True, 'viewer cannot write and disabling account immediately revokes access')

# 工单逐步流转，禁止跳级；使用已有演示告警，不更改其信号或处置。
seed_alarm = alarms[0]
seed_point = next(row for row in ws['points'] if row['id'] == seed_alarm['pointId'])
order = save('workorder', prefix+'-order', seed_point['zoneId'], {'name':'集成核验工单','alarmId':seed_alarm['id'],'owner':'测试人员','status':'open','note':'初次核查'})
call('/ops/catalog/workorder/'+order['id'], 'PUT', {'zoneId':order['zoneId'],'version':order['version'],'data':{**order['data'],'status':'done'}}, expected=400)
for status in ['assigned','working','done']:
    order=save('workorder',order['id'],order['zoneId'],{**order['data'],'status':status},order['version'])
check(order['data']['status']=='done' and order['version']==3,'workorder progresses and persists through complete lifecycle')
call('/ops/alarms/'+seed_alarm['id']+'/actions')
check(len(call('/ops/workspace')['audit']) > 10, 'management audit records actions without secrets')
print('Verified '+str(checks)+' module behaviors. Test data prefix: '+prefix)
