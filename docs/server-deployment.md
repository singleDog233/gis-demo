# 腾讯云部署记录

最新发布（2026-12-04）：工作台版本 20261204-modules-01 已部署，前端 current 与后端 api-current 指向该版本。公网入口仍为 HTTP 8080，API 仅回环 8081。仅追加 database/06_modules.sql，初始化 108 条规则、36 个设备、6 个 SCADA 站点/标签、3 个本地图层和6个树状模型；没有重播种子、重置处置记录或创建默认密码。首次用已有操作凭证创建管理员。

升级前备份：/var/backups/water-demo/water_demo_before_20261204-modules-01.dump；前一版本：/opt/water-demo/releases/20261202-api-02。升级脚本为 deploy/upgrade-modules.sh，带失败回退。后续业务升级沿用增量迁移，切勿再以早期 apply-ubuntu.sh 重播演示数据。

验收：原 API 只读检查、鉴权工作台与六组初始化模型检查、公网新导航/登录入口/匿名访问 401 均通过。完整写操作、六模型实算、会话分区与重启验证在独立测试库完成。工作台使用及现场联调边界见 [api-operations.md](api-operations.md)。

首次部署：2026-12-01；宁波区域更新：2026-12-02（北京时间）。服务器 `124.220.180.150`，SSH 账号 `ubuntu`。密钥、公钥认证已实际验证；私钥仅留在本机，不包含在发布包中。

## 当前部署

| 项目 | 值 |
| --- | --- |
| 操作系统 | Ubuntu 24.04.4 LTS |
| Web 服务 | 复用现有 Caddy 2.11.7，监听 TCP 8080 |
| 发布目录 | /opt/water-demo/releases/20261202-api-02 |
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

前端通过 Spring Boot 3.5.16 + MyBatis Plus 3.5.18 读取 PostgreSQL / PostGIS，测点、管线、压力曲线和告警均由 API 提供，告警处置写入数据库并审计。后端服务 water-api 使用 JDK 21，监听 127.0.0.1:8081，Caddy 将 /api/* 同源转发，外部入口仍为 8080。没有新增真实 IoT、SCADA 或 GeoServer 服务。默认加载本服务器保存的宁波固定离线矢量底图，不设置自动更新。已配置的天地图 Key 保留，用户可主动切换在线矢量或影像；在线失败回退本地底图。

2026-12-02 更新为宁波市域演示：海曙、江北、鄞州、镇海、北仑、奉化六片区，36 个虚构测点、30 条区内管线。同步更新数据库的分区、点位和管线种子几何；已有压力历史和告警处置保留。执行迁移前备份演示库，新增内部 SRID 990002，保留旧 990001 定义并重建地方坐标视图。上一发布 `/opt/water-demo/releases/20261201T101207Z` 保留。前端版本回滚时，如需数据库同步回滚，应恢复本次迁移前备份。

## Spring Boot API 发布（2026-12-02）

最终发布目录 /opt/water-demo/releases/20261202-api-02（首个 API 版本为 20261202-api-01）。通过 api-current 指向该发布的 backend 目录，systemd 服务 water-api 启用开机启动，堆内存上限 384 MB，数据库连接池上限 5。首次启动前执行 database/05_api.sql，增量添加告警版本号、更新时间及审计表，不重新播种压力或告警。

数据库账号 water_api 仅允许查询必要业务表、更新告警 workflow/owner/note/version、插入审计记录；没有设备配置修改、告警删除和数仓刷新权限。原 water_reader 保留。后端环境变量位于 /etc/water-demo/api.env，root 所有、权限 0600，凭证不包含在代码、前端构建或发布包中。

管理员可通过 SSH 在服务器读取 WATER_WRITE_TOKEN，并在告警详情的“操作凭证”输入框使用；页面内存保存，刷新后清除。共享演示凭证的审计身份为 demo-operator，尚无独立账号体系。现有 HTTP 演示入口保留；写操作应通过可信网络或 SSH 隧道，正式使用需要 HTTPS。

默认 WATER_MODE=demo，查询快照 2026-12-01T02:42:00Z；WATER_MODE=live 按当前时间判断压力新鲜度。环境变量修改后运行 systemctl restart water-api，再刷新页面；切换不会自动模拟或采集 IoT 数据。

部署前数据库备份 /var/backups/water-demo/water_demo_before_20261202-api-01.dump；Caddy 配置备份 /var/backups/water-demo/Caddyfile.20261202-api-01。前端可将 current 切回 20261202-offline-01 并恢复该 Caddy 备份；数据库增量字段可保留。后端独立通过 api-current 选择版本后重启 water-api。不要因前端回退恢复整库覆盖已保存的处置记录。

接口、运行配置和联调方式见 backend/README.md。刷新数据会重读服务器并保留已保存告警；前端不再读取业务 fixture.json，不再用 localStorage 保存告警，也不再生成压力曲线。

## 历史初始化记录

固定离线地图发布 20261202-offline-01：前端、地图静态文件和 Caddy 缓存策略调整，不执行数据库迁移。地图为一次性获取的 OSM 道路、水系、海岸线和地名快照，20,163 个要素，原始 GeoJSON 约 5.36 MB，覆盖所有演示测点。默认不请求天地图，手动选择在线图层时才请求。未新增 cron、systemd timer 或应用自动更新任务。保留上一发布 20261202-tianditu-fix-01 和发布前 Caddy 配置备份。

- 6 个供水分区、36 个监测点、36 条设备映射、30 条管线。
- 6 条示例告警、10,368 条原始消息和 10,368 条压力明细。
- 898 条小时汇总。
- 演示快照 `2026-12-01T02:42:00Z`，北京时间 10:42。
- 快照状态：正常 31、低压 2、高压 1、缺测 2。
- 自定义地方投影 SRID 990002，以及测点、管线、分区的地方坐标转换视图。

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

## 天地图加载恢复修复（2026-12-02）

发布 `/opt/water-demo/releases/20261202-tianditu-fix-01`，保留上一版本 `20261202-ningbo-01`。本次只更新前端与说明，没有执行数据库初始化或修改历史数据。

修正单张瓦片出错就永久切换整图离线的处理，失败瓦片最多尝试两个备用节点；底图与注记分开判断可用性，初次超时为 30 秒，晚到的成功瓦片可恢复显示。旧版会话 Key 不再覆盖系统默认值，新增恢复默认 Key 和直接重试入口。

生产构建与地图回归校验通过。公网浏览器已验证默认矢量、影像、错误测试 Key 超时回退、恢复系统默认 Key 及刷新后的管网/测点叠加，恢复后错误日志为空。用户端发生故障的具体网络或授权响应尚未取得，本次验证确认的是前端失败处理和配置恢复链路。
