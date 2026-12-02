import argparse
import json
import pathlib
import subprocess
import urllib.request
import urllib.error
import uuid

# API 集成检查参数；默认只读，显式 --write 才创建并清理独立测试告警。
parser = argparse.ArgumentParser()
parser.add_argument('--base', default='http://127.0.0.1:8081')
parser.add_argument('--write', action='store_true')
args = parser.parse_args()

# 调用 API 并保留 HTTP 状态码，便于验证成功和预期失败响应。
def request(path, method='GET', body=None, token=None):
    headers = {'Accept': 'application/json'}
    if body is not None:
        headers['Content-Type'] = 'application/json'
    if token:
        headers['Authorization'] = 'Bearer ' + token
    req = urllib.request.Request(args.base + '/api' + path, data=None if body is None else json.dumps(body).encode(), headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=15) as response:
            return response.status, json.load(response)
    except urllib.error.HTTPError as error:
        return error.code, json.load(error)

# 以本机 PostgreSQL 管理员执行集成断言和测试记录清理，SQL 错误立即终止。
def sql(statement):
    result = subprocess.run(['sudo', '-u', 'postgres', 'psql', '-v', 'ON_ERROR_STOP=1', '-At', '-d', 'water_demo'], input=statement, capture_output=True, text=True, check=True)
    return result.stdout.strip()

assert request('/health') == (200, {'status': 'ok'})
status, data = request('/bootstrap')
assert status == 200, data
assert data['meta']['source'] == 'postgresql'
assert data['meta']['mode'] == 'demo'
assert data['meta']['asOf'].startswith('2026-12-01T02:42:00')
assert len(data['points']) == 36 and len(data['zones']) == 6 and len(data['pipes']) == 30
assert all(121.38 <= point['longitude'] <= 121.90 and 29.64 <= point['latitude'] <= 30.00 for point in data['points'])
counts = {name: sum(point['status'] == name for point in data['points']) for name in ['normal', 'low', 'high', 'offline']}
assert counts == {'normal': 31, 'low': 2, 'high': 1, 'offline': 2}, counts
assert all(pipe['geometry']['type'] == 'LineString' for pipe in data['pipes'])
assert sum(zone['total'] for zone in data['dashboard']) == 36
for path in ['/meta', '/dashboard', '/zones', '/points', '/network', '/alarms']:
    assert request(path)[0] == 200, path
for point_id, hours, expected in [('P013', 24, 289), ('P006', 1, 13), ('P001', 168, 2017)]:
    status, history = request('/points/' + point_id + '/history?hours=' + str(hours))
    assert status == 200 and len(history['samples']) == expected, history
    if point_id == 'P006':
        assert all(value is None for _, value in history['samples'])
    if point_id == 'P013':
        assert history['samples'][-1][1] == 0.142
assert request('/points/P001/history?hours=169')[0] == 400
assert request('/points/not-found/history')[0] == 404
body = {'workflow': 'acknowledged', 'owner': 'test', 'note': '', 'version': 0}
assert request('/alarms/AL-20261201-001/workflow', 'PATCH', body)[0] == 401
assert request('/alarms/AL-20261201-001/workflow', 'PATCH', body, 'wrong')[0] == 401
print('PASS database API, snapshot/status counts, geometries, pressure history/gaps, ranges and unauthenticated write denial')

if args.write:
    values = dict(line.split('=', 1) for line in pathlib.Path('/etc/water-demo/api.env').read_text().splitlines() if '=' in line)
    token = values['WATER_WRITE_TOKEN']
    test_id = 'API-VERIFY-' + uuid.uuid4().hex
    sql("INSERT INTO water_ops.alarm_event(alarm_id,point_id,alarm_type,severity,signal_state,workflow,started_at,rule_snapshot) VALUES('" + test_id + "','P001','low','warning','active','pending','2026-12-01T02:00:00Z','{}');")
    path = '/alarms/' + test_id + '/workflow'
    try:
        def update(workflow, version, owner='测试操作员', note='集成校验'):
            return request(path, 'PATCH', {'workflow': workflow, 'version': version, 'owner': owner, 'note': note}, token)
        assert update('closed', 0)[0] == 409
        assert update('processing', 0)[0] == 409
        status, changed = update('acknowledged', 0)
        assert status == 200 and changed['version'] == 1, changed
        assert update('acknowledged', 0)[0] == 409
        assert update('processing', 1, owner=' ')[0] == 400
        assert update('processing', 1)[0] == 200
        assert update('closed', 2)[0] == 409
        sql("UPDATE water_ops.alarm_event SET signal_state='recovered' WHERE alarm_id='" + test_id + "';")
        assert update('closed', 2, note=' ')[0] == 400
        status, changed = update('closed', 2)
        assert status == 200 and changed['version'] == 3, changed
        assert update('processing', 3)[0] == 409
        assert sql("SELECT workflow||':'||version FROM water_ops.alarm_event WHERE alarm_id='" + test_id + "';") == 'closed:3'
        assert sql("SELECT count(*) FROM water_ops.alarm_action WHERE alarm_id='" + test_id + "';") == '3'
        assert sql("SELECT has_column_privilege('water_api','water_ops.alarm_event','workflow','UPDATE') AND NOT has_column_privilege('water_api','water_ops.alarm_event','signal_state','UPDATE') AND NOT has_table_privilege('water_api','water_ops.alarm_event','DELETE') AND NOT has_function_privilege('water_api','water_ops.refresh_warehouse(timestamptz)','EXECUTE');") == 't'
        print('PASS persisted alarm workflow, optimistic locking, recovery/owner/note validation, three audit records and restricted DB privileges')
    finally:
        sql("DELETE FROM water_ops.alarm_action WHERE alarm_id='" + test_id + "'; DELETE FROM water_ops.alarm_event WHERE alarm_id='" + test_id + "';")
        print('Removed only the integration test alarm and its audit records')
