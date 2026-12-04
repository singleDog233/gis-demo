# 宁波 · 城市水务运行中心

当前版本已接入 Spring Boot + MyBatis Plus 后端：业务数据从 PostgreSQL / PostGIS 查询，告警处置写入数据库；离线底图保持本地静态文件。开发需先启动后端（127.0.0.1:8081），再启动前端，Vite 自动代理 /api。后端安装、接口及环境变量见 backend/README.md。

用于市内供水监测的前后端演示：Vue 3 + TypeScript + OpenLayers + ECharts，后端使用 JDK 21 + Spring Boot + MyBatis Plus。需要已初始化的 PostgreSQL / PostGIS；无需 GeoServer 或真实 IoT。宁波底图为 OSM 地理数据，水务设施与压力均为虚构。

完整建设方案见 [城市供水监测预警系统详细设计](docs/城市供水监测预警系统详细设计.md)，覆盖目标架构、IoT、预警状态机、GIS/地方坐标、数仓、API、权限、部署和验收，并区分当前演示与待建设功能。

## 启动演示

腾讯云部署与初始化记录见 [docs/server-deployment.md](docs/server-deployment.md)，包含运行目录、数据库核验、备份和公网端口状态。页面通过 API 查询数据库中的演示数据。

环境：Node.js 22.12+ 或受 Vite 支持的较新版本；此项目在 Node.js 24.14.1 验证。首次安装需要网络，默认离线底图不请求外部地图、字体或 CDN；业务数据始终需要连接后端 API。主动选择天地图并配置有效 Key 后会请求天地图服务。

~~~powershell
cd D:\code\GIS
npm.cmd ci
# 先按 backend/README.md 配置数据库并启动后端
npm.cmd run dev
~~~

浏览器打开 http://127.0.0.1:5173/ 。服务默认仅监听本机，端口固定为 5173。按 Ctrl+C 停止。

~~~powershell
npm.cmd run build
npm.cmd run preview
~~~

build 输出到 dist/，需要和后端 /api 路由一起部署；preview 只提供静态页面，本地完整联调请用已配置 API 代理的 dev。不要直接双击 index.html，应用需要 HTTP 服务。

## 可演示内容

- 总览：36 个测点、6 个分区、3 个压力异常点、2 个缺测点、6 个未关闭事件。
- 一张图：宁波固定离线矢量底图 / 天地图矢量 / 天地图影像切换、管线、可点击的压力点、缩放、适配和图层开关。
- 分区和关键字筛选联动，低压/高压/缺测地图筛选。
- 压力曲线：1 小时、6 小时、24 小时、7 天；缺测断开；配置阈值虚线。
- 告警：确认、填写负责人、开始处理、保存备注，已恢复事件可复核关闭。
- 设备台账、压力 CSV 导出、大屏全屏、桌面和手机响应式布局。
- 处置状态保存在 PostgreSQL，带版本校验和操作记录；“刷新数据”重新读取，不重置告警。

演示大屏快照固定为北京时间 2026-12-01 10:42；新工作台配置实时保存。HTTP IoT 接入可执行清洗、持续预警、恢复和通知，最新事件在统计报表工作台可见；切换 WATER_MODE=live 后大屏才按当前时间读取。曲线缺少历史的时段显示为空。水力模型提供单水源树状管网稳态演算，不推断漏损或爆管。

## 建议演示路径

1. 在“运行总览”查看指标，点击分区或选择“鄞州演示供水区”观察地图与告警联动。
2. 恢复全市，点击“鄞州·钟公庙末梢点”低压告警，填写操作凭证与负责人并确认，再开始处理。
3. 进入“告警中心”，打开“江北·庄桥片区入口”的已恢复事件，填写说明并复核关闭，观察未关闭数量变化。
4. 在“压力监测”搜索 P006，观察当前值为 --、状态为缺测以及历史曲线尾部断开。
5. 进入“设备管理”导出台账，或导出所选压力曲线；点击“大屏模式”。
6. 演示结束点击“刷新数据”核对已保存的处置。共享数据库记录会影响其他浏览器，不提供网页重置入口。

## 数据库与数仓脚本

地图接入与地方投影说明见 [docs/map-integration.md](docs/map-integration.md)。在地图右上角“图层设置”中填写天地图 Key 后可切换在线底图；默认读取服务器本地的宁波道路、水系和地名，不自动更新；主动选择天地图时才调用其接口，失败回退本地底图。离线数据及 ODbL 许可见 `public/maps/README.md`。演示 `.prj` 位于 `public/projections/ningbo-demo.prj`，图层设置中可下载。

SQL 初始化入口独立于前端；后端以受限业务账号查询数据库。已有库依次执行 database/05_api.sql、database/06_modules.sql 后启动 API，无需重新播种样本。

| 文件 | 用途 |
| --- | --- |
| database/00_create_database.sql | psql 按需创建数据库，需具备权限 |
| database/01_schema.sql | PostGIS、业务基础、ODS/DWD/DWS/ADS、清洗和汇总函数 |
| database/02_seed_demo.sql | 可选的虚构点位、24 小时样本和告警 |
| database/03_refresh.sql | 执行清洗、小时汇总及查询核对 |
| database/04_demo_local_crs.sql | 可选的地方演示坐标注册和点、线、分区转换视图 |
| database/05_api.sql | API 告警版本、审计与受限运行账号 |
| database/06_modules.sql | 新工作台、账号会话、规则状态、SCADA、水力任务、通知与审计；可重复执行 |
| scripts/Initialize-WaterWarehouse.ps1 | 通过 psql 顺序初始化，失败立即停止 |
| scripts/check-warehouse.mjs | 内存 PostgreSQL + PostGIS 执行验证，无需安装数据库 |

详见 database/README.md，包含权限、执行命令、接口字段、查询及限制。

## 验证

~~~powershell
npm.cmd run build
npm.cmd run check:warehouse
npm.cmd run check:map
~~~

数仓校验通过开发依赖 PGlite 和实验性 PostGIS 扩展在内存中实际执行 SQL，运行后关闭；不连接或修改外部数据库。它不能代替真实 PostgreSQL 环境中的权限、扩展安装、容量和运维验证。

## 代码位置

- src/data/fixture.json：历史演示样例与地图校验参照，运行页面不读取。
- src/domain.ts：API 数据类型、共享状态、时间与 CSV；src/api.ts：HTTP 请求。
- src/components/NetworkMap.vue：离线 / 天地图底图和空间交互。
- src/map/coordinates.ts：演示地方投影、WKT 和坐标转换。
- src/map/tianditu.ts：天地图 WMTS 矢量、影像及各自注记。
- src/components/PressureChart.vue：压力曲线。
- src/App.vue：页面、筛选、后端数据加载与告警处置。
- docs/城市供水监测预警系统设计.md：整体设计。

业务 API 和八类工作台均有数据库实现。新增资产维护、数据接入、预警规则、SCADA、GIS 图层、水力模型、统计报表、账号与审计导航；登录后可保存配置、接收遥测、执行计算、流转工单与查看审计。接口、JSON 样例、权限和边界见 [工作台 API](docs/api-operations.md)，完成范围与验证见 [模块实施记录](docs/modules-implementation.md)。

工作台无默认账号。使用已有部署操作凭证进入“账号与审计”创建首个管理员；后续账号密码登录。原有匿名虚构大屏保留，新 /api/ops 接口执行角色和分区校验。真实设备/MQTT/OPC-UA、实际 GeoServer 发布及 EPANET 校核需后续联调；当前 HTTP 接口、WMS 预览、简化求解器均可独立验证。


## 宁波演示区域

当前地图定位宁波市区，覆盖海曙、江北、鄞州、镇海、北仑、奉化六个演示片区。36 个虚构测点与 30 条示例管线采用统一的端点关系，前端、数据库种子及 `.prj` 坐标定义一致。供水分区包络并非行政边界，点位与管网不代表真实设施。
