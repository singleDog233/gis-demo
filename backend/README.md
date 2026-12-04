# 水务 API

JDK 21、Spring Boot 3.5.16、MyBatis Plus 3.5.18、PostgreSQL / PostGIS。

运行前在现有库依次执行 database/05_api.sql、database/06_modules.sql（以管理员身份），为 water_api 设置独立密码。配置环境变量 WATER_DB_URL、WATER_DB_USER、WATER_DB_PASSWORD。不要使用数据库超级用户运行应用。默认数据库名 water_demo。

构建：mvn -B package；运行：java -jar target/water-api-1.0.0.jar。默认仅监听 127.0.0.1:8081。前端 npm run dev 使用 Vite 代理；生产 Caddy 将 /api/* 转发到该端口。

WATER_MODE=demo 使用 WATER_DEMO_AS_OF（默认 2026-12-01T02:42:00Z）查询；WATER_MODE=live 使用服务端当前时间。演示数据不会随切换实时模式自动生成；没有新样本时按缺测展示。切换环境变量后重启后端。前端刷新数据会重新读取，并使用接口返回时间绘制曲线。

| 路由 | 内容 |
| --- | --- |
| GET /api/health | 数据库连通性 |
| GET /api/meta | 数据模式、查询时间、写入是否启用 |
| GET /api/bootstrap | 一致性快照：分区、测点、管线、告警、分区统计 |
| GET /api/dashboard | 分区统计 |
| GET /api/zones | 分区与 GeoJSON 几何 |
| GET /api/points | 最新有效压力、状态、设备绑定、EPSG:4326 坐标 |
| GET /api/network | 分区和管线 GeoJSON 几何 |
| GET /api/points/{id}/history?hours=24 | 1–168 小时，5 分钟采样格，缺测为 null |
| GET /api/alarms | 告警及版本 |
| PATCH /api/alarms/{id}/workflow | 告警事务更新与审计 |

写操作请求：Authorization: Bearer <WATER_WRITE_TOKEN>，JSON 字段 workflow、owner、note、version。凭证至少 32 字节，未配置时写操作禁用。前端告警详情可填写操作凭证，只在页面内存保留。共享演示凭证对应审计身份 demo-operator；owner 是处置负责人，不代表已认证用户。新增 /api/ops 提供管理员创建账号、密码登录、角色和分区限制。会话八小时有效，令牌只存客户端内存，数据库保存令牌摘要。

告警流转：pending → acknowledged → processing → closed；已恢复事件也可从 pending / acknowledged 直接关闭。closed 不能重新打开；processing 可保存记录。关闭必须信号恢复且填写说明，处理必须有负责人。MyBatis Plus 乐观锁检查 version，冲突返回 409；状态更新与审计在同一事务中提交。原有告警未被重置。

电量无采集来源时返回空值，前端显示“未采集”。设备由数据库映射取得；管径由经过测点的管线查询。数据库空间字段由 PostGIS 输出 GeoJSON，不使用前端布局参数计算业务位置。

公开查询仅供虚构数据演示，列表当前返回全部样例数据；新增工作台 /api/ops 要求鉴权并校验分区。正式上线前仍需统一公开查询的访问控制、完善分页和查询限制，并使用 HTTPS。当前已有非标端口 HTTP 演示入口，操作凭证应仅通过可信网络或 SSH 隧道使用。

新增工作台接口与完整样例见 [docs/api-operations.md](../docs/api-operations.md)。覆盖资产、IoT HTTP、预警、SCADA 只读遥测、GIS、简化水力计算、报表工单、账号审计。WATER_WORKER_ENABLED=true 启用三十秒清洗及规则轮询，默认 false；演示库旧快照不会因此自动冒充实时数据。采用 live 前需先接入新鲜样本。

测试：mvn test；真实数据库集成检查：python3 scripts/check-api.py --base http://127.0.0.1:8081。服务器管理员使用 --write 时，会创建独立测试告警验证事务、版本冲突和审计，最终仅删除该测试告警及记录。不要把服务器凭证文件复制到版本库。
