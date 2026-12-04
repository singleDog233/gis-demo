package cn.water;

import java.util.*;
import static cn.water.ModuleSupport.*;

/** 单水源树状管网稳态求解器：连续方程累积流量、Hazen-Williams 计算沿程损失。 */
public final class HydraulicSolver {
    /** 禁止构造无状态工具类。 */
    private HydraulicSolver() {}
    /** 节点参数：id 业务编号，elevation 高程米，demandLps 需水升/秒，reservoir 是否水源。 */
    private record Node(String id,double elevation,double demandLps,boolean reservoir) {}
    /** 管段参数：length 米、diameter 毫米、roughness 为 Hazen-Williams 系数。 */
    private record Link(String id,String from,String to,double length,double diameter,double roughness) {}
    /** 内部已校验拓扑。 */
    private record Network(Map<String,Node> nodes,List<Link> links,Node root) {}
    /** 校验模型形状、数量和连通性，保存配置前即可报错。 */
    public static void validate(Map<String,Object> model) { network(model); }
    /** 将 JSON 数组读取为对象列表，拒绝无类型或过大输入。 */
    @SuppressWarnings("unchecked")
    private static List<Map<String,Object>> items(Map<String,Object> model,String key,int limit) {
        if(!(model.get(key) instanceof List<?> list)||list.isEmpty()||list.size()>limit||list.stream().anyMatch(item->!(item instanceof Map)))throw bad(key+" 为空或超出允许规模");
        return (List<Map<String,Object>>)(List<?>)list;
    }
    /** 读取节点与管段，并确保恰好一个水源和无环连通图。 */
    private static Network network(Map<String,Object> model) {
        number(model,"supplyHead",1,300);Map<String,Node> nodes=new LinkedHashMap<>();
        for(Map<String,Object> item:items(model,"nodes",200)) {
            String id=text(item,"id",64);Node node=new Node(id,number(item,"elevation",-100,3000),number(item,"demandLps",0,10000),flag(item,"reservoir"));
            if(nodes.putIfAbsent(id,node)!=null)throw bad("模型节点编号重复");
        }
        List<Node> roots=nodes.values().stream().filter(Node::reservoir).toList();
        if(roots.size()!=1)throw bad("基础求解器要求恰好一个水源节点");
        List<Link> links=new ArrayList<>();Set<String> ids=new HashSet<>();
        for(Map<String,Object> item:items(model,"links",199)) {
            Link link=new Link(text(item,"id",64),text(item,"from",64),text(item,"to",64),number(item,"length",0.1,100000),number(item,"diameter",10,3000),number(item,"roughness",20,160));
            if(!nodes.containsKey(link.from())||!nodes.containsKey(link.to())||link.from().equals(link.to())||!ids.add(link.id()))throw bad("管段端点不存在、自连接或编号重复");
            links.add(link);
        }
        if(links.size()!=nodes.size()-1)throw bad("仅支持无环树状管网，管段数须为节点数减一");
        Set<String> visited=new HashSet<>();visit(roots.getFirst().id(),null,links,visited);
        if(visited.size()!=nodes.size())throw bad("模型包含不连通节点");
        return new Network(nodes,links,roots.getFirst());
    }
    /** 深度遍历校验环路，节点数限制为二百避免无界递归。 */
    private static void visit(String id,String parent,List<Link> links,Set<String> visited) {
        if(!visited.add(id))throw bad("模型存在环路");
        for(Link link:links) {String next=neighbor(link,id);if(next!=null&&!next.equals(parent))visit(next,id,links,visited);}
    }
    /** 返回与当前节点相连的另一端，非关联管段返回空。 */
    private static String neighbor(Link link,String id) { return link.from().equals(id)?link.to():link.to().equals(id)?link.from():null; }
    /** 计算下游总需水，升/秒转换为立方米/秒，供管段流量计算。 */
    private static double demand(String id,String parent,Network network,double scale,Map<String,Double> flow) {
        Node node=network.nodes().get(id);double total=node.reservoir()?0:node.demandLps()*scale/1000;
        for(Link link:network.links()) {String next=neighbor(link,id);if(next==null||next.equals(parent))continue;double child=demand(next,id,network,scale,flow);flow.put(link.id(),child);total+=child;}
        return total;
    }
    /** 从水源逐段扣除沿程损失，输出节点计算压力和管段有向流量。 */
    private static void heads(String id,String parent,double head,Network network,Map<String,Double> flow,List<Map<String,Object>> nodes,List<Map<String,Object>> links) {
        Node node=network.nodes().get(id);
        nodes.add(Map.of("id",id,"headM",head,"pressureMpa",(head-node.elevation())*0.00980665,"elevationM",node.elevation()));
        for(Link link:network.links()) {
            String next=neighbor(link,id);if(next==null||next.equals(parent))continue;
            double volume=flow.get(link.id()),diameterM=link.diameter()/1000;
            double loss=10.67*link.length()*Math.pow(volume,1.852)/(Math.pow(link.roughness(),1.852)*Math.pow(diameterM,4.8704));
            links.add(Map.of("id",link.id(),"from",id,"to",next,"flowLps",volume*1000,"headLossM",loss,"velocityMps",volume/(Math.PI*diameterM*diameterM/4)));
            heads(next,id,head-loss,network,flow,nodes,links);
        }
    }
    /** 执行受限稳态计算；负压力保留为不可满足需水的警示，不截断为零。 */
    public static Map<String,Object> solve(Map<String,Object> model,double demandScale,double supplyHead) {
        if(!Double.isFinite(demandScale)||demandScale<0||demandScale>5||!Double.isFinite(supplyHead)||supplyHead<1||supplyHead>300)throw bad("工况倍率或水源水头超出范围");
        Network network=network(model);Map<String,Double> flow=new HashMap<>();
        double supply=demand(network.root().id(),null,network,demandScale,flow);
        List<Map<String,Object>> nodes=new ArrayList<>(),links=new ArrayList<>();
        heads(network.root().id(),null,supplyHead,network,flow,nodes,links);
        return new LinkedHashMap<>(Map.of("engine","tree-hazen-williams-v1","validated",false,"supplyLps",supply*1000,"nodes",nodes,"links",links,
            "warning","仅单水源树状稳态，需水为固定假设；无泵阀、环网、水质或瞬变求解，尚未校核，不能代替 EPANET 现场模型。"));
    }
}
