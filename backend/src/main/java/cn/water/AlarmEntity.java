package cn.water;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.FieldStrategy;

/** 告警处置实体，设备信号由采集链路维护，人工操作仅更新处置字段。 */
@TableName(schema = "water_ops", value = "alarm_event")
public class AlarmEntity {
    /** 告警业务主键，对应 alarm_event.alarm_id。 */
    @TableId
    private String alarmId;
    /** 设备信号状态；禁止通过 MyBatis Plus 更新，避免人工操作篡改恢复状态。 */
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private String signalState;
    /** 人工处置进度：pending、acknowledged、processing、closed。 */
    private String workflow;
    /** 处置负责人，与凭证对应的审计操作者分别记录。 */
    private String owner;
    /** 人工处置说明，关闭告警时必须填写。 */
    private String note;
    /** 乐观锁版本号，更新成功后递增，防止并发覆盖。 */
    @Version
    private Long version;

    /** 读取告警编号。 */
    public String getAlarmId() { return alarmId; }
    /** 设置告警编号。 */
    public void setAlarmId(String value) { alarmId = value; }
    /** 读取设备信号状态。 */
    public String getSignalState() { return signalState; }
    /** 设置实体中的设备信号状态；该值不参与数据库更新。 */
    public void setSignalState(String value) { signalState = value; }
    /** 读取人工处置进度。 */
    public String getWorkflow() { return workflow; }
    /** 设置人工处置进度。 */
    public void setWorkflow(String value) { workflow = value; }
    /** 读取处置负责人。 */
    public String getOwner() { return owner; }
    /** 设置处置负责人。 */
    public void setOwner(String value) { owner = value; }
    /** 读取处置说明。 */
    public String getNote() { return note; }
    /** 设置处置说明。 */
    public void setNote(String value) { note = value; }
    /** 读取乐观锁版本号。 */
    public Long getVersion() { return version; }
    /** 设置乐观锁版本号，供更新时检查并发冲突。 */
    public void setVersion(Long value) { version = value; }
}
