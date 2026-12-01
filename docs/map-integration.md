# 天地图与演示地方坐标

## 使用方法

打开总览或管网一张图，点地图右上角“图层设置”。底图可选择离线示意、天地图矢量、天地图影像。在线模式同时加载对应的中文注记，并显示天地图来源标注；比例尺随缩放更新。

天地图地图服务采用 WMTS，接入入口需要用户自己在控制台申请的 Key。免费授权、适用用途、域名限制及调用额度以账户当前授权为准；这里没有开通账户或代申请 Key，也不假定无限量免费。

- 官方服务说明：https://lbs.tianditu.gov.cn/server/MapService.html
- 控制台：https://console.tianditu.gov.cn/

在页面填写 Key 后点击“应用配置 / 重试”。页面配置仅存当前标签页的 sessionStorage；清空后应用可移除。也可复制 `.env.example` 为 `.env.local`，设置 `VITE_TIANDITU_KEY=你的Key`，再重启 Vite；构建部署需重新构建。`VITE_` 环境变量会进入浏览器代码，浏览器 Key 不能当服务端秘密使用，应在平台配置适当的域名授权。环境变量和会话都不放真实 Key 到版本库。

配置有效格式的 Key 后默认选择天地图矢量和中文注记；未配置 Key 时默认离线。格式不正确时不发送请求；服务出错或首次 15 秒未成功加载两层图块时切回离线示意，原有管网和点位仍可操作。更改配置后可重试。程序不记录 Key 到日志，不使用他人的公开 Key。

2026-12-01 已使用用户提供的浏览器端 Key 配置本机 `.env.local`，该文件被 Git 忽略，Key 不写入源代码和文档。构建时会将浏览器地图 Key 注入前端产物。程序通过 HTTPS 请求 `t0` 至 `t7.tianditu.gov.cn` 的 `vec_w/cva_w` 或 `img_w/cia_w`，瓦片矩阵标识为 `w`，级别 1–18。

已在公网 `http://124.220.180.150:8080/` 实际验证矢量、影像和对应中文注记加载成功，管网与测点正常叠加，浏览器错误日志为空。该 Key 的服务器访问地址授权已通过；以开发来源 `127.0.0.1:5173`、`localhost:5173` 进行诊断请求仍返回 301007（域名不匹配），本地在线演示需补充浏览器端域名白名单后核验。服务端脚本不带浏览器请求特征时返回 301012，不能用这类脚本结果代替浏览器端 Key 的页面验收。账户配额和访问限制仍以实际账号为准。

## 演示投影

这是一套专为 Demo 构造、可计算的地方投影，不代表任何城市的正式测绘坐标系。采用 WGS 84 基准上的横轴墨卡托投影，不额外虚构无法验证的基准偏移。

| 参数 | 值 |
| --- | --- |
| 前端标识 | LOCAL:CHENGCHUAN_DEMO |
| PostGIS 自定义 SRID | 990001，内部编号，非正式 EPSG 编号 |
| 中央经线 | 114.3° |
| 原点纬度 | 30.59° |
| 比例因子 | 1 |
| 假东 / 假北 | 50,000 m / 50,000 m |
| 坐标数组 | [E, N]，东坐标在前，单位为米 |
| 下载文件 | public/projections/chengchuan-demo.prj |

原点经纬度 `(114.3, 30.59)` 对应地方坐标 `(50000, 50000)`。例如 P013 的地方坐标约为 E 46478.3 / N 50349.8 m。地方坐标并非原 fixture 的 `x/y`；fixture `x/y` 仍是旧有布局参数，先生成虚构位置，再经 PROJ 转换为地方平面坐标。

绘图实际走“布局参数 → 地方平面坐标 → EPSG:3857”。地图用 EPSG:3857 与天地图 `_w` 瓦片一致，点位选中时显示地方 E/N 值。在线底图是真实地理内容，管网位置和名称均为虚构，与真实设施没有关系，也不表达测绘精度。离线示意城区仅在离线模式展示。

## 数仓和 GeoServer

现有 4326 数据表保留，通过可选脚本注册地方坐标并创建转换视图，避免迁移现有数仓。先执行原初始化，再运行：

~~~powershell
psql -h localhost -U postgres -d water_demo -v ON_ERROR_STOP=1 -f database/04_demo_local_crs.sql
~~~

可查询 `water_ref.v_monitoring_point_local_demo`、`water_ref.v_pipe_segment_local_demo`、`water_ref.v_zone_local_demo`。它们通过 `ST_Transform` 计算坐标，不能用 `ST_SetSRID` 替代转换。脚本可重复执行，若 990001 已被其他定义使用会停止。注册时 authority 字段为空，使用实际 WKT/PROJ 定义，不向 PROJ 查询虚构的权威机构编号。

将地方数据交给 GeoServer 时，也需在 GeoServer 注册同一 WKT 自定义坐标系，再按同一编号声明图层；仅注册 PostGIS 不会自动为 GeoServer 创建坐标系。本阶段没有启动或配置实际 GeoServer。

## 验证

~~~powershell
npm.cmd run check:map
npm.cmd run check:warehouse
npm.cmd run build
~~~

地图校验确认下载的 `.prj`、前端 WKT 和 PROJ 参数一致，36 点地方坐标与经纬度往返、地图投影往返误差小于 1 mm，并检查矢量/影像 WMTS URL、注记、HTTPS 和瓦片层级。数仓校验实际执行地方坐标脚本，验证重复执行、地方原点、36 点往返。数据库测试运行于实验性 PGlite/PostGIS，仍需实际 PostgreSQL 部署验证。
