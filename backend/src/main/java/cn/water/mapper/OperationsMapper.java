package cn.water.mapper;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.*;

/** 业务工作台的数据访问接口；所有参数均使用绑定变量，写操作由服务事务保护。 */
public interface OperationsMapper {
    /** 按事件编号读取告警，不受固定演示快照限制，便于新接入告警处置。 */
    @Select("SELECT a.alarm_id AS id,a.point_id AS \"pointId\",p.zone_id AS \"zoneId\",a.alarm_type AS type,a.signal_state AS signal,a.workflow,a.owner,a.note,a.version,a.started_at AS \"startedAt\" FROM water_ops.alarm_event a JOIN water_ref.monitoring_point p USING(point_id) WHERE a.alarm_id=#{id}")
    Map<String,Object> alarmById(@Param("id") String id);
    /** 读取最近两百条告警及归属，工作台再按认证范围过滤。 */
    @Select("SELECT a.alarm_id AS id,a.point_id AS \"pointId\",p.zone_id AS \"zoneId\",a.alarm_type AS type,a.signal_state AS signal,a.workflow,a.owner,a.note,a.version,a.started_at AS \"startedAt\" FROM water_ops.alarm_event a JOIN water_ref.monitoring_point p USING(point_id) ORDER BY started_at DESC,alarm_id LIMIT 200")
    List<Map<String,Object>> recentAlarms();
    /** 按登录名读取账号，密码哈希仅供认证服务使用。 */
    @Select("SELECT username,display_name AS \"displayName\",password_hash AS \"passwordHash\",role,zone_ids::text AS \"zoneIds\",enabled FROM water_ops.app_user WHERE username=#{username}")
    Map<String,Object> user(@Param("username") String username);

    /** 读取账号列表，不返回密码或会话令牌。 */
    @Select("SELECT username,display_name AS \"displayName\",role,zone_ids::text AS \"zoneIds\",enabled FROM water_ops.app_user ORDER BY username")
    List<Map<String,Object>> users();

    /** 创建账号，仅持久化密码哈希。 */
    @Insert("INSERT INTO water_ops.app_user(username,display_name,password_hash,role,zone_ids) VALUES(#{username},#{displayName},#{hash},#{role},#{zones}::jsonb) ON CONFLICT DO NOTHING")
    int createUser(@Param("username") String username, @Param("displayName") String displayName, @Param("hash") String hash, @Param("role") String role, @Param("zones") String zones);

    /** 停用或启用账号，会话查询每次检查启用状态。 */
    @Update("UPDATE water_ops.app_user SET enabled=#{enabled} WHERE username=#{username}")
    int userEnabled(@Param("username") String username, @Param("enabled") boolean enabled);

    /** 保存八小时有效的会话摘要。 */
    @Insert("INSERT INTO water_ops.app_session(token_hash,username,expires_at) VALUES(#{hash},#{username},now()+interval '8 hours')")
    int session(@Param("hash") String hash, @Param("username") String username);

    /** 解析未过期且未停用的会话身份。 */
    @Select("SELECT u.username,u.display_name AS \"displayName\",u.role,u.zone_ids::text AS \"zoneIds\" FROM water_ops.app_session s JOIN water_ops.app_user u USING(username) WHERE token_hash=#{hash} AND expires_at>now() AND u.enabled")
    Map<String,Object> sessionUser(@Param("hash") String hash);

    /** 注销当前会话。 */
    @Delete("DELETE FROM water_ops.app_session WHERE token_hash=#{hash}")
    int deleteSession(@Param("hash") String hash);

    /** 清除已过期会话，避免无限累积。 */
    @Delete("DELETE FROM water_ops.app_session WHERE expires_at<=now()")
    int expiredSessions();

    /** 读取类型对应台账，最多二百条。 */
    @Select("SELECT id,zone_id AS \"zoneId\",data::text AS data,version,updated_at AS \"updatedAt\" FROM water_ops.module_record WHERE kind=#{kind} ORDER BY id LIMIT 200")
    List<Map<String,Object>> records(@Param("kind") String kind);

    /** 读取单个台账对象。 */
    @Select("SELECT id,zone_id AS \"zoneId\",data::text AS data,version FROM water_ops.module_record WHERE kind=#{kind} AND id=#{id}")
    Map<String,Object> record(@Param("kind") String kind, @Param("id") String id);

    /** 新增台账，业务编号重复时返回零。 */
    @Insert("INSERT INTO water_ops.module_record(kind,id,zone_id,data) VALUES(#{kind},#{id},#{zone},#{data}::jsonb) ON CONFLICT DO NOTHING")
    int insertRecord(@Param("kind") String kind, @Param("id") String id, @Param("zone") String zone, @Param("data") String data);

    /** 带版本校验更新台账，成功时递增版本。 */
    @Update("UPDATE water_ops.module_record SET zone_id=#{zone},data=#{data}::jsonb,version=version+1,updated_at=now() WHERE kind=#{kind} AND id=#{id} AND version=#{version}")
    int updateRecord(@Param("kind") String kind, @Param("id") String id, @Param("zone") String zone, @Param("data") String data, @Param("version") long version);

    /** 读取包含停用测点的管理台账。 */
    @Select("SELECT point_id AS id,name,zone_id AS \"zoneId\",ST_X(location) AS longitude,ST_Y(location) AS latitude,enabled,low_limit_mpa AS \"lowLimit\",high_limit_mpa AS \"highLimit\",freshness_seconds AS \"freshnessSeconds\",version FROM water_ref.monitoring_point ORDER BY point_id LIMIT 200")
    List<Map<String,Object>> assets();

    /** 带版本更新测点名称、启用状态和 WGS84 位置。 */
    @Update("UPDATE water_ref.monitoring_point SET name=#{name},enabled=#{enabled},location=ST_SetSRID(ST_MakePoint(#{lon},#{lat}),4326),version=version+1 WHERE point_id=#{id} AND version=#{version}")
    int point(@Param("id") String id, @Param("name") String name, @Param("enabled") boolean enabled, @Param("lon") double lon, @Param("lat") double lat, @Param("version") long version);

    /** 读取管段管理属性及并发版本。 */
    @Select("SELECT pipe_id AS id,zone_id AS \"zoneId\",diameter_mm AS diameter,material,version FROM water_ref.pipe_segment ORDER BY pipe_id LIMIT 200")
    List<Map<String,Object>> assetPipes();

    /** 带版本修改管段口径和管材。 */
    @Update("UPDATE water_ref.pipe_segment SET diameter_mm=#{diameter},material=#{material},version=version+1 WHERE pipe_id=#{id} AND version=#{version}")
    int pipe(@Param("id") String id, @Param("diameter") int diameter, @Param("material") String material, @Param("version") long version);

    /** 读取设备有效期映射，最多二百条。 */
    @Select("SELECT source,device_id AS \"deviceId\",point_id AS \"pointId\",valid_from AS \"validFrom\",valid_to AS \"validTo\" FROM water_ref.device_binding ORDER BY valid_from DESC LIMIT 200")
    List<Map<String,Object>> bindings();

    /** 检查新绑定起点之后是否有设备绑定，避免历史范围重叠。 */
    @Select("SELECT count(*) FROM water_ref.device_binding WHERE source=#{source} AND device_id=#{device} AND (valid_to IS NULL OR valid_to>#{at})")
    int bindingOverlap(@Param("source") String source, @Param("device") String device, @Param("at") OffsetDateTime at);

    /** 为尚未绑定的设备建立映射，后续清洗可重试等待报文。 */
    @Insert("INSERT INTO water_ref.device_binding(source,device_id,point_id,valid_from) VALUES(#{source},#{device},#{point},#{at})")
    int binding(@Param("source") String source, @Param("device") String device, @Param("point") String point, @Param("at") OffsetDateTime at);

    /** 事务级串行锁，按业务键避免并发重复计算。 */
    @Select("SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtextextended(#{key},0))) locked")
    int lock(@Param("key") String key);

    /** 幂等接收原始 IoT 报文，接收时间由服务器生成。 */
    @Insert("INSERT INTO water_ods.iot_message(source,event_id,payload) VALUES(#{source},#{event},#{payload}::jsonb) ON CONFLICT DO NOTHING")
    int ingest(@Param("source") String source, @Param("event") String event, @Param("payload") String payload);

    /** 读取原始内容，检测同一事件号被错误复用。 */
    @Select("SELECT payload::text FROM water_ods.iot_message WHERE source=#{source} AND event_id=#{event}")
    String payload(@Param("source") String source, @Param("event") String event);

    /** 读取最近一百条报文处理结果，不在列表返回完整原始消息。 */
    @Select("SELECT source,event_id AS \"eventId\",payload->>'deviceId' AS \"deviceId\",processing_status AS status,error_reason AS error,received_at AS \"receivedAt\" FROM water_ods.iot_message ORDER BY received_at DESC LIMIT 100")
    List<Map<String,Object>> messages();

    /** 调用受限封装清洗报文、重算小时统计。 */
    @Select("SELECT water_ops.process_ingest(#{at})::text")
    String process(@Param("at") OffsetDateTime at);

    /** 读取全部演示测点规则与版本，以及当前持久化判定状态。 */
    @Select("SELECT r.id,r.point_id AS \"pointId\",p.zone_id AS \"zoneId\",r.type,r.threshold,r.recovery,r.duration_seconds AS \"durationSeconds\",r.enabled,r.version,s.alarm_id AS \"alarmId\",s.evaluated_at AS \"evaluatedAt\" FROM water_ops.alarm_rule r JOIN water_ref.monitoring_point p USING(point_id) LEFT JOIN water_ops.rule_state s ON s.rule_id=r.id ORDER BY r.id")
    List<Map<String,Object>> rules();

    /** 乐观锁更新规则，保留既有事件规则快照。 */
    @Update("UPDATE water_ops.alarm_rule SET threshold=#{threshold},recovery=#{recovery},duration_seconds=#{duration},enabled=#{enabled},version=version+1 WHERE id=#{id} AND version=#{version}")
    int rule(@Param("id") String id, @Param("threshold") double threshold, @Param("recovery") double recovery, @Param("duration") int duration, @Param("enabled") boolean enabled, @Param("version") long version);

    /** 同步压力展示阈值，保证大屏和规则配置一致。 */
    @Update("UPDATE water_ref.monitoring_point SET low_limit_mpa=CASE WHEN #{type}='low' THEN #{threshold} ELSE low_limit_mpa END,high_limit_mpa=CASE WHEN #{type}='high' THEN #{threshold} ELSE high_limit_mpa END,freshness_seconds=CASE WHEN #{type}='offline' THEN #{threshold}::integer ELSE freshness_seconds END,version=version+1 WHERE point_id=#{point}")
    int pointThreshold(@Param("point") String point, @Param("type") String type, @Param("threshold") double threshold);

    /** 读取当前规则事件及最近计算时刻。 */
    @Select("SELECT alarm_id AS \"alarmId\",evaluated_at AS \"evaluatedAt\" FROM water_ops.rule_state WHERE rule_id=#{id}")
    Map<String,Object> state(@Param("id") String id);

    /** 保存持久化规则状态，重启后可继续恢复事件。 */
    @Insert("INSERT INTO water_ops.rule_state(rule_id,alarm_id,evaluated_at,evidence) VALUES(#{id},#{alarm},#{at},#{evidence}::jsonb) ON CONFLICT(rule_id) DO UPDATE SET alarm_id=excluded.alarm_id,evaluated_at=excluded.evaluated_at,evidence=excluded.evidence")
    int stateSave(@Param("id") String id, @Param("alarm") String alarm, @Param("at") OffsetDateTime at, @Param("evidence") String evidence);

    /** 读取窗口内最后二百条已接收样本，包含无效质量以阻止跨缺口触发。 */
    @Select("SELECT pressure_mpa AS value,quality,sampled_at AS at FROM water_dwd.pressure_sample WHERE point_id=#{point} AND sampled_at<=#{at} AND received_at<=#{at} AND sampled_at>=#{at}-make_interval(secs=>#{seconds}) ORDER BY sampled_at DESC,received_at DESC,event_id DESC LIMIT 200")
    List<Map<String,Object>> evidence(@Param("point") String point, @Param("at") OffsetDateTime at, @Param("seconds") int seconds);

    /** 生成规则告警，信号与人工处置分别初始化。 */
    @Insert("INSERT INTO water_ops.alarm_event(alarm_id,point_id,alarm_type,severity,signal_state,workflow,started_at,trigger_mpa,rule_snapshot) VALUES(#{id},#{point},#{type},CASE WHEN #{type}='offline' THEN 'warning' ELSE 'critical' END,'active','pending',#{at},#{value},#{snapshot}::jsonb)")
    int alarm(@Param("id") String id, @Param("point") String point, @Param("type") String type, @Param("at") OffsetDateTime at, @Param("value") Double value, @Param("snapshot") String snapshot);

    /** 通过受限函数恢复规则生成的信号，并递增告警版本。 */
    @Select("SELECT water_ops.rule_signal(#{id},#{at})::text")
    String recover(@Param("id") String id, @Param("at") OffsetDateTime at);

    /** 与规则事件同事务创建站内通知。 */
    @Insert("INSERT INTO water_ops.notification(alarm_id,zone_id,message) VALUES(#{alarm},#{zone},#{message}) ON CONFLICT DO NOTHING")
    int notice(@Param("alarm") String alarm, @Param("zone") String zone, @Param("message") String message);

    /** 读取通知及当前操作者的已读状态。 */
    @Select("SELECT n.id,n.alarm_id AS \"alarmId\",n.zone_id AS \"zoneId\",n.message,n.created_at AS \"createdAt\",r.read_at AS \"readAt\" FROM water_ops.notification n LEFT JOIN water_ops.notification_read r ON r.notification_id=n.id AND r.actor=#{actor} ORDER BY n.id DESC LIMIT 100")
    List<Map<String,Object>> notices(@Param("actor") String actor);

    /** 按用户幂等确认通知已读。 */
    @Insert("INSERT INTO water_ops.notification_read(notification_id,actor) VALUES(#{id},#{actor}) ON CONFLICT DO NOTHING")
    int readNotice(@Param("id") long id, @Param("actor") String actor);

    /** 幂等接收 SCADA 只读遥测。 */
    @Insert("INSERT INTO water_ops.scada_sample(source,event_id,tag_id,value,quality,sampled_at) VALUES(#{source},#{event},#{tag},#{value},#{quality},#{at}) ON CONFLICT DO NOTHING")
    int scada(@Param("source") String source, @Param("event") String event, @Param("tag") String tag, @Param("value") double value, @Param("quality") String quality, @Param("at") OffsetDateTime at);

    /** 检查 SCADA 幂等事件的原始字段。 */
    @Select("SELECT tag_id AS \"tagId\",value,quality,sampled_at AS \"sampledAt\" FROM water_ops.scada_sample WHERE source=#{source} AND event_id=#{event}")
    Map<String,Object> scadaEvent(@Param("source") String source, @Param("event") String event);

    /** 读取标签历史，查询窗口受小时跨度限制。 */
    @Select("SELECT value,quality,sampled_at AS \"sampledAt\",received_at AS \"receivedAt\" FROM water_ops.scada_sample WHERE tag_id=#{id} AND sampled_at<=#{at} AND sampled_at>=#{at}-make_interval(hours=>#{hours}) ORDER BY sampled_at DESC LIMIT 2000")
    List<Map<String,Object>> scadaHistory(@Param("id") String id, @Param("at") OffsetDateTime at, @Param("hours") int hours);

    /** 持久化模型计算输入快照与提交者。 */
    @Insert("INSERT INTO water_ops.model_task(id,model_id,zone_id,status,input,created_by) VALUES(#{id},#{model},#{zone},'running',#{input}::jsonb,#{actor})")
    int task(@Param("id") String id, @Param("model") String model, @Param("zone") String zone, @Param("input") String input, @Param("actor") String actor);

    /** 持久化计算结果或失败原因。 */
    @Update("UPDATE water_ops.model_task SET status=#{status},result=#{result}::jsonb,error=#{error},completed_at=now() WHERE id=#{id}")
    int taskFinish(@Param("id") String id, @Param("status") String status, @Param("result") String result, @Param("error") String error);

    /** 读取最近五十个计算任务，结果随任务持久化。 */
    @Select("SELECT id,model_id AS \"modelId\",zone_id AS \"zoneId\",status,input::text AS input,result::text AS result,error,created_at AS \"createdAt\" FROM water_ops.model_task ORDER BY created_at DESC LIMIT 50")
    List<Map<String,Object>> tasks();

    /** 按分区聚合指定窗口的小时有效样本，空分区也返回零计数。 */
    @Select("SELECT z.zone_id AS \"zoneId\",z.name,count(h.bucket_at) AS \"pointHours\",coalesce(sum(h.valid_samples),0) AS samples,round(min(h.min_mpa),3) AS \"minMpa\",round(max(h.max_mpa),3) AS \"maxMpa\",round(sum(h.avg_mpa*h.valid_samples)/nullif(sum(h.valid_samples),0),3) AS \"avgMpa\",coalesce(sum(h.low_samples),0) AS \"lowSamples\",coalesce(sum(h.high_samples),0) AS \"highSamples\" FROM water_ref.zone z LEFT JOIN water_dws.pressure_hourly h ON h.zone_id=z.zone_id AND h.bucket_at>=#{start} AND h.bucket_at<#{end} GROUP BY z.zone_id,z.name ORDER BY z.zone_id")
    List<Map<String,Object>> report(@Param("start") OffsetDateTime start, @Param("end") OffsetDateTime end);

    /** 持久化管理操作说明，不接受密码或令牌字段。 */
    @Insert("INSERT INTO water_ops.module_audit(actor,action,target,detail) VALUES(#{actor},#{action},#{target},#{detail}::jsonb)")
    int audit(@Param("actor") String actor, @Param("action") String action, @Param("target") String target, @Param("detail") String detail);

    /** 读取最近一百条管理审计，管理员专用。 */
    @Select("SELECT id,actor,action,target,detail::text AS detail,operated_at AS \"operatedAt\" FROM water_ops.module_audit ORDER BY id DESC LIMIT 100")
    List<Map<String,Object>> audits();

    /** 读取告警人工处置时间线。 */
    @Select("SELECT actor,from_workflow AS \"fromWorkflow\",to_workflow AS \"toWorkflow\",owner,note,version,operated_at AS \"operatedAt\" FROM water_ops.alarm_action WHERE alarm_id=#{id} ORDER BY version")
    List<Map<String,Object>> alarmActions(@Param("id") String id);
    /** 在视野内查询本地 PostGIS 要素，最多返回五百条，并保留服务端分区过滤字段。 */
    @Select("SELECT point_id AS id,zone_id AS \"zoneId\",jsonb_build_object('type','Feature','id',point_id,'properties',jsonb_build_object('name',name,'zoneId',zone_id),'geometry',ST_AsGeoJSON(location)::jsonb)::text AS feature FROM water_ref.monitoring_point WHERE #{kind}='points' AND location && ST_MakeEnvelope(#{west},#{south},#{east},#{north},4326) UNION ALL SELECT pipe_id,zone_id,jsonb_build_object('type','Feature','id',pipe_id,'properties',jsonb_build_object('diameter',diameter_mm,'zoneId',zone_id),'geometry',ST_AsGeoJSON(geometry)::jsonb)::text FROM water_ref.pipe_segment WHERE #{kind}='pipes' AND geometry && ST_MakeEnvelope(#{west},#{south},#{east},#{north},4326) UNION ALL SELECT zone_id,zone_id,jsonb_build_object('type','Feature','id',zone_id,'properties',jsonb_build_object('name',name),'geometry',ST_AsGeoJSON(boundary)::jsonb)::text FROM water_ref.zone WHERE #{kind}='zones' AND boundary && ST_MakeEnvelope(#{west},#{south},#{east},#{north},4326) LIMIT 500")
    List<Map<String,Object>> features(@Param("kind") String kind,@Param("west") double west,@Param("south") double south,@Param("east") double east,@Param("north") double north);
    /** 导入经过校验的 WGS84 点位，新对象使用保守默认阈值。 */
    @Insert("INSERT INTO water_ref.monitoring_point(point_id,name,zone_id,location) VALUES(#{id},#{name},#{zone},ST_SetSRID(ST_GeomFromGeoJSON(#{geometry}),4326)) ON CONFLICT DO NOTHING")
    int importPoint(@Param("id") String id,@Param("name") String name,@Param("zone") String zone,@Param("geometry") String geometry);
    /** 导入 WGS84 管段，不覆盖已有资产或历史。 */
    @Insert("INSERT INTO water_ref.pipe_segment(pipe_id,zone_id,diameter_mm,material,geometry) VALUES(#{id},#{zone},#{diameter},#{material},ST_SetSRID(ST_GeomFromGeoJSON(#{geometry}),4326)) ON CONFLICT DO NOTHING")
    int importPipe(@Param("id") String id,@Param("zone") String zone,@Param("diameter") int diameter,@Param("material") String material,@Param("geometry") String geometry);
    /** 为新增测点初始化低压、高压和缺测规则，不覆盖已有配置。 */
    @Insert("INSERT INTO water_ops.alarm_rule(id,point_id,type,threshold,recovery,duration_seconds) SELECT 'LOW-'||point_id,point_id,'low',low_limit_mpa,low_limit_mpa+0.02,120 FROM water_ref.monitoring_point WHERE point_id=#{id} UNION ALL SELECT 'HIGH-'||point_id,point_id,'high',high_limit_mpa,high_limit_mpa-0.03,60 FROM water_ref.monitoring_point WHERE point_id=#{id} UNION ALL SELECT 'OFF-'||point_id,point_id,'offline',freshness_seconds,0,0 FROM water_ref.monitoring_point WHERE point_id=#{id} ON CONFLICT DO NOTHING")
    int pointRules(@Param("id") String id);
    /** 按业务快照读取每个标签的最新遥测，质量与时间均保留。 */
    @Select("SELECT t.id,t.zone_id AS \"zoneId\",s.value,s.quality,s.sampled_at AS \"sampledAt\" FROM water_ops.module_record t LEFT JOIN LATERAL (SELECT value,quality,sampled_at FROM water_ops.scada_sample WHERE tag_id=t.id AND sampled_at<=#{at} ORDER BY sampled_at DESC,received_at DESC LIMIT 1) s ON true WHERE t.kind='tag' ORDER BY t.id")
    List<Map<String,Object>> scadaLatest(@Param("at") OffsetDateTime at);
    /** 在新生效时刻结束现有设备绑定，历史区间和历史样本不修改。 */
    @Update("UPDATE water_ref.device_binding SET valid_to=#{at} WHERE source=#{source} AND device_id=#{device} AND valid_from<#{at} AND (valid_to IS NULL OR valid_to>#{at})")
    int closeBinding(@Param("source") String source,@Param("device") String device,@Param("at") OffsetDateTime at);
    /** 查询设备在指定时刻的绑定点，用于转移前校验旧分区权限。 */
    @Select("SELECT point_id FROM water_ref.device_binding WHERE source=#{source} AND device_id=#{device} AND valid_from<#{at} AND (valid_to IS NULL OR valid_to>#{at})")
    List<String> boundPoints(@Param("source") String source,@Param("device") String device,@Param("at") OffsetDateTime at);
}
