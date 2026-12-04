package cn.water;

import java.time.OffsetDateTime;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

/** 新模块的物理量、预警证据和账号边界测试。 */
class ModuleLogicTest {
    /** 统一规则判定截止时刻。 */
    private final OffsetDateTime at=OffsetDateTime.parse("2026-12-01T02:42:00Z");
    /** 创建按秒偏移的有效压力样本。 */
    private RuleEngine.Sample sample(int seconds,double value){return new RuleEngine.Sample(at.minusSeconds(seconds),value,true);}
    /** 创建低压判定测试输入，持续阈值一百二十秒。 */
    private RuleEngine.Decision low(List<RuleEngine.Sample> samples,boolean active){return RuleEngine.evaluate("low",0.18,0.20,120,900,samples,at,active);}
    /** 压力必须有连续异常采样证据，单条旧样本加等待时间不触发。 */
    @Test void durationNeedsSampleEvidence(){assertFalse(low(List.of(sample(300,0.1)),false).trigger());assertTrue(low(List.of(sample(300,0.1),sample(0,0.1)),false).trigger());}
    /** 无效质量会打断持续压力证据。 */
    @Test void invalidSampleBreaksDuration(){assertFalse(low(List.of(sample(300,0.1),new RuleEngine.Sample(at.minusSeconds(60),0.1,false),sample(0,0.1)),false).trigger());}
    /** 超过采样新鲜度的间隙不能被拼接成持续异常。 */
    @Test void missingGapBreaksDuration(){assertFalse(low(List.of(sample(2000,0.1),sample(0,0.1)),false).trigger());}
    /** 低压迟滞区保持活动状态，达到恢复线才恢复。 */
    @Test void hysteresisAndMissingDoNotFalseRecover(){assertFalse(low(List.of(sample(0,0.19)),true).recover());assertTrue(low(List.of(sample(0,0.20)),true).recover());assertFalse(low(List.of(),true).recover());}
    /** 已有活动事件不再触发第二条相同规则事件。 */
    @Test void activeRuleDoesNotRetrigger(){assertFalse(low(List.of(sample(300,0.1),sample(0,0.1)),true).trigger());}
    /** 缺测根据有效数据时刻判断，恢复需最新有效样本。 */
    @Test void offlineTriggersAndRecovers(){assertTrue(RuleEngine.evaluate("offline",900,0,0,900,List.of(),at,false).trigger());assertTrue(RuleEngine.evaluate("offline",900,0,0,900,List.of(sample(0,0.3)),at,true).recover());}
    /** 高压与低压使用相反方向的迟滞。 */
    @Test void highPressureUsesUpperThreshold(){assertTrue(RuleEngine.evaluate("high",0.6,0.57,60,900,List.of(sample(300,0.7),sample(0,0.7)),at,false).trigger());assertFalse(RuleEngine.evaluate("high",0.6,0.57,60,900,List.of(sample(0,0.58)),at,true).recover());}
    /** 未来样本不得参与当前业务时刻的判定。 */
    @Test void futureDataIsIgnored(){assertFalse(low(List.of(sample(-300,0.1)),false).trigger());}
    /** 构造两个节点和一根管道，参数单位分别为米、毫米和升每秒。 */
    private Map<String,Object> model(){return new LinkedHashMap<>(Map.of("supplyHead",50,"nodes",List.of(Map.of("id","R","elevation",0,"demandLps",0,"reservoir",true),Map.of("id","N","elevation",10,"demandLps",2,"reservoir",false)),"links",List.of(Map.of("id","L","from","R","to","N","length",1000,"diameter",100,"roughness",120))));}
    /** 水源输出流量等于下游需水，沿程损失符合单位换算后的公式。 */
    @Test @SuppressWarnings("unchecked") void hydraulicConservesFlowAndHead(){var result=HydraulicSolver.solve(model(),1,50);assertEquals(2d,result.get("supplyLps"));var link=((List<Map<String,Object>>)result.get("links")).getFirst();double expected=10.67*1000*Math.pow(.002,1.852)/(Math.pow(120,1.852)*Math.pow(.1,4.8704));assertEquals(expected,((Number)link.get("headLossM")).doubleValue(),1e-9);var node=((List<Map<String,Object>>)result.get("nodes")).get(1);assertEquals((40-expected)*.00980665,((Number)node.get("pressureMpa")).doubleValue(),1e-9);}
    /** 增加需水提高沿程损失，减少节点可用压力。 */
    @Test @SuppressWarnings("unchecked") void higherDemandLowersPressure(){var low=(List<Map<String,Object>>)HydraulicSolver.solve(model(),1,50).get("nodes");var high=(List<Map<String,Object>>)HydraulicSolver.solve(model(),2,50).get("nodes");assertTrue(((Number)high.get(1).get("pressureMpa")).doubleValue()<((Number)low.get(1).get("pressureMpa")).doubleValue());}
    /** 零需水没有沿程损失，高程仍影响压力。 */
    @Test @SuppressWarnings("unchecked") void zeroDemandPreservesHead(){var nodes=(List<Map<String,Object>>)HydraulicSolver.solve(model(),0,50).get("nodes");assertEquals(40*.00980665,((Number)nodes.get(1).get("pressureMpa")).doubleValue(),1e-9);}
    /** 断开的端点不能被当作可计算模型。 */
    @Test void disconnectedModelIsRejected(){var model=model();model.put("links",List.of(Map.of("id","L","from","R","to","missing","length",100,"diameter",100,"roughness",120)));assertThrows(ResponseStatusException.class,()->HydraulicSolver.validate(model));}
    /** 环网必须使用完整模型求解器，基础实现拒绝静默近似。 */
    @Test void extraLoopIsRejected(){var model=model();model.put("links",List.of(Map.of("id","A","from","R","to","N","length",100,"diameter",100,"roughness",120),Map.of("id","B","from","N","to","R","length",100,"diameter",100,"roughness",120)));assertThrows(ResponseStatusException.class,()->HydraulicSolver.validate(model));}
    /** 非有限工况参数不进入计算。 */
    @Test void invalidScenarioIsRejected(){assertThrows(ResponseStatusException.class,()->HydraulicSolver.solve(model(),Double.NaN,50));}
    /** 同一密码每次使用不同盐，错误密码不匹配。 */
    @Test void passwordsAreSaltedAndVerified(){String first=AccessService.hashPassword("module-test-password"),second=AccessService.hashPassword("module-test-password");assertNotEquals(first,second);assertTrue(AccessService.verifyPassword("module-test-password",first));assertFalse(AccessService.verifyPassword("wrong",first));assertFalse(AccessService.verifyPassword("wrong","malformed"));}
    /** 只读账号不能写入，分区限制不因前端参数改变。 */
    @Test void roleAndZoneScopeAreEnforced(){var actor=new AccessService.Actor("reader","viewer",Set.of("Z1"));assertTrue(actor.sees("Z1"));assertFalse(actor.sees("Z2"));assertThrows(ResponseStatusException.class,()->actor.require("operator"));assertThrows(ResponseStatusException.class,()->actor.checkZone("Z2"));}
}
