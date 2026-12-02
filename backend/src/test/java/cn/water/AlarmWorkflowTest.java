package cn.water;

import cn.water.mapper.AlarmMapper;
import cn.water.mapper.WaterMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 验证处置约束、并发冲突和历史缺测语义，不依赖真实数据库。 */
class AlarmWorkflowTest {
    /** 模拟告警更新和审计写入。 */
    private final AlarmMapper alarms = mock(AlarmMapper.class);
    /** 模拟测点与历史查询。 */
    private final WaterMapper water = mock(WaterMapper.class);
    /** 固定演示时刻的被测服务，凭证为测试占位值。 */
    private final WaterService service = new WaterService(water, alarms, new ObjectMapper(), "demo", "2026-12-01T02:42:00Z", "t".repeat(32));

    /** 创建指定处置状态与信号状态的测试告警，并模拟查询结果。 */
    private AlarmEntity alarm(String workflow, String signal) {
        AlarmEntity alarm = new AlarmEntity();
        alarm.setAlarmId("TEST"); alarm.setWorkflow(workflow); alarm.setSignalState(signal);
        alarm.setOwner("未指派"); alarm.setNote(""); alarm.setVersion(0L);
        when(alarms.selectById("TEST")).thenReturn(alarm);
        return alarm;
    }
    /** 创建版本为零、包含负责人和说明的处置请求。 */
    private WaterService.AlarmChange change(String workflow) {
        return new WaterService.AlarmChange(workflow, "测试操作员", "已检查", 0L);
    }
    /** 信号异常时禁止关闭，且不执行数据库更新。 */
    @Test void activeSignalCannotClose() {
        alarm("processing", "active");
        assertEquals(409, assertThrows(ResponseStatusException.class, () -> service.change("TEST", change("closed"))).getStatusCode().value());
        verify(alarms, never()).updateById(any(AlarmEntity.class));
    }
    /** 客户端版本落后时不执行更新。 */
    @Test void staleVersionDoesNotWrite() {
        alarm("pending", "active").setVersion(1L);
        assertThrows(ResponseStatusException.class, () -> service.change("TEST", change("acknowledged")));
        verify(alarms, never()).updateById(any(AlarmEntity.class));
    }
    /** 数据库并发更新失败时不写审计记录。 */
    @Test void conflictingDatabaseUpdateDoesNotAudit() {
        alarm("pending", "active");
        when(alarms.updateById(any(AlarmEntity.class))).thenReturn(0);
        assertThrows(ResponseStatusException.class, () -> service.change("TEST", change("acknowledged")));
        verify(alarms, never()).audit(anyString(), anyString(), anyString(), anyString(), anyString(), anyString(), anyLong());
    }
    /** 已恢复事件允许关闭，审计记录使用递增后的版本。 */
    @Test void recoveredSignalCanCloseAndAudit() {
        alarm("processing", "recovered");
        when(alarms.updateById(any(AlarmEntity.class))).thenAnswer(call -> { AlarmEntity row = call.getArgument(0); row.setVersion(1L); return 1; });
        assertEquals(1L, service.change("TEST", change("closed")).get("version"));
        verify(alarms).audit("TEST", "demo-operator", "processing", "closed", "测试操作员", "已检查", 1L);
    }
    /** 处理中要求负责人，关闭要求有效处理说明。 */
    @Test void processingNeedsOwnerAndCloseNeedsNote() {
        AlarmEntity row = alarm("acknowledged", "recovered");
        assertThrows(ResponseStatusException.class, () -> WaterService.validateChange(row, new WaterService.AlarmChange("processing", " ", "", 0L)));
        assertThrows(ResponseStatusException.class, () -> WaterService.validateChange(row, new WaterService.AlarmChange("closed", "张工", " ", 0L)));
    }
    /** 已关闭事件禁止重新进入处理中。 */
    @Test void terminalStateCannotReopen() {
        assertThrows(ResponseStatusException.class, () -> WaterService.validateChange(alarm("closed", "recovered"), change("processing")));
    }
    /** 待确认事件不能直接进入处理中。 */
    @Test void pendingCannotSkipAcknowledgement() {
        assertThrows(ResponseStatusException.class, () -> WaterService.validateChange(alarm("pending", "active"), change("processing")));
    }
    /** 历史查询保留 null 缺测，避免伪造连续曲线。 */
    @Test void historyPreservesMissingSamples() {
        when(water.pointExists("P006")).thenReturn(1);
        when(water.history(eq("P006"), any(), any())).thenReturn(List.of(Map.of("time", 1L)));
        Map<String,Object> result = service.history("P006", 1);
        assertEquals(java.util.Arrays.asList(1L, null), ((List<?>) result.get("samples")).getFirst());
    }
    /** 非法跨度返回 400，不存在的测点返回 404。 */
    @Test void historyRejectsInvalidRangeAndUnknownPoint() {
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> service.history("P001", 169)).getStatusCode().value());
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> service.history("missing", 24)).getStatusCode().value());
    }
}
