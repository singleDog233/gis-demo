package cn.water;

import cn.water.mapper.OperationsMapper;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static cn.water.ModuleSupport.*;

/** HTTP 数据适配器：IoT 原始报文与 SCADA 只读标签接入，不调用远程控制。 */
@Service
public class IntegrationService {
    /** 接入报文与 SCADA 存储。 */
    private final OperationsMapper mapper;
    /** 台账及引用校验。 */
    private final CatalogService catalog;
    /** 规则计算入口。 */
    private final RuleService rules;
    /** JSON 编解码支持。 */
    private final ModuleSupport support;
    /** 注入接入链路依赖。 */
    public IntegrationService(OperationsMapper mapper,CatalogService catalog,RuleService rules,ModuleSupport support){this.mapper=mapper;this.catalog=catalog;this.rules=rules;this.support=support;}
    /** 接收一条 IoT 报文，检测重复与内容冲突，再清洗和执行规则。 */
    @Transactional
    public Map<String,Object> ingest(String source,String event,Map<String,Object> payload,AccessService.Actor actor) {
        actor.require("admin");if(!actor.zones().isEmpty())throw bad("采集接入需全市范围管理员");
        if(!source.matches("[A-Za-z0-9_-]{1,64}")||!event.matches("[A-Za-z0-9_.:-]{1,100}"))throw bad("来源或事件编号格式不正确");
        String encoded=support.encode(payload);if(encoded.length()>16000)throw bad("单条报文不能超过 16000 字符");
        mapper.lock("ingest:"+source+":"+event);
        String old=mapper.payload(source,event);
        if(old!=null&&!support.object(old).equals(payload))throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,"事件编号已存在但内容不同");
        int inserted=old==null?mapper.ingest(source,event,encoded):0;
        OffsetDateTime now=OffsetDateTime.now(java.time.ZoneOffset.UTC);
        mapper.process(now);
        Map<String,Object> result=new LinkedHashMap<>();result.put("inserted",inserted);result.put("duplicate",inserted==0);result.put("rules",rules.evaluate(now,actor));
        result.put("message","已按服务器当前时间清洗；演示大屏仍使用固定快照，实时展示需 WATER_MODE=live");
        mapper.audit(actor.username(),"iot.receive",source+":"+event,support.encode(Map.of("inserted",inserted)));
        return result;
    }
    /** 重新处理等待绑定的报文，复用幂等清洗链路。 */
    @Transactional
    public Map<String,Object> retry(AccessService.Actor actor) {
        actor.require("admin");if(!actor.zones().isEmpty())throw bad("接入重试需全市范围管理员");
        OffsetDateTime now=OffsetDateTime.now(java.time.ZoneOffset.UTC);mapper.process(now);return rules.evaluate(now,actor);
    }
    /** 接收标签遥测，只允许台账中启用的标签和站点。 */
    @Transactional
    public Map<String,Object> scada(Map<String,Object> body,AccessService.Actor actor) {
        actor.require("admin");String tag=text(body,"tagId",64),source=text(body,"source",64),event=text(body,"eventId",100),quality=text(body,"quality",10);
        if(!Set.of("GOOD","BAD").contains(quality))throw bad("quality 只能为 GOOD 或 BAD");
        Map<String,Object> record=catalog.get("tag",tag,actor),fields=catalog.fields(record);
        if(!Boolean.TRUE.equals(fields.get("enabled")))throw bad("标签已停用");
        Map<String,Object> station=catalog.fields(catalog.get("station",(String)fields.get("stationId"),actor));
        if(!Boolean.TRUE.equals(station.get("enabled")))throw bad("站点已停用");
        double value=number(body,"value",-1000000,1000000);OffsetDateTime at=time(text(body,"sampledAt",50));
        mapper.lock("scada:"+source+":"+event);Map<String,Object> old=mapper.scadaEvent(source,event);
        if(old!=null&&(!tag.equals(old.get("tagId"))||!quality.equals(old.get("quality"))||Double.compare(value,((Number)old.get("value")).doubleValue())!=0||!at.toInstant().equals(RuleService.timestamp(old.get("sampledAt")).toInstant())))
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,"SCADA 事件号已存在且内容不同");
        int count=old==null?mapper.scada(source,event,tag,value,quality,at):0;
        mapper.audit(actor.username(),"scada.receive",tag,"{}");return Map.of("inserted",count,"duplicate",count==0,"readOnly",true);
    }
}
