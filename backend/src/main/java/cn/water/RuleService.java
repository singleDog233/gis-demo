package cn.water;

import cn.water.mapper.OperationsMapper;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static cn.water.ModuleSupport.*;

/** 规则配置、持久化判定状态、告警信号恢复与通知。 */
@Service
public class RuleService {
    /** 规则、样本、状态和告警数据访问。 */
    private final OperationsMapper mapper;
    /** 统一业务时刻与水务查询。 */
    private final WaterService water;
    /** JSON 编码和字段校验。 */
    private final ModuleSupport support;
    /** 注入规则运行依赖。 */
    public RuleService(OperationsMapper mapper,WaterService water,ModuleSupport support){this.mapper=mapper;this.water=water;this.support=support;}
    /** 在受限范围内更新阈值和持续时间，并同步测点展示阈值。 */
    @Transactional
    public void save(String id,Map<String,Object> data,AccessService.Actor actor) {
        actor.require("admin");mapper.lock("rules");
        Map<String,Object> rule=mapper.rules().stream().filter(row->id.equals(row.get("id"))).findFirst().orElseThrow(ModuleSupport::missing);actor.checkZone(zone(rule));
        String type=(String)rule.get("type");double threshold=number(data,"threshold",0,type.equals("offline")?86400:1.99),recovery=number(data,"recovery",0,1.99);
        double seconds=number(data,"durationSeconds",0,3600);if(seconds!=Math.rint(seconds))throw bad("持续秒数必须为整数");int duration=(int)seconds;
        if(type.equals("low")&&recovery<=threshold||type.equals("high")&&recovery>=threshold||type.equals("offline")&&threshold<60)throw bad("恢复迟滞或缺测阈值不合理");
        Map<String,Object> point=mapper.assets().stream().filter(row->row.get("id").equals(rule.get("pointId"))).findFirst().orElseThrow(ModuleSupport::missing);
        if(type.equals("low")&&(threshold>=((Number)point.get("highLimit")).doubleValue()||threshold<=-0.1)||type.equals("high")&&(threshold<=((Number)point.get("lowLimit")).doubleValue()))throw bad("低压阈值必须小于高压阈值");
        Map<String,Object> state=mapper.state(id);
        if(state!=null&&state.get("alarmId")!=null)throw bad("规则信号活动中，请先恢复后再变更规则");
        updated(mapper.rule(id,threshold,recovery,duration,flag(data,"enabled"),version(data)));
        mapper.pointThreshold((String)rule.get("pointId"),type,threshold);
        mapper.audit(actor.username(),"rule.update",id,"{}");
    }
    /** 使用业务截止时刻串行计算全部规则，前端动作与定时任务复用此事务入口。 */
    @Transactional
    public Map<String,Object> evaluate(OffsetDateTime at,AccessService.Actor actor) {
actor.require("admin");if(at.isAfter(OffsetDateTime.now()))throw bad("规则计算不能使用未来时刻");mapper.lock("rules");int created=0,recovered=0,skipped=0;
        Map<String,Map<String,Object>> points=new HashMap<>();mapper.assets().forEach(point->points.put((String)point.get("id"),point));
        List<Map<String,Object>> existingAlarms=water.alarms();
        for(Map<String,Object> rule:mapper.rules()) {
            if(!actor.sees(zone(rule))||!Boolean.TRUE.equals(rule.get("enabled")))continue;
            Map<String,Object> point=points.get(rule.get("pointId"));if(point==null||!Boolean.TRUE.equals(point.get("enabled")))continue;
            String id=(String)rule.get("id"),type=(String)rule.get("type");Map<String,Object> state=mapper.state(id);
            if(state!=null&&timestamp(state.get("evaluatedAt")).isAfter(at)){skipped++;continue;}
            String alarm=state==null?null:(String)state.get("alarmId");
            if(state==null) {
                alarm=existingAlarms.stream().filter(event->Objects.equals(event.get("pointId"),rule.get("pointId"))&&type.equals(event.get("type"))&&"active".equals(event.get("signal"))&&!timestamp(event.get("startedAt")).isAfter(at))
                    .map(event->(String)event.get("id")).findFirst().orElse(null);
                if(alarm!=null)mapper.stateSave(id,alarm,at,"{}");
            }
            int freshness=((Number)point.get("freshnessSeconds")).intValue(),duration=((Number)rule.get("durationSeconds")).intValue();
            double threshold=((Number)rule.get("threshold")).doubleValue(),recovery=((Number)rule.get("recovery")).doubleValue();
            int lookback=Math.max(freshness+duration+600,type.equals("offline")?(int)threshold+600:7200);
            List<RuleEngine.Sample> samples=mapper.evidence((String)rule.get("pointId"),at,lookback).stream().map(row->new RuleEngine.Sample(timestamp(row.get("at")),((Number)row.get("value")).doubleValue(),"GOOD".equals(row.get("quality")))).toList();
            RuleEngine.Decision decision=RuleEngine.evaluate(type,threshold,recovery,duration,freshness,samples,at,alarm!=null);
            if(decision.trigger()) {
                alarm="RULE-"+UUID.randomUUID();
                Map<String,Object> snapshot=new LinkedHashMap<>(rule);snapshot.put("thresholdMpa",type.equals("offline")?null:threshold);
                mapper.alarm(alarm,(String)rule.get("pointId"),type,at,decision.value(),support.encode(snapshot));
                mapper.notice(alarm,zone(rule),point.get("name")+" · "+type+" 规则触发");created++;
            }else if(decision.recover()){mapper.recover(alarm,at);alarm=null;recovered++;}
            mapper.stateSave(id,alarm,at,support.encode(decision));
        }
        mapper.audit(actor.username(),"rules.evaluate",at.toString(),support.encode(Map.of("created",created,"recovered",recovered,"skipped",skipped)));
        return Map.of("asOf",at,"created",created,"recovered",recovered,"skipped",skipped);
    }
    /** 数据库时间对象统一转为 OffsetDateTime，兼容 PostgreSQL 驱动表示。 */
    static OffsetDateTime timestamp(Object value) {
        if(value instanceof OffsetDateTime time)return time;
        if(value instanceof java.sql.Timestamp time)return time.toInstant().atOffset(java.time.ZoneOffset.UTC);
        return OffsetDateTime.parse(value.toString());
    }
}
