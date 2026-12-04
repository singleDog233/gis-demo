package cn.water;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** 模块通用 JSON、字段校验和分区过滤，不拼接 SQL。 */
@Component
public class ModuleSupport {
    /** 应用统一 JSON 编解码器。 */
    private final ObjectMapper json;
    /** 注入编解码器。 */
    public ModuleSupport(ObjectMapper json) { this.json=json; }
    /** 将数据库 JSON 文本解析为业务对象。 */
    public Map<String,Object> object(String value) {
        try { return json.readValue(value,new TypeReference<LinkedHashMap<String,Object>>() {}); }
        catch (Exception error) { throw bad("JSON 对象格式不正确"); }
    }
    /** 序列化受限大小的业务文档。 */
    public String encode(Object value) {
        try { String text=json.writeValueAsString(value); if(text.length()>200000) throw bad("请求内容过大"); return text; }
        catch (com.fasterxml.jackson.core.JsonProcessingException error) { throw bad("内容不能序列化"); }
    }
    /** 读取有长度限制的必填文本。 */
    public static String text(Map<String,Object> data,String key,int max) {
        Object value=data.get(key);
        if(!(value instanceof String text)||text.isBlank()||text.length()>max) throw bad("字段 "+key+" 不能为空或超长");
        return text.trim();
    }
    /** 读取有限数值，并检查包含端点的允许范围。 */
    public static double number(Map<String,Object> data,String key,double min,double max) {
        if(!(data.get(key) instanceof Number number)) throw bad("字段 "+key+" 必须为数值");
        double value=number.doubleValue();
        if(!Double.isFinite(value)||value<min||value>max) throw bad("字段 "+key+" 超出允许范围");
        return value;
    }
    /** 读取非负整数版本号，拒绝小数。 */
    public static long version(Map<String,Object> data) {
        double value=number(data,"version",0,9007199254740991d);
        if(value!=Math.rint(value)) throw bad("version 必须为整数");
        return (long)value;
    }
    /** 读取显式布尔字段，拒绝字符串真假值。 */
    public static boolean flag(Map<String,Object> data,String key) {
        if(!(data.get(key) instanceof Boolean value)) throw bad("字段 "+key+" 必须为布尔值");
        return value;
    }
    /** 读取带时区的业务时间，不允许未来时间偏差超过五分钟。 */
    public static OffsetDateTime time(String value) {
        try { OffsetDateTime at=OffsetDateTime.parse(value); if(at.isAfter(OffsetDateTime.now().plusMinutes(5))) throw bad("时间不能晚于服务器五分钟"); return at; }
        catch(java.time.format.DateTimeParseException error) { throw bad("时间必须包含时区，例如 2026-12-01T02:42:00Z"); }
    }
    /** 从记录读取分区编号。 */
    public static String zone(Map<String,Object> row) { return (String)row.get("zoneId"); }
    /** 按授权分区过滤列表，不信任前端筛选。 */
    public static List<Map<String,Object>> scope(List<Map<String,Object>> rows,AccessService.Actor actor) {
        return rows.stream().filter(row->actor.sees(zone(row))).toList();
    }
    /** 检查乐观锁更新是否成功。 */
    public static void updated(int count) {
        if(count!=1) throw new ResponseStatusException(HttpStatus.CONFLICT,"编号重复或数据版本已变化，请刷新后重试");
    }
    /** 创建统一参数错误。 */
    public static ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,message); }
    /** 创建统一对象不存在错误。 */
    public static ResponseStatusException missing() { return new ResponseStatusException(HttpStatus.NOT_FOUND,"对象不存在"); }
}
