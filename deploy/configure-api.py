import os
import pathlib
import secrets
import subprocess

# API 环境文件路径；已有文件时拒绝覆盖，以保留现有数据库和操作凭证。
path = pathlib.Path('/etc/water-demo/api.env')
if path.exists():
    raise SystemExit('API credentials already exist; preserve them and use the documented upgrade procedure')
# 独立数据库账号的随机密码，只写受保护配置，不输出日志。
password = secrets.token_hex(32)
# 告警写入使用的随机共享凭证，独立于数据库密码。
token = secrets.token_urlsafe(36)
subprocess.run(['sudo', '-u', 'postgres', 'psql', '-v', 'ON_ERROR_STOP=1', '-d', 'water_demo'], input="ALTER ROLE water_api PASSWORD '" + password + "';", text=True, check=True, stdout=subprocess.DEVNULL)
# systemd 环境文件内容，数据库只连接本机，默认使用固定演示时刻。
text = '\n'.join([
    'WATER_DB_URL=jdbc:postgresql://127.0.0.1:5432/water_demo',
    'WATER_DB_USER=water_api',
    'WATER_DB_PASSWORD=' + password,
    'WATER_WRITE_TOKEN=' + token,
    'WATER_MODE=demo',
    'WATER_DEMO_AS_OF=2026-12-01T02:42:00Z',
    'WATER_BIND=127.0.0.1',
    'WATER_PORT=8081',
]) + '\n'
path.parent.mkdir(mode=0o750, parents=True, exist_ok=True)
# 排他创建并使用 0600 权限，防止覆盖现有文件或让其他用户读取。
fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
with os.fdopen(fd, 'w') as output:
    output.write(text)
print('Created protected API credentials; values are not printed.')
