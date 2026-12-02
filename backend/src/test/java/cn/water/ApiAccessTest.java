package cn.water;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 验证 HTTP 写凭证及请求参数校验，不启动完整应用。 */
class ApiAccessTest {
    /** 业务服务替身，用于确认未授权请求不会进入写入逻辑。 */
    private final WaterService service = mock(WaterService.class);
    /** 格式合法的测试处置请求，使用非敏感占位内容。 */
    private final String body = "{\"workflow\":\"acknowledged\",\"owner\":\"operator\",\"note\":\"checked\",\"version\":0}";
    /** 使用指定测试凭证构建控制器和统一错误处理环境。 */
    private MockMvc mvc(String token) {
        return MockMvcBuilders.standaloneSetup(new WaterController(service, token)).setControllerAdvice(new ApiErrors()).build();
    }
    /** 缺少或使用错误凭证时拒绝写入，且不调用业务服务。 */
    @Test void unauthenticatedAndWrongTokenCannotWrite() throws Exception {
        MockMvc mvc = mvc("t".repeat(32));
        mvc.perform(patch("/api/alarms/TEST/workflow").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/alarms/TEST/workflow").header("Authorization", "Bearer wrong").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }
    /** 服务器未配置写凭证时禁用写操作。 */
    @Test void emptyTokenDisablesWrites() throws Exception {
        mvc("").perform(patch("/api/alarms/TEST/workflow").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isServiceUnavailable());
        verifyNoInteractions(service);
    }
    /** 请求字段不完整时拒绝写入。 */
    @Test void malformedPayloadCannotWrite() throws Exception {
        mvc("t".repeat(32)).perform(patch("/api/alarms/TEST/workflow").header("Authorization", "Bearer " + "t".repeat(32)).contentType(MediaType.APPLICATION_JSON).content("{\"workflow\":\"closed\"}")).andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }
    /** 合法凭证与请求通过后，交给事务服务执行。 */
    @Test void validTokenDelegatesToTransactionalService() throws Exception {
        mvc("t".repeat(32)).perform(patch("/api/alarms/TEST/workflow").header("Authorization", "Bearer " + "t".repeat(32)).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
        verify(service).change(eq("TEST"), any());
    }
}
