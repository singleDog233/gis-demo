package cn.water;

import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** 同源水务 API；读取开放，告警写入使用服务端共享凭证鉴权。 */
@RestController
@RequestMapping("/api")
public class WaterController {
    /** 水务业务服务。 */
    private final WaterService service;
    /** 配置中的写凭证字节，仅用于常量时间比较，不返回给客户端。 */
    private final byte[] writeToken;

    /** 注入业务服务，并将配置凭证编码为 UTF-8 字节。 */
    public WaterController(WaterService service, @Value("${water.write-token}") String token) {
        this.service = service;
        this.writeToken = token.getBytes(StandardCharsets.UTF_8);
    }

    /** 检查数据库连接是否可查询。 */
    @GetMapping("/health")
    Map<String, Object> health() { return Map.of("status", service.healthy() ? "ok" : "unavailable"); }
    /** 返回业务快照与运行配置。 */
    @GetMapping("/meta")
    Map<String, Object> meta() { return service.meta(); }
    /** 一次性返回首屏分区、测点、管网、告警和汇总数据。 */
    @GetMapping("/bootstrap")
    Map<String, Object> bootstrap() { return service.bootstrap(); }
    /** 返回供水分区边界。 */
    @GetMapping("/zones")
    List<Map<String, Object>> zones() { return service.zones(); }
    /** 返回测点最新状态。 */
    @GetMapping("/points")
    List<Map<String, Object>> points() { return service.points(); }
    /** 返回地图所需的分区和管段几何。 */
    @GetMapping("/network")
    Map<String, Object> network() { return Map.of("zones", service.zones(), "pipes", service.pipes()); }
    /** 返回分区运行汇总。 */
    @GetMapping("/dashboard")
    List<Map<String, Object>> dashboard() { return service.dashboard(); }
    /** 返回告警及当前人工处置状态。 */
    @GetMapping("/alarms")
    List<Map<String, Object>> alarms() { return service.alarms(); }
    /** 按测点编号和小时跨度查询压力历史，默认最近 24 小时。 */
    @GetMapping("/points/{id}/history")
    Map<String, Object> history(@PathVariable String id, @RequestParam(defaultValue = "24") int hours) {
        return service.history(id, hours);
    }
    /** 校验 Bearer 写凭证后提交处置；未启用写入返回 503，凭证无效返回 401。 */
    @PatchMapping("/alarms/{id}/workflow")
    Map<String, Object> change(@PathVariable String id, @Valid @RequestBody WaterService.AlarmChange change,
                              @RequestHeader(value = "Authorization", defaultValue = "") String authorization) {
        if (writeToken.length < 32) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "服务器未启用写操作");
        if (!authorization.startsWith("Bearer ") || !MessageDigest.isEqual(writeToken, authorization.substring(7).getBytes(StandardCharsets.UTF_8)))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "请输入有效的操作凭证");
        return service.change(id, change);
    }
}
