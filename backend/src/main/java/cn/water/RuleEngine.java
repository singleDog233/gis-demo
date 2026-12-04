package cn.water;

import java.time.*;
import java.util.*;

/** 无副作用预警判定器，持久化与事件创建由 RuleService 在事务中执行。 */
public final class RuleEngine {
    /** 禁止实例化无状态工具类。 */
    private RuleEngine() {}
    /** 样本：at 采样时刻、value 压力 MPa、good 为有效质量。 */
    public record Sample(OffsetDateTime at,double value,boolean good) {}
    /** 判定输出：trigger 触发、recover 恢复、value 证据压力，可为空。 */
    public record Decision(boolean trigger,boolean recover,Double value,String reason) {}
    /** 判定压力持续与恢复迟滞，或按有效样本新鲜度判定缺测；采样间隔超过允许窗口会中断持续段。 */
    public static Decision evaluate(String type,double threshold,double recovery,int duration,int freshness,
                                     List<Sample> rows,OffsetDateTime at,boolean active) {
        TreeMap<OffsetDateTime,Sample> unique=new TreeMap<>();
        rows.stream().filter(sample->!sample.at().isAfter(at)).forEach(sample->unique.putIfAbsent(sample.at(),sample));
        List<Sample> samples=new ArrayList<>(unique.values());
        Sample latest=samples.isEmpty()?null:samples.getLast();
        Sample valid=samples.stream().filter(Sample::good).reduce((first,last)->last).orElse(null);
        boolean fresh=latest!=null&&latest.good()&&!latest.at().isBefore(at.minusSeconds(freshness));
        if(type.equals("offline")) {
            boolean missing=valid==null||valid.at().isBefore(at.minusSeconds((long)threshold));
            return new Decision(!active&&missing,active&&!missing&&fresh,null,missing?"超过有效采样新鲜度窗口":"有效样本恢复");
        }
        if(!fresh)return new Decision(false,false,null,"最新样本缺失或无效，不将缺测判为压力恢复");
        double value=latest.value();
        if(active) {
            boolean restored=type.equals("low")?value>=recovery:value<=recovery;
            return new Decision(false,restored,value,restored?"达到恢复迟滞阈值":"信号尚未恢复");
        }
        OffsetDateTime start=null,previous=null;
        for(Sample sample:samples) {
            boolean abnormal=sample.good()&&(type.equals("low")?sample.value()<threshold:sample.value()>threshold);
            if(!abnormal){start=null;previous=sample.at();continue;}
            if(start==null||previous==null||Duration.between(previous,sample.at()).getSeconds()>freshness)start=sample.at();
            previous=sample.at();
        }
        // 持续证据以最后采样时刻结算，不用没有新样本的服务器等待时间凑满持续时长。
        boolean trigger=start!=null&&Duration.between(start,latest.at()).getSeconds()>=duration;
        return new Decision(trigger,false,value,trigger?"有效异常样本满足持续时长":"异常持续证据尚不足");
    }
}
