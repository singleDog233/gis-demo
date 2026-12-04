package cn.water;

import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

/** 统一 API 错误结构，内部异常只记服务端日志。 */
@RestControllerAdvice
public class ApiErrors {
    /** 服务端异常日志，保留排查信息而不向浏览器暴露 SQL 细节。 */
    private static final Logger LOG = LoggerFactory.getLogger(ApiErrors.class);

    /** 保留业务异常的 HTTP 状态及可展示消息。 */
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, Object>> status(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("status", error.getStatusCode().value(), "message", error.getReason() == null ? "请求失败" : error.getReason()));
    }
    /** 将参数校验、类型转换和 JSON 解析失败统一映射为 400。 */
    @ExceptionHandler({MethodArgumentNotValidException.class, org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class, org.springframework.http.converter.HttpMessageNotReadableException.class})
    ResponseEntity<Map<String, Object>> badRequest(Exception error) {
        return ResponseEntity.badRequest().body(Map.of("status", 400, "message", "请求参数不正确，请检查状态、版本及字段长度"));
    }
    /** 约束或并发写入冲突返回 409，数据库细节不暴露给客户端。 */
    @ExceptionHandler({org.springframework.dao.DataIntegrityViolationException.class, org.springframework.dao.OptimisticLockingFailureException.class})
    ResponseEntity<Map<String, Object>> conflict(Exception error) {
        return ResponseEntity.status(409).body(Map.of("status", 409, "message", "数据已存在、引用无效或版本冲突，请刷新检查后重试"));
    }
    /** 记录未预期异常，对外返回不含内部实现信息的 500 响应。 */
    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, Object>> unexpected(Exception error) {
        LOG.error("API request failed", error);
        return ResponseEntity.internalServerError().body(Map.of("status", 500, "message", "数据服务暂不可用，请稍后重试"));
    }
}
