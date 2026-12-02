package cn.water.mapper;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Param;

/** 数据库只读查询；具体 SQL 位于 mapper/WaterMapper.xml。 */
public interface WaterMapper {
    /** 查询分区名称、颜色及 WGS84 边界。 */
    List<Map<String, Object>> zones();
    /** 查询 asOf 时刻的测点压力（MPa）、状态及有效设备绑定。 */
    List<Map<String, Object>> points(@Param("asOf") OffsetDateTime asOf);
    /** 查询管段口径（毫米）、管材及 WGS84 几何。 */
    List<Map<String, Object>> pipes();
    /** 查询不晚于 asOf 发生的告警，保留原始严重级别。 */
    List<Map<String, Object>> alarms(@Param("asOf") OffsetDateTime asOf);
    /** 查询 asOf 时刻的分区运行指标。 */
    List<Map<String, Object>> dashboard(@Param("asOf") OffsetDateTime asOf);
    /** 按五分钟时间格查询 start 至 end 的历史，缺测或质量不合格返回 null。 */
    List<Map<String, Object>> history(@Param("id") String id, @Param("start") OffsetDateTime start,
                                     @Param("end") OffsetDateTime end);
    /** 判断测点是否存在且启用，返回匹配数量。 */
    int pointExists(@Param("id") String id);
    /** 执行 SELECT 1，异常交由统一错误处理器处理。 */
    int health();
}
