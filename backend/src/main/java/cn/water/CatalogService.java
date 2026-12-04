package cn.water;

import cn.water.mapper.OperationsMapper;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static cn.water.ModuleSupport.*;

/** 资产、设备、站点、GIS 图层、模型及工单台账，所有修改均校验角色和版本。 */
@Service
public class CatalogService {
    /** 台账数据访问。 */
    private final OperationsMapper mapper;
    /** JSON 与通用参数校验。 */
    private final ModuleSupport support;
    /** 原有水务查询服务，提供分区和告警关联校验。 */
    private final WaterService water;
    /** 可管理台账类型白名单。 */
    private static final Set<String> KINDS=Set.of("device","station","tag","layer","model","workorder");

    /** 注入台账与业务查询依赖。 */
    public CatalogService(OperationsMapper mapper,ModuleSupport support,WaterService water) { this.mapper=mapper;this.support=support;this.water=water; }
    /** 校验台账类型，避免未知路径变成无约束数据存储。 */
    private void kind(String kind) { if(!KINDS.contains(kind)) throw missing(); }
    /** 列出当前身份可访问的台账，JSON 文档解析后返回。 */
    public List<Map<String,Object>> list(String kind,AccessService.Actor actor) {
        kind(kind);
        return scope(mapper.records(kind),actor).stream().map(this::decode).toList();
    }
    /** 读取一个已授权对象。 */
    public Map<String,Object> get(String kind,String id,AccessService.Actor actor) {
        kind(kind);Map<String,Object> row=mapper.record(kind,id);if(row==null)throw missing();actor.checkZone(zone(row));return decode(row);
    }
    /** 转换数据库 JSON 文档，保留编号、分区和版本。 */
    private Map<String,Object> decode(Map<String,Object> row) {
        Map<String,Object> copy=new LinkedHashMap<>(row);copy.put("data",support.object((String)row.get("data")));return copy;
    }
    /** 返回记录内业务字段，供同模块服务调用。 */
    @SuppressWarnings("unchecked")
    public Map<String,Object> fields(Map<String,Object> row) { return (Map<String,Object>)row.get("data"); }
    /** 保存新增或现有台账；工单可由操作员维护，其他配置需管理员。 */
    @Transactional
    public Map<String,Object> save(String kind,String id,String zoneId,Map<String,Object> data,Long version,AccessService.Actor actor) {
        kind(kind);actor.require(kind.equals("workorder")?"operator":"admin");
        if(!id.matches("[A-Za-z0-9_-]{1,64}"))throw bad("编号只允许字母、数字、下划线和短横线，最长 64 位");
        Map<String,Object> previous=mapper.record(kind,id);
        if(previous!=null)actor.checkZone(zone(previous));
        actor.checkZone(zoneId);
        if(!kind.equals("layer") && zoneId==null)throw bad("请选择所属分区");
        if(zoneId!=null && water.zones().stream().noneMatch(zone->zoneId.equals(zone.get("id"))))throw bad("分区不存在");
        validate(kind,data,zoneId,previous,actor);
        if(previous==null){if(version!=null)throw missing();updated(mapper.insertRecord(kind,id,zoneId,support.encode(data)));}
        else {if(version==null||version<0)throw bad("更新必须携带 version");updated(mapper.updateRecord(kind,id,zoneId,support.encode(data),version));}
        mapper.audit(actor.username(),kind+".save",id,support.encode(Map.of("version",version==null?0:version+1)));
        return get(kind,id,actor);
    }
    /** 按类型检查必要字段与引用关系，拒绝伪造跨分区关联。 */
    private void validate(String kind,Map<String,Object> data,String zone,Map<String,Object> previous,AccessService.Actor actor) {
        text(data,"name",100);
        switch(kind) {
            case "device" -> { point(text(data,"pointId",64),zone,actor);text(data,"source",64);text(data,"protocol",30);flag(data,"enabled"); }
            case "station" -> { text(data,"adapter",40);flag(data,"enabled"); }
            case "tag" -> {
                Map<String,Object> station=get("station",text(data,"stationId",64),actor);
                if(!Objects.equals(zone,zone(station)))throw bad("标签和站点必须属于同一分区");
                text(data,"unit",20);flag(data,"enabled");
                if(data.get("pointId") instanceof String id&&!id.isBlank())point(id,zone,actor);
            }
            case "layer" -> {
                String service=text(data,"service",20);text(data,"typeName",100);flag(data,"enabled");
                if(!Set.of("local","wms").contains(service))throw bad("图层仅支持 local 或 wms");
                if(service.equals("local")&&!Set.of("points","pipes","zones").contains(data.get("typeName")))throw bad("未知本地图层");
                if(service.equals("wms")) {
                    try { java.net.URI uri=java.net.URI.create(text(data,"url",500));
                        if(!Set.of("http","https").contains(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null||uri.getFragment()!=null||uri.getQuery()!=null)throw bad("WMS 地址应为不含查询参数、密码或片段的 HTTP 服务地址");
                    }catch(IllegalArgumentException error){throw bad("WMS 地址无效");}
                }
            }
            case "model" -> {
                HydraulicSolver.validate(data);
                for(Object item:(List<?>)data.get("nodes")) {
                    if(!(item instanceof Map<?,?> node))throw bad("模型节点格式无效");
                    point((String)node.get("id"),zone,actor);
                }
            }
            case "workorder" -> {
                String status=text(data,"status",20);if(!Set.of("open","assigned","working","done").contains(status))throw bad("工单状态无效");
                text(data,"owner",50);text(data,"note",500);
                String alarmId=text(data,"alarmId",100);
Map<String,Object> alarm=mapper.alarmById(alarmId);if(alarm==null)throw missing();
                point((String)alarm.get("pointId"),zone,actor);
                if(previous!=null) {
                    Map<String,Object> before=support.object((String)previous.get("data"));String old=(String)before.get("status");
                    if(!Objects.equals(before.get("alarmId"),alarmId))throw bad("已有工单不能更换关联告警");
                    List<String> order=List.of("open","assigned","working","done");
                    if(order.indexOf(status)<order.indexOf(old)||order.indexOf(status)>order.indexOf(old)+1)throw bad("工单必须逐步流转，已完成不能重开");
                } else if(!status.equals("open"))throw bad("新工单应从 open 开始");
            }
            default -> throw missing();
        }
    }
    /** 查询并校验测点所在分区，包括停用测点。 */
    Map<String,Object> point(String id,String expectedZone,AccessService.Actor actor) {
        Map<String,Object> point=mapper.assets().stream().filter(row->id.equals(row.get("id"))).findFirst().orElseThrow(ModuleSupport::missing);
        actor.checkZone(zone(point));if(expectedZone!=null&&!expectedZone.equals(zone(point)))throw bad("测点与对象分区不一致");return point;
    }
    /** 修改测点基础属性，不重写历史样本中的原始归属。 */
    @Transactional
    public void savePoint(String id,Map<String,Object> data,AccessService.Actor actor) {
        actor.require("admin");point(id,null,actor);
        updated(mapper.point(id,text(data,"name",100),flag(data,"enabled"),number(data,"longitude",-180,180),number(data,"latitude",-85,85),version(data)));
        mapper.audit(actor.username(),"point.update",id,"{}");
    }
    /** 修改管段属性并检查版本。 */
    @Transactional
    public void savePipe(String id,Map<String,Object> data,AccessService.Actor actor) {
        actor.require("admin");Map<String,Object> pipe=mapper.assetPipes().stream().filter(row->id.equals(row.get("id"))).findFirst().orElseThrow(ModuleSupport::missing);actor.checkZone(zone(pipe));
        double diameter=number(data,"diameter",10,3000);if(diameter!=Math.rint(diameter))throw bad("口径必须为整数毫米");
        updated(mapper.pipe(id,(int)diameter,text(data,"material",50),version(data)));mapper.audit(actor.username(),"pipe.update",id,"{}");
    }
    /** 从当前或未来时刻切换设备测点，结束旧映射，不追溯变更已有样本归属。 */
    @Transactional
    public void transfer(Map<String,Object> data,AccessService.Actor actor) {
        actor.require("admin");String source=text(data,"source",64),device=text(data,"deviceId",64),id=text(data,"pointId",64);
        point(id,null,actor);var at=time(text(data,"validFrom",50));
        if(at.isBefore(java.time.OffsetDateTime.now().minusSeconds(5)))throw bad("设备转移只能从当前或未来时刻生效");
        mapper.lock("binding:"+source+":"+device);List<String> old=mapper.boundPoints(source,device,at);
        if(old.size()!=1||mapper.bindingOverlap(source,device,at)!=1)throw bad("旧绑定不存在或存在重叠、未来绑定");
        point(old.getFirst(),null,actor);updated(mapper.closeBinding(source,device,at));mapper.binding(source,device,id,at);
        mapper.audit(actor.username(),"device.transfer",device,support.encode(Map.of("pointId",id,"effectiveFrom",at.toString())));
    }
    /** 为新设备登记有效期映射；已有重叠绑定返回冲突，不篡改历史。 */
    @Transactional
    public void bind(Map<String,Object> data,AccessService.Actor actor) {
        actor.require("admin");String source=text(data,"source",64),device=text(data,"deviceId",64),id=text(data,"pointId",64);
        point(id,null,actor);var at=time(text(data,"validFrom",50));
        mapper.lock("binding:"+source+":"+device);
        if(mapper.bindingOverlap(source,device,at)>0)throw bad("设备有效期存在重叠，请使用新设备编号或先结束原绑定");
        mapper.binding(source,device,id,at);mapper.audit(actor.username(),"device.bind",device,support.encode(Map.of("pointId",id)));
    }
}
