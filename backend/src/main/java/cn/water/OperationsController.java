package cn.water;

import cn.water.mapper.OperationsMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import static cn.water.ModuleSupport.*;

/** 业务工作台 API，所有业务读取均鉴权并按服务器身份过滤分区。 */
@RestController
@RequestMapping("/api/ops")
public class OperationsController {
    /** 身份认证与会话。 */
    private final AccessService access;
    /** 资产与各类台账。 */
    private final CatalogService catalog;
    /** 数据库查询与审计。 */
    private final OperationsMapper mapper;
    /** 规则配置与执行。 */
    private final RuleService rules;
    /** IoT 和 SCADA 接入适配器。 */
    private final IntegrationService integration;
    /** 水力计算任务。 */
    private final ModelService models;
    /** 原有监测查询。 */
    private final WaterService water;
    /** JSON 支持。 */
    private final ModuleSupport support;
    /** WGS84 点线资产导入服务。 */
    private final GisImportService gisImport;
    /** 注入模块服务。 */
    public OperationsController(AccessService access,CatalogService catalog,OperationsMapper mapper,RuleService rules,IntegrationService integration,ModelService models,WaterService water,ModuleSupport support,GisImportService gisImport) {
        this.access=access;this.catalog=catalog;this.mapper=mapper;this.rules=rules;this.integration=integration;this.models=models;this.water=water;this.support=support;this.gisImport=gisImport;
    }
    /** 登录请求：username 登录名，password 明文仅用于本次认证，不记录日志。 */
    public record Login(@NotBlank @Size(max=50) String username,@NotBlank @Size(max=128) String password) {}
    /** 台账请求：zoneId 所属分区，data 类型字段，version 为更新时必填的旧版本。 */
    public record Entry(@Size(max=64) String zoneId,@NotNull Map<String,Object> data,@PositiveOrZero Long version) {}
    /** IoT 接入请求：来源与事件构成幂等键，payload 保留原始字段。 */
    public record Message(@NotBlank @Size(max=64) String source,@NotBlank @Size(max=100) String eventId,@NotNull Map<String,Object> payload) {}
    /** 新账号请求：zones 空列表表示全市；仅管理员可创建账号。 */
    public record NewUser(@NotBlank @Pattern(regexp="[A-Za-z0-9_-]{3,50}") String username,
        @NotBlank @Size(max=50) String displayName,@NotBlank @Size(min=10,max=128) String password,
        @NotBlank @Pattern(regexp="admin|operator|viewer") String role,@NotNull @Size(max=100) List<@NotBlank String> zones) {}

    /** 密码登录，返回八小时会话，客户端仅保存在内存。 */
    @PostMapping("/auth/login")
    public Map<String,Object> login(@Valid @RequestBody Login login){return access.login(login.username(),login.password());}
    /** 查询当前身份及授权分区。 */
    @GetMapping("/auth/me")
    public AccessService.Actor me(@RequestHeader(value="Authorization",defaultValue="") String auth){return access.authenticate(auth);}
    /** 注销当前会话。 */
    @PostMapping("/auth/logout")
    public Map<String,Object> logout(@RequestHeader(value="Authorization",defaultValue="") String auth){access.logout(auth);return Map.of("loggedOut",true);}

    /** 汇集工作台可见数据，敏感接入和用户信息只对全市管理员返回。 */
    @GetMapping("/workspace")
    public Map<String,Object> workspace(@RequestHeader(value="Authorization",defaultValue="") String auth) {
        var actor=access.authenticate(auth);Map<String,Object> result=new LinkedHashMap<>();result.put("actor",actor);result.put("asOf",water.asOf());
        result.put("zones",water.zones().stream().filter(row->actor.sees((String)row.get("id"))).toList());
        result.put("points",scope(mapper.assets(),actor));result.put("pipes",scope(mapper.assetPipes(),actor));result.put("rules",scope(mapper.rules(),actor));
        for(String kind:List.of("device","station","tag","layer","model","workorder"))result.put(kind,catalog.list(kind,actor));
result.put("tasks",models.tasks(actor));result.put("notifications",scope(mapper.notices(actor.username()),actor));
        result.put("alarms",scope(mapper.recentAlarms(),actor));
        result.put("scada",scope(mapper.scadaLatest(water.asOf()),actor));
        boolean fullAdmin=actor.role().equals("admin")&&actor.zones().isEmpty();
        result.put("messages",fullAdmin?mapper.messages():List.of());result.put("bindings",fullAdmin?mapper.bindings():List.of());
        result.put("users",fullAdmin?mapper.users():List.of());result.put("audit",fullAdmin?mapper.audits():List.of());return result;
    }
    /** 查询指定台账类型。 */
    @GetMapping("/catalog/{kind}")
    public List<Map<String,Object>> list(@PathVariable String kind,@RequestHeader(value="Authorization",defaultValue="") String auth){return catalog.list(kind,access.authenticate(auth));}
    /** 新建或带版本更新台账。 */
    @PutMapping("/catalog/{kind}/{id}")
    public Map<String,Object> save(@PathVariable String kind,@PathVariable String id,@Valid @RequestBody Entry entry,@RequestHeader(value="Authorization",defaultValue="") String auth) {
        return catalog.save(kind,id,entry.zoneId(),entry.data(),entry.version(),access.authenticate(auth));
    }
    /** 修改测点基本资料。 */
    @PatchMapping("/assets/points/{id}")
    public Map<String,Object> point(@PathVariable String id,@RequestBody Map<String,Object> body,@RequestHeader(value="Authorization",defaultValue="") String auth){catalog.savePoint(id,body,access.authenticate(auth));return Map.of("saved",true);}
    /** 修改管段口径和管材。 */
    @PatchMapping("/assets/pipes/{id}")
    public Map<String,Object> pipe(@PathVariable String id,@RequestBody Map<String,Object> body,@RequestHeader(value="Authorization",defaultValue="") String auth){catalog.savePipe(id,body,access.authenticate(auth));return Map.of("saved",true);}
    /** 为新设备登记绑定，历史映射不覆盖。 */
    @PostMapping("/bindings")
    public Map<String,Object> bind(@RequestBody Map<String,Object> body,@RequestHeader(value="Authorization",defaultValue="") String auth){catalog.bind(body,access.authenticate(auth));return Map.of("saved",true);}
    /** 从当前时刻转移设备绑定，不重新归属历史样本。 */
    @PostMapping("/bindings/transfer")
    public Map<String,Object> transfer(@RequestBody Map<String,Object> body,@RequestHeader(value="Authorization",defaultValue="") String auth){catalog.transfer(body,access.authenticate(auth));return Map.of("saved",true);}
    /** 接收 IoT HTTP 回调；幂等、清洗与规则执行共用事务。 */
    @PostMapping("/iot/messages")
    public Map<String,Object> ingest(@Valid @RequestBody Message body,@RequestHeader(value="Authorization",defaultValue="") String auth){return integration.ingest(body.source(),body.eventId(),body.payload(),access.authenticate(auth));}
    /** 重试等待映射或未处理报文。 */
    @PostMapping("/iot/retry")
    public Map<String,Object> retry(@RequestHeader(value="Authorization",defaultValue="") String auth){return integration.retry(access.authenticate(auth));}
    /** 修改规则阈值、恢复值、持续时间和启用状态。 */
    @PatchMapping("/rules/{id}")
    public Map<String,Object> rule(@PathVariable String id,@RequestBody Map<String,Object> body,@RequestHeader(value="Authorization",defaultValue="") String auth){rules.save(id,body,access.authenticate(auth));return Map.of("saved",true);}
    /** 指定截止时刻或使用当前业务快照执行规则，禁止向未来或已计算时刻之前回退。 */
    @PostMapping("/rules/evaluate")
    public Map<String,Object> evaluate(@RequestBody(required=false) Map<String,Object> body,@RequestHeader(value="Authorization",defaultValue="") String auth) {
        OffsetDateTime at=body!=null&&body.get("asOf") instanceof String text?time(text):water.asOf();return rules.evaluate(at,access.authenticate(auth));
    }
    /** 接收 SCADA 标签遥测，不提供控制写入端点。 */
    @PostMapping("/scada/samples")
    public Map<String,Object> scada(@RequestBody Map<String,Object> body,@RequestHeader(value="Authorization",defaultValue="") String auth){return integration.scada(body,access.authenticate(auth));}
    /** 查询指定标签最近 1–168 小时的遥测。 */
    @GetMapping("/scada/tags/{id}/history")
    public Map<String,Object> scadaHistory(@PathVariable String id,@RequestParam(defaultValue="24") int hours,@RequestHeader(value="Authorization",defaultValue="") String auth) {
        if(hours<1||hours>168)throw bad("查询范围应为 1–168 小时");catalog.get("tag",id,access.authenticate(auth));return Map.of("samples",mapper.scadaHistory(id,water.asOf(),hours),"asOf",water.asOf());
    }
    /** 导入 WGS84 点线资产，限制批量大小并原子校验。 */
    @PostMapping("/gis/import")
    public Map<String,Object> importFeatures(@RequestBody Map<String,Object> body,@RequestHeader(value="Authorization",defaultValue="") String auth) {
        return gisImport.ingest(body,access.authenticate(auth));
    }
    /** PostGIS 视野查询，WGS84 bbox 按 west,south,east,north 提供。 */
    @GetMapping("/gis/features")
    public Map<String,Object> features(@RequestParam String layer,@RequestParam String bbox,@RequestHeader(value="Authorization",defaultValue="") String auth) {
        var actor=access.authenticate(auth);Map<String,Object> fields=catalog.fields(catalog.get("layer",layer,actor));
        if(!Boolean.TRUE.equals(fields.get("enabled"))||!"local".equals(fields.get("service")))throw bad("本接口只查询启用的本地图层");
        double[] extent=extent(bbox);var rows=scope(mapper.features((String)fields.get("typeName"),extent[0],extent[1],extent[2],extent[3]),actor);
        return Map.of("type","FeatureCollection","features",rows.stream().map(row->support.object((String)row.get("feature"))).toList(),"limit",500,"possiblyTruncated",rows.size()==500);
    }
    /** 生成 GeoServer WMS 1.1.1 请求配置，服务端不抓取用户指定地址。 */
    @GetMapping("/gis/layers/{id}/wms")
    public Map<String,Object> wms(@PathVariable String id,@RequestParam String bbox,@RequestHeader(value="Authorization",defaultValue="") String auth) {
        Map<String,Object> fields=catalog.fields(catalog.get("layer",id,access.authenticate(auth)));if(!"wms".equals(fields.get("service"))||!Boolean.TRUE.equals(fields.get("enabled")))throw bad("该图层不是启用的 WMS 图层");
        double[] bounds=extent(bbox);
        String url=(String)fields.get("url");
        String query="?SERVICE=WMS&VERSION=1.1.1&REQUEST=GetMap&FORMAT=image%2Fpng&TRANSPARENT=true&SRS=EPSG%3A4326&WIDTH=1024&HEIGHT=768&STYLES=&LAYERS="+URLEncoder.encode((String)fields.get("typeName"),StandardCharsets.UTF_8)+"&BBOX="+bounds[0]+","+bounds[1]+","+bounds[2]+","+bounds[3];
        return Map.of("url",url+query,"projection","EPSG:4326","external",true);
    }
    /** 检查视野数值、范围和面积，限制全量下载。 */
    private double[] extent(String bbox) {
        try {String[] parts=bbox.split(",");if(parts.length!=4)throw bad("bbox 必须有四个数值");double[] values=Arrays.stream(parts).mapToDouble(Double::parseDouble).toArray();
            for(double value:values)if(!Double.isFinite(value))throw bad("bbox 必须为有限数值");
            if(values[0]<-180||values[2]>180||values[1]<-85||values[3]>85||values[0]>=values[2]||values[1]>=values[3]||(values[2]-values[0])*(values[3]-values[1])>4)throw bad("视野范围无效或过大");return values;
        }catch(NumberFormatException error){throw bad("bbox 数值格式不正确");}
    }
    /** 提交工况，结果落库，可在后续访问中查看。 */
    @PostMapping("/models/{id}/tasks")
    public Map<String,Object> model(@PathVariable String id,@RequestBody Map<String,Object> scenario,@RequestHeader(value="Authorization",defaultValue="") String auth){return models.run(id,scenario,access.authenticate(auth));}
    /** 查询持久化计算任务。 */
    @GetMapping("/model-tasks")
    public List<Map<String,Object>> tasks(@RequestHeader(value="Authorization",defaultValue="") String auth){return models.tasks(access.authenticate(auth));}
    /** 聚合小时统计；开始结束须对齐 UTC 整点，最长三十一天，避免部分小时口径歧义。 */
    @GetMapping("/reports/pressure")
    public Map<String,Object> report(@RequestParam String start,@RequestParam String end,@RequestHeader(value="Authorization",defaultValue="") String auth) {
        var actor=access.authenticate(auth);OffsetDateTime from=time(start),to=time(end);
        if(!from.isBefore(to)||java.time.Duration.between(from,to).toHours()>744||from.toEpochSecond()%3600!=0||to.toEpochSecond()%3600!=0||from.getNano()!=0||to.getNano()!=0)throw bad("报表窗口需对齐整点，且为 1 小时至 31 天");
        return Map.of("start",from,"end",to,"granularity","hour","rows",scope(mapper.report(from,to),actor));
    }
    /** 逐用户确认站内通知，不影响其他操作员的已读状态。 */
    @PostMapping("/notifications/{id}/read")
    public Map<String,Object> read(@PathVariable long id,@RequestHeader(value="Authorization",defaultValue="") String auth) {
        var actor=access.authenticate(auth);scope(mapper.notices(actor.username()),actor).stream().filter(row->((Number)row.get("id")).longValue()==id).findFirst().orElseThrow(ModuleSupport::missing);
        mapper.readNotice(id,actor.username());return Map.of("read",true);
    }
    /** 读取告警处置时间线，校验所属测点的分区。 */
    @GetMapping("/alarms/{id}/actions")
    public List<Map<String,Object>> actions(@PathVariable String id,@RequestHeader(value="Authorization",defaultValue="") String auth) {
        var actor=access.authenticate(auth);var alarm=mapper.alarmById(id);if(alarm==null)throw missing();
        catalog.point((String)alarm.get("pointId"),null,actor);return mapper.alarmActions(id);
    }
    /** 使用账号权限处置告警，审计操作者来自认证身份。 */
    @PatchMapping("/alarms/{id}/workflow")
    public Map<String,Object> changeAlarm(@PathVariable String id,@Valid @RequestBody WaterService.AlarmChange change,@RequestHeader(value="Authorization",defaultValue="") String auth) {
        var actor=access.authenticate(auth);actor.require("operator");
        var alarm=mapper.alarmById(id);if(alarm==null)throw missing();
        catalog.point((String)alarm.get("pointId"),null,actor);return water.change(id,change,actor.username());
    }
    /** 创建账号；部署凭证可创建首个管理员，无默认弱密码。 */
    @PostMapping("/users")
    @Transactional
    public Map<String,Object> user(@Valid @RequestBody NewUser body,@RequestHeader(value="Authorization",defaultValue="") String auth) {
        var actor=access.authenticate(auth);actor.require("admin");if(!actor.zones().isEmpty())throw bad("账号管理需要全市管理员");
        Set<String> zones=new HashSet<>();water.zones().forEach(row->zones.add((String)row.get("id")));if(!zones.containsAll(body.zones()))throw bad("授权分区不存在");
        updated(mapper.createUser(body.username(),body.displayName(),AccessService.hashPassword(body.password()),body.role(),support.encode(body.zones())));
        mapper.audit(actor.username(),"user.create",body.username(),support.encode(Map.of("role",body.role(),"zones",body.zones())));return Map.of("created",true);
    }
    /** 停用账号，阻止自我停用造成管理入口丢失。 */
    @PatchMapping("/users/{username}")
    @Transactional
    public Map<String,Object> userEnabled(@PathVariable String username,@RequestBody Map<String,Object> body,@RequestHeader(value="Authorization",defaultValue="") String auth) {
        var actor=access.authenticate(auth);actor.require("admin");if(!actor.zones().isEmpty()||actor.username().equals(username))throw bad("不能执行此账号操作");
        if(mapper.user(username)==null)throw missing();mapper.userEnabled(username,flag(body,"enabled"));mapper.audit(actor.username(),"user.enabled",username,"{}");return Map.of("saved",true);
    }
}
