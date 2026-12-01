# 澄川 · 城市水务运行中心

用于市内供水监测的静态演示：Vue 3 + TypeScript + OpenLayers + ECharts。无需数据库、GeoServer、在线底图或 IoT 服务即可运行。示例城市、地图和设备数据均为虚构。

完整建设方案见 [城市供水监测预警系统详细设计](docs/城市供水监测预警系统详细设计.md)，覆盖目标架构、IoT、预警状态机、GIS/地方坐标、数仓、API、权限、部署和验收，并区分当前演示与待建设功能。

## 启动演示

腾讯云部署与初始化记录见 [docs/server-deployment.md](docs/server-deployment.md)，包含运行目录、数据库核验、备份和公网端口状态。页面目前仍使用静态示例数据。

环境：Node.js 22.12+ 或受 Vite 支持的较新版本；此项目在 Node.js 24.14.1 验证。首次安装需要网络，安装完成后默认离线模式不请求外部地图、字体或 CDN。主动选择天地图并配置有效 Key 后会请求天地图服务。

~~~powershell
cd D:\code\GIS
npm.cmd ci
npm.cmd run dev
~~~

浏览器打开 http://127.0.0.1:5173/ 。服务默认仅监听本机，端口固定为 5173。按 Ctrl+C 停止。

~~~powershell
npm.cmd run build
npm.cmd run preview
~~~

build 输出到 dist/，可部署到静态 Web 服务器；preview 是本地构建预览。不要直接双击 index.html，应用需要 HTTP 服务。

## 可演示内容

- 总览：36 个测点、6 个分区、3 个压力异常点、2 个缺测点、6 个未关闭事件。
- 一张图：离线示意城区 / 天地图矢量 / 天地图影像切换、管线、可点击的压力点、缩放、适配和图层开关。
- 分区和关键字筛选联动，低压/高压/缺测地图筛选。
- 压力曲线：1 小时、6 小时、24 小时、7 天；缺测断开；配置阈值虚线。
- 告警：确认、填写负责人、开始处理、保存备注，已恢复事件可复核关闭。
- 设备台账、压力 CSV 导出、大屏全屏、桌面和手机响应式布局。
- 处置状态保存在本浏览器 localStorage；点击“重置演示”恢复，禁止存入实际业务信息。

演示快照固定为北京时间 2026-12-01 10:42，不随系统时间伪造实时变化。告警为预置事件，未接入实时预警引擎。曲线是确定性生成的示例；软件不计算实际漏损、爆管或全网压力。

## 建议演示路径

1. 在“运行总览”查看指标，点击分区或选择“中心供水区”观察地图与告警联动。
2. 恢复全市，点击“文昌路末端”低压告警，填写负责人并确认，再开始处理。
3. 进入“告警中心”，打开“体育中心南门”的已恢复事件，填写说明并复核关闭，观察未关闭数量变化。
4. 在“压力监测”搜索 P006，观察当前值为 --、状态为缺测以及历史曲线尾部断开。
5. 进入“设备管理”导出台账，或导出所选压力曲线；点击“大屏模式”。
6. 演示结束点击“重置演示”。

## 数据库与数仓脚本

地图接入与地方投影说明见 [docs/map-integration.md](docs/map-integration.md)。在地图右上角“图层设置”中填写天地图 Key 后可切换在线底图；未配置或加载失败时保留离线演示。演示 `.prj` 位于 `public/projections/chengchuan-demo.prj`，图层设置中可下载。

所有 SQL 与初始化入口独立于前端。此阶段前端不会读取数据库，也不因数据库启动而自动切换数据源。

| 文件 | 用途 |
| --- | --- |
| database/00_create_database.sql | psql 按需创建数据库，需具备权限 |
| database/01_schema.sql | PostGIS、业务基础、ODS/DWD/DWS/ADS、清洗和汇总函数 |
| database/02_seed_demo.sql | 可选的虚构点位、24 小时样本和告警 |
| database/03_refresh.sql | 执行清洗、小时汇总及查询核对 |
| database/04_demo_local_crs.sql | 可选的地方演示坐标注册和点、线、分区转换视图 |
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

- src/data/fixture.json：前端固定点位和告警。
- src/domain.ts：时间、曲线生成、状态和 CSV。
- src/components/NetworkMap.vue：离线 / 天地图底图和空间交互。
- src/map/coordinates.ts：演示地方投影、WKT 和坐标转换。
- src/map/tianditu.ts：天地图 WMTS 矢量、影像及各自注记。
- src/components/PressureChart.vue：压力曲线。
- src/App.vue：页面、筛选与演示告警状态。
- docs/城市供水监测预警系统设计.md：整体设计。

后续实际接入需增加业务 API / IoT 适配器，将前端示例数据入口替换为 API，并接入真实管网与已授权底图。前端曲线与数仓种子历史各自生成，曲线细节并非逐条一致；二者使用同一组点位、快照、当前状态与事件总数。

