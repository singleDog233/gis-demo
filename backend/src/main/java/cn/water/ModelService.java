package cn.water;

import cn.water.mapper.OperationsMapper;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static cn.water.ModuleSupport.*;

/** 模型工况计算、不可变输入快照和结果存储。 */
@Service
public class ModelService {
    /** 模型与结果持久化。 */
    private final OperationsMapper mapper;
    /** 模型台账及分区校验。 */
    private final CatalogService catalog;
    /** 实测数据查询，用于结果偏差对比。 */
    private final WaterService water;
    /** JSON 序列化。 */
    private final ModuleSupport support;
    /** 注入模型服务依赖。 */
    public ModelService(OperationsMapper mapper,CatalogService catalog,WaterService water,ModuleSupport support){this.mapper=mapper;this.catalog=catalog;this.water=water;this.support=support;}
    /** 同步执行有规模上限的基础模型，并保存成功或失败结果；正式大模型应交异步 Worker。 */
    @Transactional
    @SuppressWarnings("unchecked")
    public Map<String,Object> run(String modelId,Map<String,Object> scenario,AccessService.Actor actor) {
        actor.require("operator");Map<String,Object> record=catalog.get("model",modelId,actor),model=catalog.fields(record);
        double scale=number(scenario,"demandScale",0,5),head=number(scenario,"supplyHead",1,300);
        String id="TASK-"+UUID.randomUUID();OffsetDateTime at=water.asOf();
        Map<String,Object> input=Map.of("model",model,"modelVersion",record.get("version"),"scenario",scenario,"asOf",at.toString());
        mapper.task(id,modelId,zone(record),support.encode(input),actor.username());
        try {
            Map<String,Object> result=HydraulicSolver.solve(model,scale,head);List<Map<String,Object>> nodes=(List<Map<String,Object>>)result.get("nodes");
            Map<String,Map<String,Object>> measured=new HashMap<>();water.points().forEach(point->measured.put((String)point.get("id"),point));
            List<Map<String,Object>> compared=new ArrayList<>();
            for(Map<String,Object> node:nodes) {
                Map<String,Object> row=new LinkedHashMap<>(node),point=measured.get(node.get("id"));Object pressure=point==null?null:point.get("pressure");
                row.put("measuredMpa",pressure);row.put("deltaMpa",pressure instanceof Number value?((Number)node.get("pressureMpa")).doubleValue()-value.doubleValue():null);compared.add(row);
            }
            result.put("nodes",compared);result.put("asOf",at.toString());mapper.taskFinish(id,"completed",support.encode(result),null);
        }catch(org.springframework.web.server.ResponseStatusException error) {mapper.taskFinish(id,"failed",null,error.getReason());}
        mapper.audit(actor.username(),"model.run",id,support.encode(Map.of("modelId",modelId)));
        return tasks(actor).stream().filter(task->id.equals(task.get("id"))).findFirst().orElseThrow();
    }
    /** 返回授权任务，解析输入及结果 JSON。 */
    public List<Map<String,Object>> tasks(AccessService.Actor actor) {
        return scope(mapper.tasks(),actor).stream().map(row->{Map<String,Object> result=new LinkedHashMap<>(row);for(String field:List.of("input","result"))if(row.get(field) instanceof String value)result.put(field,support.object(value));return result;}).toList();
    }
}
