package cn.water;

import cn.water.mapper.AlarmMapper;
import cn.water.mapper.WaterMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** 水务查询与告警处置服务，统一管理业务时刻和事务边界。 */
@Service
public class WaterService {
    /** 空间资产、压力时序与汇总数据查询入口。 */
    private final WaterMapper mapper;
    /** 告警实体更新与操作审计入口。 */
    private final AlarmMapper alarmMapper;
    /** 将 PostGIS 返回的 GeoJSON 文本转为 JSON 对象。 */
    private final ObjectMapper json;
    /** 运行模式，仅允许 demo 或 live。 */
    private final String mode;
    /** 演示数据查询截止时刻，包含时区。 */
    private final OffsetDateTime snapshot;
    /** 是否配置了足够长度的写凭证；请求仍需控制器校验。 */
    private final boolean writable;

    /** 注入数据访问依赖和运行配置，并在启动时校验模式与快照时间。 */
    public WaterService(WaterMapper mapper, AlarmMapper alarmMapper, ObjectMapper json,
                        @Value("${water.mode}") String mode,
                        @Value("${water.demo-as-of}") String snapshot,
                        @Value("${water.write-token}") String token) {
        if (!Set.of("demo", "live").contains(mode)) throw new IllegalArgumentException("water.mode must be demo or live");
        this.mapper = mapper;
        this.alarmMapper = alarmMapper;
        this.json = json;
        this.mode = mode;
        this.snapshot = OffsetDateTime.parse(snapshot);
        this.writable = token.length() >= 32;
    }

    /** 返回统一业务截止时间：演示取固定快照，实时取当前 UTC 时间。 */
    public OffsetDateTime asOf() { return mode.equals("demo") ? snapshot : OffsetDateTime.now(ZoneOffset.UTC); }

    /** 返回查询模式、业务时刻、服务端时间及写能力标识。 */
    public Map<String, Object> meta() {
        return Map.of("mode", mode, "asOf", asOf(), "serverTime", OffsetDateTime.now(ZoneOffset.UTC),
                      "source", "postgresql", "writable", writable);
    }

    /** 在可重复读事务中装配首屏数据，所有查询共用同一业务时刻。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Map<String, Object> bootstrap() {
        OffsetDateTime at = asOf();
        return Map.of("meta", Map.of("mode", mode, "asOf", at, "source", "postgresql", "writable", writable),
                      "zones", geometries(mapper.zones()), "points", mapper.points(at), "pipes", geometries(mapper.pipes()),
                      "alarms", mapper.alarms(at), "dashboard", mapper.dashboard(at));
    }

    /** 查询分区，并将边界转为 GeoJSON 对象。 */
    public List<Map<String, Object>> zones() { return geometries(mapper.zones()); }
    /** 查询业务时刻下的测点压力、设备绑定及数据状态。 */
    public List<Map<String, Object>> points() { return mapper.points(asOf()); }
    /** 查询管段属性及 GeoJSON 几何。 */
    public List<Map<String, Object>> pipes() { return geometries(mapper.pipes()); }
    /** 查询业务时刻之前已发生的告警及当前处置进度。 */
    public List<Map<String, Object>> alarms() { return mapper.alarms(asOf()); }
    /** 查询各分区的数据新鲜度、压力状态及待办告警汇总。 */
    public List<Map<String, Object>> dashboard() { return mapper.dashboard(asOf()); }
    /** 执行轻量 SQL，确认数据库查询链路可用。 */
    public boolean healthy() { return mapper.health() == 1; }

    /** 原地解析 geometry 列；数据库存在非法几何文本时终止返回。 */
    private List<Map<String, Object>> geometries(List<Map<String, Object>> rows) {
        for (Map<String, Object> row : rows) {
            Object value = row.get("geometry");
            if (value instanceof String text) {
                try { row.put("geometry", json.readTree(text)); }
                catch (JsonProcessingException error) { throw new IllegalStateException("Invalid database geometry", error); }
            }
        }
        return rows;
    }

    /** 查询 1–168 小时的五分钟压力序列，保留 null 缺测值和毫秒时间戳。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Map<String, Object> history(String id, int hours) {
        if (hours < 1 || hours > 168) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "历史范围应为 1–168 小时");
        if (mapper.pointExists(id) == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "测点不存在");
        OffsetDateTime end = asOf();
        List<List<Object>> samples = mapper.history(id, end.minusHours(hours), end).stream().map(row -> {
            List<Object> pair = new java.util.ArrayList<>();
            pair.add(row.get("time"));
            pair.add(row.get("value"));
            return pair;
        }).toList();
        return Map.of("pointId", id, "asOf", end, "hours", hours, "samples", samples);
    }

    /**
     * 人工处置请求。
     * @param workflow 目标进度，仅允许确认、处理中或关闭
     * @param owner 处置负责人，最多 30 个字符，不能冒充审计操作者
     * @param note 处置说明，最多 500 个字符，关闭时必须非空
     * @param version 客户端读取的当前版本号，用于检测并发修改
     */
    public record AlarmChange(@NotBlank @Pattern(regexp = "acknowledged|processing|closed") String workflow,
                              @NotNull @Size(max = 30) String owner, @NotNull @Size(max = 500) String note,
                              @NotNull @Min(0) Long version) {}

    /** 校验合法状态流转；处理中必须有负责人，关闭必须信号恢复且填写说明。 */
    static void validateChange(AlarmEntity alarm, AlarmChange change) {
        boolean allowed = switch (alarm.getWorkflow()) {
            case "pending" -> Set.of("acknowledged", "closed").contains(change.workflow());
            case "acknowledged", "processing" -> Set.of("processing", "closed").contains(change.workflow());
            default -> false;
        };
        if (!allowed) throw new ResponseStatusException(HttpStatus.CONFLICT, "告警状态已变化，请刷新后重试");
        if (change.workflow().equals("closed") && !alarm.getSignalState().equals("recovered"))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "信号仍异常，不能关闭告警");
        if (change.workflow().equals("processing") && change.owner().isBlank())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请填写负责人");
        if (change.workflow().equals("closed") && change.note().isBlank())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "关闭前请填写处理说明");
    }

    /** 在同一事务中校验版本、更新处置并写入审计；共享凭证操作者记为 demo-operator。 */
    @Transactional
    public Map<String, Object> change(String id, AlarmChange change) {
        return change(id, change, "demo-operator");
    }

    /** 使用已认证账号记录处置操作者，原有共享凭证接口仍保留兼容入口。 */
    @Transactional
    public Map<String, Object> change(String id, AlarmChange change, String actor) {
        AlarmEntity alarm = alarmMapper.selectById(id);
        if (alarm == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "告警不存在");
        if (!alarm.getVersion().equals(change.version()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "其他操作员已更新此告警，请刷新后重试");
        validateChange(alarm, change);
        String before = alarm.getWorkflow();
        alarm.setWorkflow(change.workflow());
        if (!change.owner().isBlank()) alarm.setOwner(change.owner().trim());
        alarm.setNote(change.note().trim());
        if (alarmMapper.updateById(alarm) != 1)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "其他操作员已更新此告警，请刷新后重试");
        alarmMapper.audit(id, actor, before, alarm.getWorkflow(), alarm.getOwner(), alarm.getNote(), alarm.getVersion());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        result.put("workflow", alarm.getWorkflow());
        result.put("owner", alarm.getOwner());
        result.put("note", alarm.getNote());
        result.put("version", alarm.getVersion());
        return result;
    }
}
