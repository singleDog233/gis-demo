# PostgreSQL / PostGIS 数仓初始化

业务工作台需要在基础建库、种子（可选）、地方投影（可选）及 05_api.sql 之后，以管理员执行 06_modules.sql。已有库只追加 06，不必重跑种子。06 包含账号会话、类型台账、预警规则与状态、SCADA 采样、模型任务、通知与审计，以及受限 water_api 授权；重复执行不清空账号或业务记录。初始化三条本地图层、六组 SCADA 与六个树状模型，每个现有测点三条规则。无默认账号或密码。接口说明见 [工作台 API](../docs/api-operations.md)。

2026-12-02 已增加 Spring Boot / MyBatis Plus 业务 API。已有数据库执行 05_api.sql 增量迁移，增加告警版本及操作审计，创建 water_api 受限角色；不需要重新执行种子。API 运行与凭证配置见 backend/README.md。通用初始化脚本不会自动执行涉及账号权限的 05_api.sql，请由管理员单独执行。

## 适用范围

准备城市供水监测的数据模型和可运行清洗汇总脚本，不依赖前端 Demo。按 PostgreSQL 16+、PostGIS 3.x 设计；已通过嵌入式 PostgreSQL / PostGIS 验证，并于 2026-12-01 在腾讯云 PostgreSQL 16.15 / PostGIS 3.4.2 完成真实部署、初始化及备份恢复核验。详情见 `docs/server-deployment.md`。

脚本提供一次性初始化和可手动/定时调用的批次刷新。它不包含数据库服务安装、账号管理、实时 IoT 采集、自动调度器、生产告警引擎或设备控制。

## 分层

| Schema | 职责 |
| --- | --- |
| water_ref | 分区、测点、设备有效期绑定、管段空间数据 |
| water_ods | IoT 原始 JSON、来源事件幂等键、处理状态、失败原因 |
| water_dwd | 单位标准化压力明细、质量、采样/接收时间、原值 |
| water_dws | 按测点与归属分区的小时 min/max/avg 和样本计数 |
| water_ads | 当前状态、大屏分区指标、参数化快照查询和当前视图 |
| water_ops | 告警事件、刷新记录、schema 版本、清洗函数 |

## 前置条件

- 已有 PostgreSQL 服务，服务端已经安装 PostGIS 扩展包。
- 本机有 psql 且在 PATH 中；用于初始化的数据库账号具备创建 schema、表、函数和安装 PostGIS 扩展所需权限。
- 仅使用 -CreateDatabase 时需要创建数据库权限；默认在已有数据库中初始化。
- 使用专用数据库，例如 water_demo。种子含 P001 等短编号，不能导入已有实际点位数据库。
- 密码使用 PostgreSQL 的 pgpass.conf 或 PGPASSFILE，脚本不接收密码参数，也不把密码写入命令日志。

Windows 默认凭据文件为 %APPDATA%\postgresql\pgpass.conf，格式参照 psql/libpq 官方说明：主机:端口:数据库:用户名:密码。按实际范围配置；需要创建库时，连接 postgres 库也应有凭据。

## 初始化命令

在项目根目录执行，账号、地址请替换成实际值：

~~~powershell
.\scripts\Initialize-WaterWarehouse.ps1 -DatabaseName water_demo -UserName postgres -CreateDatabase -SeedDemo
~~~

只有已有数据库、不导入任何演示点位：

~~~powershell
.\scripts\Initialize-WaterWarehouse.ps1 -DatabaseName water_management -HostName localhost -Port 5432 -UserName water_admin
~~~

SeedDemo 默认以 2026-12-01T02:42:00Z（北京时间 10:42）刷新，否则默认使用当前 UTC。显式指定回放时间：

~~~powershell
.\scripts\Initialize-WaterWarehouse.ps1 -DatabaseName water_demo -UserName postgres -AsOf '2026-12-01T02:42:00Z'
~~~

脚本不删除数据库和 schema；schema、种子可重复执行。宁波演示种子按主键更新六个演示分区、36 个测点及 30 条管线的名称、归属和空间几何，原始消息、压力历史和已有告警处置保持不变；旧版默认告警说明中的“中心区”按精确匹配更新为“北仑演示区”。重复运行不是迁移工具：以后结构变化需新增版本迁移，不能依赖 IF NOT EXISTS 修改旧表。

建库单独执行；建表、种子和刷新各自使用事务。失败时当前步骤回滚，前面成功步骤保留，可以修复后重跑。失败退出会抛出 PowerShell 异常，不能仅凭输出最后一行判断成功。

## 手动 psql

~~~powershell
psql -X --no-password -h localhost -U postgres -d water_demo -v ON_ERROR_STOP=1 --single-transaction -f database/01_schema.sql
psql -X --no-password -h localhost -U postgres -d water_demo -v ON_ERROR_STOP=1 --single-transaction -f database/02_seed_demo.sql
psql -X --no-password -h localhost -U postgres -d water_demo -v ON_ERROR_STOP=1 --single-transaction -v as_of=2026-12-01T02:42:00Z -f database/03_refresh.sql
~~~

00_create_database.sql 使用 psql 的变量和反斜线命令，仅能通过 psql 执行。01/02 为普通 SQL，可由数据库客户端执行。03 需要 psql as_of 变量；普通客户端可以直接调用下文函数。

## IoT 原始接收示例

约定每个事件是一条单指标样本，来源内 event_id 稳定唯一。多指标批次须由适配器拆成不同样本 ID。source 与 event_id 为独立列，以它们作为幂等边界。

~~~sql
INSERT INTO water_ods.iot_message(source,event_id,received_at,payload)
VALUES (
    'existing-iot',
    'stable-pressure-event-0001',
    now(),
    '{"deviceId":"PRS-0001","metric":"pressure","sampledAt":"2026-12-01T10:42:00+08:00","value":320,"unit":"kPa","quality":"GOOD"}'::jsonb
)
ON CONFLICT(source,event_id) DO NOTHING;
~~~

接入前在 water_ref.device_binding 配置相同 source、device_id 和对应有效期。已处理的同 ID 消息保持不变；若同 ID 不同 payload，需要接入适配器单独记录冲突，当前脚本不提供消息修订 API。

sampledAt 必须含 Z 或明确时区偏移；单位支持 MPa、kPa、bar；quality 支持 GOOD、BAD。原始压力必须是普通十进制数值。设备来源不提供可靠时间、质量或事件标识时，需要先确定适配规则，不能默认为有效。

## 清洗和汇总

~~~sql
SELECT water_ops.refresh_warehouse(now());
SELECT * FROM water_ads.v_dashboard ORDER BY zone_id;
SELECT * FROM water_ads.v_point_status ORDER BY point_id;
~~~

固定快照回放：

~~~sql
SELECT water_ops.refresh_warehouse('2026-12-01T02:42:00Z');
SELECT * FROM water_ads.dashboard('2026-12-01T02:42:00Z') ORDER BY zone_id;
SELECT * FROM water_ads.point_status('2026-12-01T02:42:00Z') ORDER BY point_id;
SELECT * FROM water_dws.pressure_hourly ORDER BY bucket_at DESC,point_id LIMIT 50;
SELECT processing_status,count(*) FROM water_ods.iot_message GROUP BY processing_status;
SELECT * FROM water_ods.iot_message WHERE processing_status IN ('invalid','waiting_mapping');
~~~

- 原始消息去重后处理，kPa / 1000、bar / 10 转 MPa。
- 无效字段、未知单位、时间格式错误或超前接收时间超过 5 分钟的样本标记 invalid，不丢弃原消息。
- 找不到唯一有效设备绑定时标记 waiting_mapping；补齐绑定后可重试。重叠绑定也会进入待处理，不能随意选一个。
- 量程外或来源质量 BAD 保留为坏质量明细；当前最新样本质量差时显示 invalid，不显示旧绿色正常值。
- 迟到数据可进入历史，按采样时间选最新值，旧值不覆盖当前；当前查询同时限制采样和接收均不晚于 as_of。
- 没有新鲜有效压力显示 offline，压力置空。这里 offline 表示压力数据缺失，不等于已证明设备通信离线。
- 两个时间相同的冲突样本保留，以采样、接收时间、来源和事件 ID 确定稳定顺序；生产接入需根据设备序号制定冲突策略。
- 清洗与小时汇总在单次调用事务内，刷新通过事务 advisory lock 串行化。
- 小时汇总只统计 GOOD，保留样本数、极值和平均值。时间桶显式使用 UTC。
- 低高压样本数按当前阈值重新计算，不是历史规则评估记录，不可用于重建原始告警。
- 单独批次清洗不会创建告警；新增工作台的 IoT HTTP 接收、显式规则计算及可选轮询在清洗后调用持久化规则引擎，触发/恢复信号并写站内通知。人工关闭仍需复核，详见 06_modules.sql 与 API 文档。

v_dashboard / v_point_status 使用真实当前时间。演示种子过期后显示缺测属于正确行为；演示回放使用带 as_of 的函数。点位分区和规则历史还没有 SCD 版本化，带 as_of 的接口只回放样本时间，不能还原历史配置、历史处置状态和历史分区调整。

## 规模与权限

当前明细是普通表；小时聚合为全量重建，适用于试点、可重复校验和小规模批次。大规模接入前，需按真实负载改成时间分区、增量受影响时间桶刷新，设计接收幂等台账保留、明细归档和调度水位，不能原样作为市级生产数仓容量方案。

初始化账号不用于应用运行。上线时按环境创建独立采集写入、计算执行、业务读写和地图只读角色；本脚本不创建账号或硬编码授权，数据库凭据不能下发前端。默认连接用户决定创建对象所有权。

数据库备份、恢复演练、容量、HA、TLS、监控及任务调度由部署环境落实。本项目不自动启动清理任务，不删除明细或告警证据。

## 无外部数据库验证

~~~powershell
npm.cmd ci
npm.cmd run check:warehouse
~~~

校验使用内存 PGlite + PostGIS，实际执行建表、种子、清洗、重复执行和指标查询。覆盖：前端状态一致性、单位换算、原始幂等、错误数据隔离、迟到样本、绑定补齐后重试、小时样本守恒、坏质量不显示正常。它不验证真实服务器建库权限、psql 网络认证和扩展包安装。


## 宁波演示区域更新（2026-12-02）

`02_seed_demo.sql` 已切换至海曙、江北、鄞州、镇海、北仑、奉化六个演示片区，每区 6 个测点、5 条管线。与 `src/data/fixture.json` 的点位和管线端点一致。数据为虚构，分区包络不代表行政边界。

已初始化的演示库先备份，再重跑种子、`04_demo_local_crs.sql` 和汇总。投影脚本新增 SRID 990002，保留旧定义，通过事务重建三个地方坐标视图，并恢复存在的 `water_reader` 账号的视图查询权限。
