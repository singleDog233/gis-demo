# 业务工作台接口与使用说明

版本：2026-12-04。接口不是占位返回，台账、账号、遥测、规则状态、工况和审计均落入 PostgreSQL。

## 使用入口

原有运行总览、地图、压力监测、告警和设备只读列表保留。新增导航：资产维护、数据接入、预警规则、SCADA 监测、GIS 图层、水力模型、报表与工单、账号与审计。进入任一工作台模块后，可在上方标签之间切换。

首次使用输入服务器已有 WATER_WRITE_TOKEN（原告警处置凭证）进入，以“账号与审计”创建账号。没有预置密码。后续使用账号密码登录；密码 PBKDF2 哈希存储，会话八小时过期，停用账号立即失效。令牌仅保存在页面内存，刷新需重新登录。

- admin：配置、接入、规则和用户管理；分区管理员不能管理全市账号或读取全市接入原始记录。
- operator：可见分区内的模型计算、工单与告警处置。
- viewer：读取已授权分区业务数据。
- zones 空数组：全市；非空数组：仅对应分区。

分区权限应用于 /api/ops 工作台。原 /api/bootstrap、/api/points 等仍是匿名虚构演示读取，不作为正式生产数据隔离边界。现场生产上线需统一收紧这些原演示接口。

## 认证与常见状态

除登录外，下列请求均需 Authorization: Bearer <会话或部署凭证>。密码或凭证不要提交到 Git。无权返回 403，凭证失效 401，参数错误 400，编号或版本冲突 409。登录同名账号五分钟内最多八次失败；部署在代理之后时，建议代理层同时限制登录请求频率。

| 方法 | 路径（均以 /api/ops 开头） | 实现与约束 |
| --- | --- | --- |
| POST | /auth/login | username、password；返回 token、expiresIn |
| GET | /auth/me | 身份、角色、分区 |
| POST | /auth/logout | 删除当前会话；部署凭证不属于会话 |
| GET | /workspace | 已授权台账、规则、任务、通知；最多 200 条各类台账 / 100 条最近记录 |
| GET | /catalog/{kind} | device、station、tag、layer、model、workorder |
| PUT | /catalog/{kind}/{id} | 新增或更新；请求 zoneId、data、可选 version；已有对象必须携带 version |
| PATCH | /assets/points/{id} | name、enabled、longitude、latitude、version |
| PATCH | /assets/pipes/{id} | diameter（毫米）、material、version |
| POST | /bindings | source、deviceId、pointId、validFrom；重叠绑定拒绝 |
| POST | /bindings/transfer | 同上；只能从当前或未来时刻结束旧绑定并转移，不改历史样本 |
| POST | /iot/messages | source、eventId、payload；接收、清洗与规则同事务 |
| POST | /iot/retry | 重试等待设备映射消息，重新计算小时统计和规则 |
| PATCH | /rules/{id} | threshold、recovery、durationSeconds、enabled、version |
| POST | /rules/evaluate | 可选 asOf；默认业务快照；旧时刻不覆盖已计算状态 |
| POST | /scada/samples | source、eventId、tagId、value、quality、sampledAt |
| GET | /scada/tags/{id}/history?hours=24 | 1–168 小时，最多 2000 条，只读遥测 |
| GET | /gis/features?layer=points&bbox=... | WGS84 视野查询，最大 4 平方度、500 个要素 |
| POST | /gis/import | FeatureCollection，一次最多 100 个点 / 管线；错误整批回滚 |
| GET | /gis/layers/{id}/wms?bbox=... | 生成 WMS 1.1.1 GetMap 请求，页面主动加载外部图片 |
| POST | /models/{id}/tasks | demandScale（0–5）、supplyHead（1–300 米）；同步受限规模计算 |
| GET | /model-tasks | 最近 50 个任务，含输入、模型版本、结果与失败原因 |
| GET | /reports/pressure?start=...&end=... | UTC 整点对齐，最长 31 天；左闭右开窗口 |
| POST | /notifications/{id}/read | 独立用户已读状态 |
| GET | /alarms/{id}/actions | 人工处置时间线 |
| PATCH | /alarms/{id}/workflow | 原处置请求字段，审计操作者来自当前账号 |
| POST | /users | username、displayName、password（至少 10 位）、role、zones |
| PATCH | /users/{username} | enabled；不允许自我停用 |

## 接入报文与时间

~~~json
{
  "source": "city-iot",
  "eventId": "pressure-unique-id",
  "payload": {
    "deviceId": "PRS-0001",
    "metric": "pressure",
    "sampledAt": "2026-12-04T02:00:00Z",
    "value": 320,
    "unit": "kPa",
    "quality": "GOOD"
  }
}
~~~

接入使用服务端接收时刻；支持 MPa、kPa、bar，标准压力为 MPa。缺少唯一有效绑定进入 waiting_mapping，非法单位或质量字段进入 invalid，并保留原因。相同来源和事件号的相同内容幂等；内容不同返回 409。SCADA 也使用来源和事件号幂等，但保留标签原单位，不会自动当作压力测点重复入库。

演示模式的大屏仍以 2026-12-01T02:42:00Z 查询。因此今天接入的消息不会伪装成当时实测。查看当前接入效果，应在独立实时环境配置 WATER_MODE=live；手工规则计算可指定现在时刻。持续清洗和缺测判断可设置 WATER_WORKER_ENABLED=true，每 30 秒运行一次，默认关闭。没有自动调用外部 IoT / MQTT / OPC UA 服务；现阶段由现有 IoT 服务 HTTP 推送适配。

工作台 alarms 列表按事件发生时间读取最新 200 条，包含固定大屏快照之后的新增事件；新事件可以关联工单、处置并查询操作者时间线。列表当前为演示规模上限，尚未提供游标分页。

## 规则与闭环

每个测点初始化 low、high、offline 三条规则。持续异常必须有实际连续有效采样证据；不会用单个低值后等待两分钟制造持续证据。无效样本和超过新鲜度的间隙打断证据；无数据不等于压力恢复。规则状态落库，计算事务加锁；同一活动事件不重复创建。初次执行接管同点同类型的现有活动演示事件，避免重复告警。恢复只改变 signal_state，并递增 version；人工关闭仍需要恢复和说明。

规则修改同步测点阈值；已有活动信号时禁止改规则，以免历史事件失去解释。事件保留触发规则版本快照。站内通知与新事件同事务提交；未接短信或邮件。工单按 open → assigned → working → done 流转，完成工单不自动关闭仍异常的设备告警。

## GIS 与地方坐标

本地服务直接查询 PostGIS，返回 WGS84 GeoJSON；前端以 EPSG:3857 展示。GeoJSON 导入接受 properties.zoneId、Point 的 name、LineString 的 diameter 和 material。不覆盖已有编号。新增点自动创建三条基础规则。地方坐标应先依据准确 .prj 转为 WGS84 后导入；演示 .prj 仍为虚构，不能用于真实设施。

外部图层 service=wms、typeName=工作区:图层、url=GeoServer WMS 地址。服务端生成请求，页面点击后加载外部图片；需确保 GeoServer 已发布图层，公网/内网连通，并处理浏览器 HTTPS 混合内容等部署约束。没有把尚未安装的 GeoServer 宣称为已连接。本次不包含批量 SHP 导入、真实拓扑修复或 GeoServer 管理员自动发布。

## 水力计算范围

本地 solver tree-hazen-williams-v1 支持单水源、无环连通树、最多 200 节点 / 199 管段。节点 id 关联本分区测点；高程米、需水升/秒；管长米、直径毫米、粗糙度为 Hazen-Williams 系数。先累积下游需水保证连续，再按沿程损失求水头与节点压力；压力为 (水头−高程) × 0.00980665 MPa。

任务保存输入、模型版本、需水倍率、水源水头、节点计算压力、管段流量 / 流速和相同业务快照下的实测偏差。负压力保留以提示假设需水不可满足，不截断为零。模型未校核，不能用于现场泵阀调度。尚未集成 EPANET 引擎、环网、泵阀曲线、瞬变和水质求解；不把地图插值冒充水力计算。

## 安装与验收

在已有数据库按顺序执行 database/05_api.sql、database/06_modules.sql；已有 05 无需重复初始化样本。06 可重跑，不重置用户、规则、台账和已保存任务。使用受限 water_api 账号运行；函数 process_ingest / rule_signal 仅封装固定动作，未授予应用账号任意数仓修改权限。

~~~bash
sudo -u postgres psql -v ON_ERROR_STOP=1 -d water_demo -f database/06_modules.sql
# 在一次性测试库及独立 API 进程中运行，切勿对共享正式库运行写入检查
python3 scripts/check-modules.py --base http://127.0.0.1:18081 --token-file /protected/test-token --allow-write
~~~

新工作台与原前端共用 Caddy 非标 8080 入口；后端仍仅监听本机 8081。现有 HTTP 入口通过公网传输真实账号凭证前，应使用既有 SSH 隧道或 HTTPS。
