package cn.water;

import cn.water.mapper.OperationsMapper;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static cn.water.ModuleSupport.*;

/** 小批量 GeoJSON 导入，限制 WGS84 点和线，原子提交且不覆盖已有编号。 */
@Service
public class GisImportService {
    /** 空间资产持久化。 */
    private final OperationsMapper mapper;
    /** 已有分区查询。 */
    private final WaterService water;
    /** 几何与操作审计编码。 */
    private final ModuleSupport support;
    /** 注入空间导入依赖。 */
    public GisImportService(OperationsMapper mapper,WaterService water,ModuleSupport support){this.mapper=mapper;this.water=water;this.support=support;}
    /** 导入最多一百个要素，返回插入数；任一几何错误会回滚整批。 */
    @Transactional
    @SuppressWarnings("unchecked")
    public Map<String,Object> ingest(Map<String,Object> document,AccessService.Actor actor) {
        actor.require("admin");
        if(!"FeatureCollection".equals(document.get("type"))||!(document.get("features") instanceof List<?> features)||features.isEmpty()||features.size()>100)throw bad("必须提交含 1–100 个要素的 FeatureCollection");
        if(document.containsKey("crs"))throw bad("仅接收 WGS84 GeoJSON，不接受自定义 crs；地方坐标请先转换");
        int inserted=0;
        for(Object feature:features) {
            if(!(feature instanceof Map<?,?> raw))throw bad("要素格式不正确");Map<String,Object> item=(Map<String,Object>)raw;
            String id=text(item,"id",64);if(!id.matches("[A-Za-z0-9_-]+"))throw bad("资产编号格式不正确");
            if(!"Feature".equals(item.get("type"))||!(item.get("properties") instanceof Map<?,?>)||!(item.get("geometry") instanceof Map<?,?>))throw bad("缺少 Feature 属性或几何");
            Map<String,Object> properties=(Map<String,Object>)item.get("properties"),geometry=(Map<String,Object>)item.get("geometry");
            String zone=text(properties,"zoneId",64);actor.checkZone(zone);if(water.zones().stream().noneMatch(row->zone.equals(row.get("id"))))throw bad("分区不存在");
            if("Point".equals(geometry.get("type"))) {
                coordinate(geometry.get("coordinates"));
                updated(mapper.importPoint(id,text(properties,"name",100),zone,support.encode(geometry)));
                mapper.pointRules(id);
            } else if("LineString".equals(geometry.get("type"))) {
                if(!(geometry.get("coordinates") instanceof List<?> coordinates)||coordinates.size()<2||coordinates.size()>500)throw bad("管线需含 2–500 个坐标");
                coordinates.forEach(this::coordinate);double diameter=number(properties,"diameter",10,3000);if(diameter!=Math.rint(diameter))throw bad("口径须为整数毫米");
                if(coordinates.stream().distinct().count()<2)throw bad("管线至少需要两个不同位置");
                updated(mapper.importPipe(id,zone,(int)diameter,text(properties,"material",50),support.encode(geometry)));
            } else throw bad("仅支持 Point 或 LineString");
            inserted++;
        }
        mapper.audit(actor.username(),"gis.import",String.valueOf(inserted),"{}");return Map.of("inserted",inserted,"projection","EPSG:4326");
    }
    /** 检查经纬度顺序、数值和合法范围，拒绝将地方坐标误当经纬度。 */
    private void coordinate(Object coordinate) {
        if(!(coordinate instanceof List<?> pair)||pair.size()!=2||!(pair.get(0) instanceof Number longitude)||!(pair.get(1) instanceof Number latitude))throw bad("坐标必须是 [经度,纬度]");
        double lon=longitude.doubleValue(),lat=latitude.doubleValue();if(!Double.isFinite(lon)||!Double.isFinite(lat)||lon<-180||lon>180||lat<-85||lat>85)throw bad("WGS84 坐标超出范围");
    }
}
