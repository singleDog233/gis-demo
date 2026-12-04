package cn.water;

import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 可选的持续清洗与缺测预警任务；演示默认禁用，避免固定样本随当前时刻产生批量缺测。 */
@Component
@EnableScheduling
@ConditionalOnProperty(name="water.worker-enabled",havingValue="true")
public class ModuleWorker {
    /** 工作线程日志，不记录接入报文或凭证。 */
    private static final Logger LOG=LoggerFactory.getLogger(ModuleWorker.class);
    /** 复用事务清洗和规则链路。 */
    private final IntegrationService integration;
    /** 注入清洗服务。 */
    public ModuleWorker(IntegrationService integration){this.integration=integration;}
    /** 每三十秒处理待清洗消息和缺测判断，同库多实例通过事务锁串行。 */
    @Scheduled(fixedDelayString="${water.worker-delay-ms:30000}")
    public void tick(){try{integration.retry(new AccessService.Actor("system-worker","admin",Set.of()));}catch(Exception error){LOG.error("Module worker failed",error);}}
}
