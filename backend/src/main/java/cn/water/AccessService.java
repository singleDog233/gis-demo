package cn.water;

import cn.water.mapper.OperationsMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** 工作台身份认证：随机会话、角色和分区范围；兼容现有部署操作凭证。 */
@Service
public class AccessService {
    /** 账号、会话与审计存储。 */
    private final OperationsMapper mapper;
    /** JSON 编解码器，仅解析服务器保存的授权分区。 */
    private final ObjectMapper json;
    /** 既有部署凭证，作为全市管理员的运维入口。 */
    private final byte[] deploymentToken;
    /** 密码盐与会话随机源。 */
    private static final SecureRandom RANDOM = new SecureRandom();
    /** 登录失败窗口，限制同名账号暴力尝试，过期记录按请求清理。 */
    private final Map<String, Attempt> attempts = new HashMap<>();

    /** 已认证身份；空分区集合表示全市，operator 可操作，viewer 仅读取。 */
    public record Actor(String username, String role, Set<String> zones) {
        /** 判断对象分区是否可访问，公共配置允许读取。 */
        public boolean sees(String zone) { return zones.isEmpty() || zone == null || zones.contains(zone); }
        /** 校验操作等级，管理员才能修改系统和接入配置。 */
        public void require(String minimum) {
            int level = switch (role) { case "admin" -> 2; case "operator" -> 1; default -> 0; };
            if (level < (minimum.equals("admin") ? 2 : minimum.equals("operator") ? 1 : 0))
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "当前角色没有此操作权限");
        }
        /** 验证分区权限；写入公共配置仍需管理员角色。 */
        public void checkZone(String zone) {
            if (!sees(zone)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "对象不在授权分区范围内");
        }
    }
    /** 一段登录失败计数及其失效时刻。 */
    private record Attempt(int count, Instant until) {}

    /** 注入存储和既有部署凭证，不向响应或日志输出凭证。 */
    public AccessService(OperationsMapper mapper, ObjectMapper json, @Value("${water.write-token}") String token) {
        this.mapper = mapper; this.json = json; this.deploymentToken = token.getBytes(StandardCharsets.UTF_8);
    }

    /** 解析 Bearer 凭证；会话每次查询账号状态和权限，停用立即生效。 */
    public Actor authenticate(String authorization) {
        if (!authorization.startsWith("Bearer ")) throw unauthorized();
        String token = authorization.substring(7);
        if (token.length() > 512) throw unauthorized();
        if (deploymentToken.length >= 32 && MessageDigest.isEqual(deploymentToken, token.getBytes(StandardCharsets.UTF_8)))
            return new Actor("demo-operator", "admin", Set.of());
        Map<String,Object> row = mapper.sessionUser(digest(token));
        if (row == null) throw unauthorized();
        try {
            return new Actor((String) row.get("username"), (String) row.get("role"),
                new HashSet<>(json.readValue((String) row.get("zoneIds"), new TypeReference<List<String>>() {})));
        } catch (Exception error) { throw new IllegalStateException("Invalid account scope", error); }
    }

    /** 密码登录，返回仅本次响应可见的会话令牌，服务端只存 SHA256。 */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public synchronized Map<String,Object> login(String username, String password) {
        Instant now = Instant.now();
        attempts.entrySet().removeIf(entry -> entry.getValue().until().isBefore(now));
        Attempt attempt = attempts.get(username);
        if (attempt != null && attempt.count() >= 8)
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "尝试过多，请五分钟后重试");
        Map<String,Object> user = mapper.user(username);
        String stored = user == null ? hashPassword("unknown-account-placeholder") : (String) user.get("passwordHash");
        if (!verifyPassword(password, stored) || user == null || !Boolean.TRUE.equals(user.get("enabled"))) {
            if (attempts.size() < 2000 || attempt != null)
                attempts.put(username, new Attempt(attempt == null ? 1 : attempt.count()+1, now.plusSeconds(300)));
            throw unauthorized();
        }
        attempts.remove(username);
        byte[] bytes = new byte[32]; RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        mapper.expiredSessions(); mapper.session(digest(token), username);
        mapper.audit(username, "login", username, "{}");
        return Map.of("token", token, "expiresIn", 28800, "username", username, "role", user.get("role"));
    }

    /** 注销当前会话；部署运维凭证不属于会话，不能由网页注销。 */
    public void logout(String authorization) {
        authenticate(authorization);
        mapper.deleteSession(digest(authorization.substring(7)));
    }

    /** PBKDF2-HMAC-SHA256 哈希，随机十六字节盐、二十一万次迭代。 */
    static String hashPassword(String password) {
        byte[] salt = new byte[16]; RANDOM.nextBytes(salt);
        return "210000:" + Base64.getEncoder().encodeToString(salt) + ":" + Base64.getEncoder().encodeToString(derive(password,salt,210000));
    }
    /** 常量时间校验哈希，畸形格式返回不匹配。 */
    static boolean verifyPassword(String password, String encoded) {
        try {
            String[] parts = encoded.split(":"); int rounds = Integer.parseInt(parts[0]);
            if (parts.length != 3 || rounds < 100000 || rounds > 1000000) return false;
            return MessageDigest.isEqual(Base64.getDecoder().decode(parts[2]), derive(password,Base64.getDecoder().decode(parts[1]),rounds));
        } catch (RuntimeException error) { return false; }
    }
    /** 派生固定长度密码摘要，并清理 PBEKeySpec 内密码副本。 */
    private static byte[] derive(String password, byte[] salt, int rounds) {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(),salt,rounds,256);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(); }
        catch (Exception error) { throw new IllegalStateException("Password hashing unavailable",error); }
        finally { spec.clearPassword(); }
    }
    /** 对随机会话令牌计算不可逆摘要。 */
    static String digest(String token) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception error) { throw new IllegalStateException(error); }
    }
    /** 对外使用相同认证失败信息，避免暴露账号是否存在。 */
    private static ResponseStatusException unauthorized() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED,"账号密码或操作凭证无效，请重新登录");
    }
}
