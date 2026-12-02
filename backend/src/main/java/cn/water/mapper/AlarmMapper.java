package cn.water.mapper;

import cn.water.AlarmEntity;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;

/** 告警写入入口，实体更新由 MyBatis Plus 乐观锁保护。 */
public interface AlarmMapper extends BaseMapper<AlarmEntity> {
    /** 记录告警编号、凭证操作者、前后状态、负责人、说明和更新后的版本号。 */
    @Insert("INSERT INTO water_ops.alarm_action(alarm_id,actor,from_workflow,to_workflow,owner,note,version) VALUES(#{id},#{actor},#{before},#{after},#{owner},#{note},#{version})")
    int audit(@Param("id") String id, @Param("actor") String actor, @Param("before") String before,
              @Param("after") String after, @Param("owner") String owner, @Param("note") String note,
              @Param("version") long version);
}
