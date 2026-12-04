"""在服务器本机以既有部署凭证只读检查业务工作台，不输出凭证。"""
import json
import pathlib
import urllib.request


def check():
    """读取受保护环境、验证鉴权工作台和迁移版本后的主要列表。"""
    environment = {}
    for line in pathlib.Path('/etc/water-demo/api.env').read_text().splitlines():
        if '=' in line:
            key, value = line.split('=', 1)
            environment[key] = value
    request = urllib.request.Request('http://127.0.0.1:8081/api/ops/workspace',
        headers={'Authorization': 'Bearer ' + environment['WATER_WRITE_TOKEN']})
    with urllib.request.urlopen(request, timeout=20) as response:
        data = json.load(response)
    assert data['actor']['role'] == 'admin'
    assert len(data['rules']) >= 108 and len(data['model']) >= 6
    assert len(data['layer']) >= 3 and len(data['station']) >= 6
    print('PASS authenticated workspace, persisted rules, SCADA stations, GIS layers and models')


if __name__ == '__main__':
    check()
