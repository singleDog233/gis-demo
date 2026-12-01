# 腾讯云部署记录

部署日期：2026-12-01（北京时间）。服务器 `124.220.180.150`，SSH 账号 `ubuntu`。密钥、公钥认证已实际验证；私钥仅留在本机，不包含在发布包中。

## 当前部署

| 项目 | 值 |
| --- | --- |
| 操作系统 | Ubuntu 24.04.4 LTS |
| Web 服务 | 复用现有 Caddy 2.11.7，监听 TCP 8080 |
| 发布目录 | /opt/water-demo/releases/20261201T101207Z |
| 当前发布链接 | /opt/water-demo/current |
| Caddy 配置 | /etc/caddy/Caddyfile |
| 数据库 | PostgreSQL 16.15 / PostGIS 3.4.2 |
| 数据库名称 | water_demo |
| 数据库所有者 | water_owner，NOLOGIN，非超级用户 |
| 只读连接账号 | water_reader，非超级用户，无更新和刷新权限 |
| 数据库监听 | localhost:5432，未开放公网 |
| 只读连接配置 | /etc/water-demo/database.env，root 所有，权限 0600 |
| 初始数据库备份 | /var/backups/water-demo/water_demo_initial.dump，权限 0600 |
| 原 Caddy 配置备份 | /var/backups/water-demo/Caddyfile.时间戳 |

数据库密码为服务器生成的随机值，不写入项目或部署包。应用由 Caddy 持续运行，PostgreSQL 和 Caddy 已启用开机启动。

此阶段继续使用静态前端，告警操作仍保存在各浏览器 localStorage；数据库已实际部署并初始化，前端尚未通过业务 API 连接数据库。没有新增真实 IoT、SCADA 或 GeoServer 服务。已配置浏览器端天地图 Key，默认加载矢量底图及中文注记，可切换影像，失败仍回退离线。

本次仅发布新前端与配套文件，未重跑数据库初始化或种子导入。上一发布 `/opt/water-demo/releases/20261201T173236` 保留，以便回滚。

## 已初始化并核验的数据

- 6 个供水分区、36 个监测点、36 条设备映射、30 条管线。
- 6 条示例告警、10,368 条原始消息和 10,368 条压力明细。
- 898 条小时汇总。
- 演示快照 `2026-12-01T02:42:00Z`，北京时间 10:42。
- 快照状态：正常 31、低压 2、高压 1、缺测 2。
- 自定义地方投影 SRID 990001，以及测点、管线、分区的地方坐标转换视图。

已在真实 PostgreSQL 执行 `deploy/verify.sql`。只读账号查询成功，确认 SELECT 有权限，UPDATE 和 `refresh_warehouse` 无权限，默认只读事务开启。

数据库备份已恢复到独立的临时验证库，重新执行完整数据核验通过；验证后已删除该临时库，业务库保留。

## 访问核验

已将 Web 监听端口从 80 改为 8080，访问入口为 `http://124.220.180.150:8080/`。服务器内部 `http://127.0.0.1:8080/` 返回 HTTP 200，`http://127.0.0.1:8080/healthz` 返回 `ok`。确认 Caddy 监听全部地址的 8080，已停止监听 80；Caddy 和 PostgreSQL 服务正常。此配置通过 IP 和 HTTP 访问，无需在 Caddy 中配置域名。

2026-12-01 初次切换后公网连接曾超时；本次发布时重新核验，公网 `/healthz` 返回 HTTP 200 和 `ok`，浏览器已通过公网地址加载生产构建，天地图矢量、影像和中文注记均成功显示，浏览器错误日志为空。主机未启用 UFW，PostgreSQL 仍仅监听 localhost:5432。云端防火墙由用户配置，本次未修改其规则。

尚未配置 HTTPS。此前指向服务器 80 端口的 SSH 临时转发已不适用；需要临时预览时，应将转发目标改为服务器 `127.0.0.1:8080`。

## 运维命令

在服务器通过 SSH 执行：

~~~bash
sudo systemctl status caddy postgresql@16-main
curl --fail http://127.0.0.1:8080/healthz
sudo -u postgres psql -d water_demo -f /opt/water-demo/current/deploy/verify.sql
sudo -u postgres psql -d water_demo -c "SELECT * FROM water_ads.dashboard('2026-12-01T02:42:00Z');"
sudo journalctl -u caddy -n 50 --no-pager
~~~

使用 `water_reader` 时，在服务器的 root shell 中加载 `/etc/water-demo/database.env` 并导出环境变量，再运行 psql。不要将配置文件复制到 Web 根目录或发送到浏览器。

本次初始备份的内容清单可通过 `sudo pg_restore --list /var/backups/water-demo/water_demo_initial.dump` 查看。恢复备份必须先选定新的目标库；不要直接覆盖当前演示库。

## 后续发布

本地构建 `npm.cmd run build`，将 `dist/`、`database/` 和 `deploy/` 上传到新的 `/opt/water-demo/releases/版本号/`，然后运行：

~~~bash
sudo bash /opt/water-demo/releases/版本号/deploy/apply-ubuntu.sh
~~~

脚本适用于本次已确认的 Ubuntu/Caddy 环境，安装 PostgreSQL/PostGIS、备份已有演示库、执行可重复的 schema/种子/汇总/投影脚本、核验数据，再切换静态发布链接和重新加载 Caddy。Caddy 配置会备份；重载失败会还原配置和已有发布链接。数据库每步事务执行，失败立即停止；不会自动回滚已完成的数据迁移。此脚本只用于该演示部署，生产数据接入后不要继续导入演示种子。
