package com.flytech.client;

import com.flytech.net.FleetPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

public final class FleetScreen extends Screen {
    public static boolean indoor;
    private CompoundTag data;
    private final double[] history=new double[72];
    private int x,y,page,ticks,scroll;
    private EditBox input;
    private boolean overhead;
    private record Hit(int x,int y,int w,int h,String action) {}
    private final List<Hit> hits=new ArrayList<>();
    private static final int TEXT=0xffe7e9ff,MUTED=0xff9da8c6,CYAN=0xff64efff,PURPLE=0xffbf95ff,GREEN=0xff65f4ba,RED=0xffff798e;
    private FleetScreen(CompoundTag n) {
        super(Component.literal("飞天科技 · 集群调度"));
        data=n;
        page=n.contains("kind") && !n.getString("kind").equals("status_controller") ? 3 : 0;
    }
    public static void accept(CompoundTag n) {
        if(n.contains("frameFx")){FrameEffects.start(n);return;}
        if (n.contains("round")) { FlightInput.tracer(n); return; }
        if (n.contains("industryFx")) { IndustryEffects.receive(n); return; }
        if (n.contains("bridge")) { BridgeScreen.receive(n); return; }
        if (n.contains("rain")) { indoor=n.getBoolean("rain"); return; }
        var mc=Minecraft.getInstance();
        if (n.getBoolean("open")) mc.setScreen(new FleetScreen(n));
        else if (mc.screen instanceof FleetScreen s) {
            if (!n.getString("dim").equals(s.data.getString("dim")) || n.getInt("id")!=s.data.getInt("id"))
                Arrays.fill(s.history,0);
            s.data=n;
            System.arraycopy(s.history,1,s.history,0,71);
            s.history[71]=n.getDouble("usage");
        }
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() { if (++ticks%20==0) request(""); }
    private void request(String text) {
        if (text.length()<=256) PacketDistributor.sendToServer(new FleetPacket.Request(text));
    }
    @Override protected void init() {
        x=(width-318)/2; y=(height-230)/2;
        input=new EditBox(font,x+10,y+192,176,16,Component.literal("参数"));
        input.setMaxLength(220);
        input.setHint(Component.literal("编号或参数 · 再点对应按钮"));
        addRenderableWidget(input);
    }
    private void label(GuiGraphics g,String s,int a,int b,int color,int w) {
        g.drawString(font,font.plainSubstrByWidth(s,w),x+a,y+b,color,false);
    }
    private void box(GuiGraphics g,int a,int b,int w,int h,int color) {
        g.fill(x+a,y+b,x+a+w,y+b+h,color);
    }
    private int mx,my;
    private void button(GuiGraphics g,String title,int a,int b,int w,String action,boolean on) {
        boolean hover=mx>=a && mx<a+w && my>=b && my<b+16;
        box(g,a,b,w,16,hover ? 0xff51466e : on ? 0xff35305b : 0xff252b40);
        box(g,a,b+15,w,1,hover ? CYAN : on ? PURPLE : 0xff39435e);
        label(g,title,a+(w-Math.min(w-4,font.width(title)))/2,b+4,hover ? CYAN : on ? PURPLE : TEXT,w-4);
        hits.add(new Hit(a,b,w,16,action));
    }
    @Override public boolean mouseClicked(double ax,double ay,int key) {
        for (var h:hits) if (ax-x>=h.x && ax-x<h.x+h.w && ay-y>=h.y && ay-y<h.y+h.h) {
            var cmd=h.action;
            if(cmd.equals("quality"))FrameEffects.quality=(FrameEffects.quality+1)%4;
            else if(cmd.equals("showPlan")){page=6;request("survey");}
            else if(cmd.equals("viewPlan"))overhead=!overhead;
            else if (cmd.startsWith("@")) { page=Integer.parseInt(cmd.substring(1)); scroll=0; }
            else if (cmd.startsWith("~")) scroll=Math.max(0,scroll+Integer.parseInt(cmd.substring(1)));
            else {
                request(cmd.endsWith("?") ? cmd.substring(0,cmd.length()-1)+" "+input.getValue() : cmd);
                if (cmd.equals("id?")) page=0;
                if (page==6 && cmd.equals("work"))page=3;
            }
            setFocused(null);
            return true;
        }
        return super.mouseClicked(ax,ay,key);
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial) {
        mx=mouseX-x; my=mouseY-y; hits.clear();
        box(g,0,0,318,230,0xff485069); box(g,1,1,316,228,0xff10121d);
        box(g,1,1,316,21,0xff1e2132);
        int tint=data.contains("rgb") ? 0xff000000|data.getInt("rgb") : PURPLE;
        box(g,1,1,3,21,tint);
        label(g,"FLYTECH   /   "+(data.getInt("id")==0 ? "公共层" : data.getString("name"))+"  #"+data.getInt("id"),10,8,tint,144);
        label(g,data.contains("dim") ? data.getString("dim") : "未绑定飞行层",156,8,MUTED,157);
        String[] tabs={"网络地图","基地","设备列表","本机","集群"};
        for (int i=0;i<5;i++) button(g,tabs[i],10+i*60,27,58,"@"+i,page==i);
        box(g,9,48,300,138,0xff171b29);
        switch (page) {
            case 0 -> map(g,tint);
            case 1 -> settings(g);
            case 2 -> devices(g);
            case 3 -> local(g);
            case 5 -> hologram(g);
            case 6 -> blueprint(g);
            case 7 -> industrialFrame(g);
            case 8 -> operation(g);
            case 9 -> commandMap(g);
            default -> groups(g);
        }
        if (data.getBoolean("remote")) button(g,"选中 / 新建",190,192,70,"id?",false);
        button(g,"换层",264,192,44,"next",false);
        label(g,data.getString("msg").isBlank() ? "平板潜行右击绑定  ·  芯片右击安装  ·  ESC 退出" : data.getString("msg"),11,215,MUTED,299);
        super.render(g,mouseX,mouseY,partial);
    }
    private void line(GuiGraphics g,int x1,int y1,int x2,int y2,int c) {
        int n=Math.max(1,Math.max(Math.abs(x2-x1),Math.abs(y2-y1)));
        for (int i=0;i<=n;i++) box(g,x1+(x2-x1)*i/n,y1+(y2-y1)*i/n,1,1,c);
    }
    private void map(GuiGraphics g,int tint) {
        box(g,13,52,150,130,0xff0c101c);
        for (int i=0;i<10;i++) box(g,20+i*15,52,1,130,0xff1c243b);
        for (int i=0;i<9;i++) box(g,13,58+i*15,150,1,0xff1c243b);
        var pts=data.getList("points",10);
        int minX=Integer.MAX_VALUE,maxX=Integer.MIN_VALUE,minZ=minX,maxZ=maxX;
        for (var t:pts) {
            var p=BlockPos.of(((CompoundTag)t).getLong("pos"));
            minX=Math.min(minX,p.getX()); maxX=Math.max(maxX,p.getX());
            minZ=Math.min(minZ,p.getZ()); maxZ=Math.max(maxZ,p.getZ());
        }
        int ox=-1,oz=-1;
        for (var t:pts) {
            var v=(CompoundTag)t;
            if (!v.getBoolean("ok") || !v.getString("kind").equals("me_flyer")) continue;
            var p=BlockPos.of(v.getLong("pos"));
            ox=24+(p.getX()-minX)*126/Math.max(1,maxX-minX);
            oz=65+(p.getZ()-minZ)*96/Math.max(1,maxZ-minZ);
            break;
        }
        String hint="XZ  /  "+pts.size()+" 节点";
        for (int pass=0;pass<2;pass++) for (var t:pts) {
            var v=(CompoundTag)t;
            var p=BlockPos.of(v.getLong("pos"));
            int a=24+(p.getX()-minX)*126/Math.max(1,maxX-minX),b=65+(p.getZ()-minZ)*96/Math.max(1,maxZ-minZ);
            boolean anchor=v.getString("kind").equals("me_flyer");

            if (pass==0 && ox>=0 && v.getBoolean("ok") && v.getBoolean("linked")) line(g,ox,oz,a,b,0xff564282);
            if (pass==1) {
                box(g,a-3,b-3,7,7,0xff090917); box(g,a-2,b-2,5,5,!v.getBoolean("ok") ? RED : anchor ? tint : CYAN);
                if (Math.abs(mx-a)<=5 && Math.abs(my-b)<=5) hint=p.toShortString();
            }
        }
        label(g,hint,19,169,MUTED,140);
        int used=data.getInt("used"),max=data.getInt("max");
        label(g,"频道   "+used+" / "+(max<0 ? "∞" : max),172,56,TEXT,132);
        box(g,172,69,127,3,0xff343955);
        box(g,172,69,max<=0 ? 0 : Math.min(127,used*127/max),3,PURPLE);
        label(g,String.format("耗电   %.1f AE/t",data.getDouble("usage")),172,80,CYAN,132);
        box(g,172,94,127,29,0xff0d1320);
        double peak=Math.max(1,Arrays.stream(history).max().orElse(1));
        for (int i=1;i<72;i++) line(g,172+(i-1)*126/71,121-(int)(history[i-1]*25/peak),172+i*126/71,121-(int)(history[i]*25/peak),CYAN);
        double power=data.getDouble("power");
        label(g,power>=9e15 ? "储能   ∞ AE" : power>=1e6 ? String.format("储能   %.2f MAE",power/1e6) : String.format("储能   %.0f AE",power),172,129,TEXT,130);
        label(g,data.getBoolean("paid") ? String.format("基地   %.1f AE/t",data.getDouble("cost")) :
                data.getInt("id")==0 ? "公共层 · 基础护罩" : "未成型或供电不足",172,145,MUTED,132);
        button(g,"上升 1",172,162,61,"shift 1",false); button(g,"下降 1",237,162,61,"shift -1",false);
    }
    private void row(GuiGraphics g,CompoundTag values,int y,String... cmds) {
        int step=294/cmds.length;
        for (int i=0;i<cmds.length;i++) {
            var a=cmds[i].split("/");
            button(g,a[0],14+step*i,y,step-4,a[1],values.getBoolean(a[1]));
        }
    }
    private void settings(GuiGraphics g) {
        label(g,"基地所有者  /  紫色表示已开启  ·  气象机负责隔雨",15,55,MUTED,284);
        row(g,data,71,"能量地板/floor","回收/pickup","隔雨/dry","飞行/flight","生物过滤/exclude");
        row(g,data,92,"呼吸/pulse","隐墙/hide","RGB/rgb?","透明度/alpha?","改名/name?");
        row(g,data,113,"设备授权 ±/allow?","飞行授权 ±/pilots?","禁入名单/mobs?");
        button(g,"拦截护盾",15,134,72,"shield",data.getBoolean("shield"));
        label(g,"防箭矢、火球、爆炸 · 消耗 AE",94,138,TEXT,210);
        label(g,"禁入名单用英文逗号分隔，例如 cow,pig",15,154,MUTED,286);
        label(g,"当前  "+data.getString("mobs"),15,169,CYAN,285);
    }
    private void devices(GuiGraphics g) {
        var pts=data.getList("points",10);
        scroll=Math.min(scroll,Math.max(0,pts.size()-7));
        for (int i=0;i<7 && i+scroll<pts.size();i++) {
            var t=pts.getCompound(i+scroll);
            int y=55+i*15;
            box(g,16,y+2,4,4,t.getBoolean("ok") ? GREEN : RED);
            label(g,Component.translatable("block.flytech."+t.getString("kind")).getString(),25,y,TEXT,87);
            label(g,BlockPos.of(t.getLong("pos")).toShortString(),114,y,MUTED,100);
            label(g,t.getString("report"),216,y,CYAN,86);
        }
        label(g,"绿色 在线   /   红色 断线或暂停",15,166,MUTED,184);
        button(g,"上页",211,162,42,"~-7",false);button(g,"下页",258,162,42,"~7",false);
    }
    private void industry(GuiGraphics g,CompoundTag o,String kind){
        String fe=data.getInt("buffer")+" FE";
        if(Set.of("industry_hub","ship_production","dimension_core").contains(kind)&&data.contains("metrics")){
            label(g,data.getString("metrics"),15,69,TEXT,286);
            label(g,data.getString("energy"),15,82,PURPLE,285);
            label(g,data.getString("job").isBlank()?data.getString("status"):data.getString("job"),15,96,CYAN,285);
            String stock=data.getString("sample")+"   "+data.getLong("stock")+"   /   "+data.getLong("low")+" → "+data.getLong("goal");
            label(g,stock,15,110,GREEN,286);
            label(g,data.getString("analysis").isEmpty()?"输入   minecraft:iron_ingot,100,1000":data.getString("analysis"),15,123,MUTED,288);
            row(g,o,139,"设置目标/goal?","下一目标/cycle","试算缺料/analyze","全息图/@5");
            if(kind.equals("dimension_core"))row(g,o,161,"结构搭建/@7","维度联网/mesh","弹出卡/eject","暂停/pause");
            else row(g,o,161,"弹出升级/eject","暂停/pause");
            return;
        }
        label(g,"AE "+data.getString("cards")+"    "+fe,15,70,TEXT,286);
        if(kind.equals("infinite_core"))row(g,o,86,"弹出升级/eject","暂停/pause");
        else row(g,o,86,"弹出升级/eject","暂停/pause","放入原料/feed","取出缓存/collect");
        String info="可接 ME 或 FE · 原料也可从漏斗输入";
        if(kind.startsWith("area_"))info="同高同号四角 · 任意角供电 · 默认 0 号可用";
        switch(kind){
            case "area_builder" -> {
                row(g,o,108,"框选/capture","文件名/file?","保存/saveplan","读取/readplan",o.getBoolean("work")?"停止/work":"启动/work");
                row(g,o,129,"预览与材料/showPlan",o.getBoolean("autoBuild")?"自动补料 开/autoBuild":"自动补料 关/autoBuild");
                var dim=BlockPos.of(data.getLong("dimensions"));
                label(g,o.getInt("size")==0?"输入服务器 schematics 中的完整文件名":"蓝图  "+dims(dim)+"   ·   进度 "+data.getInt("progress")+" / "+o.getInt("size"),15,153,CYAN,285);
                label(g,"西北角内侧对齐  ·  顶层与四角同高",15,169,MUTED,285);return;
            }
            case "area_demolisher" -> {
                row(g,o,108,"拆除层数/depth?",o.getBoolean("work")?"停机/work":"确认拆除/work?");
                info="从本层向下 "+Math.max(1,o.getInt("depth"))+" 层，输入 CLEAR 确认";
            }
            case "area_import","area_export" -> {
                row(g,o,108,"设置资源 ID/filter?","清除此角/filter");
                info="四角合并 · 本角 "+(o.getString("filter").isBlank()?"未设置":o.getString("filter"));
            }
            case "crystal_refinery","reconstructor","ship_replicator","singularity_press" -> {
                row(g,o,108,"设置资源 ID/filter?");
                info="资源  "+o.getString("filter")+"   首槽  "+data.getString("material");
            }
            case "ship_mine" -> row(g,o,108,"资源下单/orders");
            case "ship_satellite" -> row(g,o,108,o.getBoolean("work")?"停止采集/work":"发射卫星/work");
            case "ship_transport" -> row(g,o,108,"输入航点编号后传送选区/jumpzone?");
            case "area_farm" -> {
                row(g,o,108,"指定种子 ID/filter?","清除此角/filter","资源下单/orders");
                info="四角合并 · 本角 "+(o.getString("filter").isBlank()?"未指定种子":o.getString("filter"));
            }
            default -> {
                if(com.flytech.logic.Structure.radius(kind)>0){
                    var plan=com.flytech.logic.IndustrialFrame.plan(kind);
                    boolean old=data.getBoolean("legacyFrame");
                    row(g,o,108,"结构预览/@7","运行设置/@8",old?"修复旧锚点/repairLegacy":"一键搭建/assemble");
                    info=old?"兼容旧结构 · 在结构预览中扩建":plan.dimensions()+"   缺框架 "+data.getInt("frameMetal")+"   缺水晶块 "+data.getInt("frameGlass");
                }
            }
        }
        label(g,info,15,135,CYAN,287);
        label(g,"升级卡右击安装  ·  G 查看演示",15,159,MUTED,284);
    }
    private void operation(GuiGraphics g){
        var o=data.getCompound("options");String k=data.getString("kind");
        label(g,Component.translatable("block.flytech."+k).getString()+"  ·  "+data.getString("report"),15,55,CYAN,287);
        String hint="接入 ME 后自动运行，潜行可查看缺失框架";
        switch(k){
            case "fusion_reactor" -> {row(g,o,75,"四倍超频/boost");hint="自动取用星璃水晶，超频时耗料同步提高";}
            case "artificial_sun" -> {row(g,o,75,"催熟作物/growth","维度常昼（管理员）/day");hint="同号同主设备自动无线受电";}
            case "dimension_core" -> row(g,o,75,"同号维度联网/mesh");
            case "dyson_sphere" -> {row(g,o,75,"跨维供电/relay");hint="储能  "+data.getString("reserve")+" FE";}
            case "quantum_matrix" -> hint="通电后在 ME 合成界面选择 1024 个独立 CPU";
            case "void_rift","space_elevator" -> {
                row(g,o,75,"锁定矿物 ID/mineral?","恢复随机/mineral","资源下单/orders");
                if(k.equals("space_elevator"))row(g,o,98,"输入维度 ID 派遣卫星/miningDim?","召回卫星/miningDim");
                hint=o.getBoolean("orbit")?"采矿卫星 · "+o.getString("miningDim"):"目标 · "+(o.getString("filter").isEmpty()?"随机":o.getString("filter"));
            }
            case "quantum_copier" -> {row(g,o,75,"扫描主手/scanItem",o.getBoolean("work")?"停止/work":"复制/work");hint="样品 · "+o.getString("sampleId")+"   每轮 65536 FE";}
            case "black_hole" -> {
                row(g,o,75,o.getBoolean("work")?"停止吞噬/eat":"确认吞噬/eat?","兑换工业奇点/redeem");
                label(g,"仅删除超过保留数的指定物品，每 512 点换一个奇点",15,101,RED,290);
                hint="输入示例  minecraft:cobblestone,4096,DELETE";
            }
            case "star_gate" -> {row(g,o,75,"自己/jumpSelf?","掉落物/jumpCargo?","动物/jumpMob?","母舰/jumpShip?");hint="输入集群航点编号，确保目的地已加载并有净空";}
            case "terraformer" -> {
                row(g,o,75,"石头填水/drainLand?","平整/flatLand?","挖空/digLand?","停止/stopLand");row(g,o,98,"文件名导入/file?","按图施工/buildLand");
                hint="先框选，修改地形前输入 CLEAR，平整保留底层";
            }
            case "universal_factory" -> hint="将机器放在结构内部第 1 至 23 层，接入 ME 查看样板";
            case "infinite_core" -> hint="ME 终端存取物品、流体及网络支持的能量类型";
            case "star_dock" -> {
                row(g,o,71,"建造母舰/launchCarrier","战机扩编/makeWing","制造无人机/makeDrone");
                row(g,o,92,"导入蓝图/blueprintFleet?","建造/buildFleet","修复/patchFleet","警戒/patrol","召回/haltFleet");
                row(g,o,113,"舰队指挥地图/@9");hint="战机需 16 颗量子星璃，无人机每架 1 颗，上限 12";
            }
        }
        label(g,hint,15,141,MUTED,289);row(g,o,163,"返回/@3","结构预览/@7");
    }
    private void commandMap(GuiGraphics g){
        var list=data.getList("ships",10);var o=data.getCompound("options");int span=512;
        for(var entry:list){var v=BlockPos.of(((CompoundTag)entry).getLong("rel"));span=Math.max(span,Math.max(Math.abs(v.getX()),Math.abs(v.getZ())));}
        box(g,14,53,137,106,0xff090f1b);box(g,82,53,1,106,0xff1d425c);box(g,14,106,137,1,0xff1d425c);box(g,80,104,5,5,PURPLE);
        String selected="点击亮点选择母舰";
        for(var entry:list){var t=(CompoundTag)entry;var v=BlockPos.of(t.getLong("rel"));int u=82+v.getX()*60/span,w=106+v.getZ()*46/span;
            boolean active=t.getBoolean("selected");box(g,u-3,w-3,7,7,active?GREEN:CYAN);hits.add(new Hit(u-5,w-5,11,11,"selectShip "+t.getString("uuid")));
            if(active)selected=t.getString("role")+" · "+t.getInt("energy")+" AE";
        }
        label(g,selected,156,56,CYAN,148);
        button(g,"设旗舰",156,71,71,"lead",false);button(g,"护航",230,71,72,"escort",false);
        button(g,"采矿",156,91,71,"miner?",false);button(g,"停止",230,91,72,"recall",false);
        button(g,"轨道炮",156,111,71,"barrage?",false);button(g,"装卸核心",230,111,72,"mountCore?",false);
        button(g,"跃迁",156,131,71,"relocate?",false);label(g,"输入航点号",232,135,MUTED,72);
        button(g,"返回",14,164,52,"@8",false);
        if(!list.isEmpty()){
            int next=0;for(int i=0;i<list.size();i++)if(list.getCompound(i).getBoolean("selected"))next=(i+1)%list.size();
            button(g,"下一艘",70,164,65,"selectShip "+list.getCompound(next).getString("uuid"),false);
        }
        label(g,"本维度 "+list.size()+" 艘 · 半径 "+span+" 格",143,168,MUTED,160);
    }
    private static String dims(BlockPos dim){return dim.getX()+"×"+dim.getY()+"×"+dim.getZ();}
    private void industrialFrame(GuiGraphics g){
        var plan=com.flytech.logic.IndustrialFrame.plan(data.getString("kind"));
        if(plan==null){page=3;return;}
        boolean old=data.getBoolean("legacyFrame");
        box(g,14,54,124,104,0xff0b1020);
        float angle=ticks*.013f+.6f;
        double s=Math.sin(angle),c=Math.cos(angle),span=Math.hypot(plan.width(),plan.depth());
        double scale=Math.min(115/span,96/(plan.height()+span*.34));
        for(var part:plan.parts()){
            double depth=part.x()*s+part.z()*c;
            int u=75+(int)Math.round((part.x()*c-part.z()*s)*scale);
            int v=105+(int)Math.round((plan.height()*.5-part.y()+depth*.34)*scale);
            int size=Math.max(2,(int)Math.ceil(scale));
            box(g,u-size/2,v-size/2,size,size,part.glass()?CYAN:depth>0?0xff769eba:0xff394e6a);
        }
        label(g,plan.dimensions()+"  ·  "+plan.parts().size()+" 块",146,57,CYAN,156);
        label(g,"材料          总数     还缺",146,74,MUTED,156);
        label(g,"工业框架",146,89,TEXT,67);label(g,""+plan.casing(),214,89,TEXT,38);label(g,""+data.getInt("frameMetal"),261,89,CYAN,40);
        label(g,"星璃水晶块",146,103,TEXT,67);label(g,""+plan.glass(),214,103,TEXT,38);label(g,""+data.getInt("frameGlass"),261,103,CYAN,40);
        String blocker=data.getString("frameBlocker");
        label(g,blocker.isEmpty()?"从背包、输入槽和 ME 取料":"受阻或未加载",146,121,blocker.isEmpty()?MUTED:RED,156);
        label(g,blocker.isEmpty()?(old?"扩建后改用大型结构":"控制器放在底层中央"):blocker,146,137,blocker.isEmpty()?MUTED:RED,156);
        var o=data.getCompound("options");
        String fx="特效 "+new String[]{"关","低","标准","极致"}[FrameEffects.quality]+"/quality";
        if(old)row(g,o,164,"返回/@3",fx,"修复旧锚点/repairLegacy","扩建为大型结构/assemble");
        else row(g,o,164,"返回/@3",fx,"一键搭建或修复/assemble");
    }
    private void blueprint(GuiGraphics g){
        var view=data.getCompound("survey");var dim=BlockPos.of(data.getLong("dimensions"));
        var options=data.getCompound("options");
        label(g,"施工预检   "+dims(dim),15,54,CYAN,141);
        label(g,view.getString("summary"),157,54,view.getInt("blocked")>0?RED:MUTED,148);
        box(g,14,67,136,78,0xff090f1b);
        for(int i=0;i<11;i++)box(g,22+12*i,67,1,78,0xff18253a);
        for(int i=0;i<6;i++)box(g,14,76+12*i,136,1,0xff18253a);
        double angle=overhead?0:ticks*.018,cos=Math.cos(angle),sin=Math.sin(angle);
        double length=Math.max(1,Math.hypot(dim.getX(),dim.getZ()));
        double scale=overhead?Math.min(124.0/Math.max(1,dim.getX()),67.0/Math.max(1,dim.getZ())):
                Math.min(124/length,68/(.42*length+dim.getY()));
        int dot=Math.clamp((int)scale,2,8);
        int[] points=view.getIntArray("points");
        for(int pass=0;pass<2;pass++)for(int v:points){
            int mode=v>>>24;
            if((mode==2)!=(pass==1))continue;
            double dx=(v&255)-(dim.getX()-1)*.5,dz=((v>>>8)&255)-(dim.getZ()-1)*.5;
            double dy=((v>>>16)&255)-(dim.getY()-1)*.5;
            int px=82+(int)Math.round((dx*cos-dz*sin)*scale)-dot/2;
            int py=106+(int)Math.round((overhead?dz:.42*(dx*sin+dz*cos)-dy)*scale)-dot/2;
            box(g,px,py,dot,dot,mode==2?RED:mode==1?GREEN:CYAN);
            if(dot>3)box(g,px,py+dot-2,dot,2,0x70041120);
        }
        if(points.length==0)label(g,options.getInt("size")==0?"请先载入蓝图":"等待检查结果…",35,101,MUTED,105);
        label(g,"待建",16,149,CYAN,28);label(g,"已有 "+view.getInt("existing"),47,149,GREEN,51);
        label(g,"受阻 "+view.getInt("blocked"),101,149,RED,52);
        label(g,"材料    "+view.getInt("page")+"/"+view.getInt("pages"),157,69,PURPLE,77);
        label(g,"需 / 缺 "+view.getInt("missing"),236,69,view.getInt("missing")>0?RED:GREEN,70);
        var rows=view.getList("rows",10);
        for(int i=0;i<rows.size();i++){
            var row=rows.getCompound(i);int lack=row.getInt("lack");
            label(g,row.getString("name"),157,83+11*i,TEXT,87);
            label(g,row.getInt("count")+" / "+lack,246,83+11*i,lack>0?RED:GREEN,59);
        }
        if(view.getBoolean("done")&&rows.isEmpty())label(g,"无待放置材料",157,92,MUTED,141);
        button(g,"上页",157,140,46,"partsBack",false);button(g,"下页",207,140,46,"partsNext",false);
        button(g,"重查",257,140,46,"survey",false);
        row(g,options,164,"返回/@3",overhead?"立体/viewPlan":"俯视/viewPlan","转 90°/turnPlan","东西镜像/mirrorPlan",options.getBoolean("work")?"停止/work":"开工/work");
    }
    private void hologram(GuiGraphics g){
        var nodes=data.getList("points",10);
        if(nodes.isEmpty())return;
        double angle=ticks*.012,cos=Math.cos(angle),sin=Math.sin(angle);
        var center=BlockPos.of(nodes.getCompound(0).getLong("pos"));
        double r=5;
        for(var entry:nodes)r=Math.max(r,Math.sqrt(center.distSqr(BlockPos.of(((CompoundTag)entry).getLong("pos")))));
        for(int j=-4;j<=4;j++){
            line(g,159+j*14-62,116+j*6+28,159+j*14+62,116+j*6-28,0xff28314c);
            line(g,159+j*14-62,116-j*6-28,159+j*14+62,116-j*6+28,0xff28314c);
        }
        String hover="全息图 · "+nodes.size()+" 台";
        for(var entry:nodes){
            var n=(CompoundTag)entry;
            var pos=BlockPos.of(n.getLong("pos")).subtract(center);
            int px=159+(int)((pos.getX()*cos+pos.getZ()*sin)*110/r);
            int py=116+(int)((pos.getZ()*cos-pos.getX()*sin)*36/r);
            int height=(int)(pos.getY()*36/r)+9;
            int color=n.getBoolean("ok")?CYAN:RED;
            line(g,px,py,px,py-height,color);
            box(g,px-3,py-height-3,7,7,0xff15192a);box(g,px-2,py-height-2,5,5,color);
            if(Math.abs(mx-px)<6&&Math.abs(my-py+height)<6)hover=Component.translatable("block.flytech."+n.getString("kind")).getString()+" · "+n.getString("report");
        }
        label(g,hover,15,53,CYAN,280);
    }
    private void local(GuiGraphics g) {
        if (!data.contains("kind")) { label(g,"请用平板右击设备进入本机设置",16,60,MUTED,284); return; }
        var o=data.getCompound("options");
        String k=data.getString("kind");
        label(g,Component.translatable("block.flytech."+k).getString()+"   "+data.getString("report"),15,55,CYAN,288);
        if(com.flytech.logic.Plant.supports(k)){industry(g,o,k);return;}
        var slots=data.getString("slots").isBlank() ? new String[0] : data.getString("slots").split(",");
        label(g,"AE "+data.getString("cards")+"   芯片 "+slots.length+"/6   "+String.join("  ",Arrays.stream(slots).map(id ->
                Component.translatable("item.flytech.chip_"+id).getString().replace("芯片","")).toList()),15,70,TEXT,284);
        row(g,o,85,"弹出芯片/eject","暂停/pause","区块 X/cx?","区块 Z/cz?");
        switch (k) {
            case "builder","hangar","projector" -> {
                row(g,o,107,"框选 "+o.getInt("size")+"/capture","保存/saveplan","读取/readplan",o.getBoolean("work")?"停机/work":"启动/work");
                if (k.equals("hangar")) {
                    String[] roles={"搬运","蜂群建造","修复","警戒"};
                    row(g,o,128,"任务 "+roles[o.getInt("role")%4]+"/role","绑定 A/target","过滤/filter?");
                    label(g,"能量 "+o.getInt("charge")+"/1024 AE   "+(o.contains("target")?"A "+BlockPos.of(o.getLong("target")).toShortString():""),15,151,TEXT,285);
                    label(g,"切换任务后启动 · 停机自动召回",15,168,MUTED,285);
                    return;
                }
            }
            case "mothership" -> {
                row(g,o,107,"标记船体/mark","预检 XYZ/preview?","确认移动/launch");
                button(g,"进入舰桥  ·  一键组装  /  网络  /  航点",14,130,290,"bridge",true);
                label(g,"旧船平移请手持平板输入 8,0,0，预检后确认",15,163,TEXT,286);
                return;
            }
            case "wireless_interface" -> row(g,o,107,"绑定 A/target","过滤/filter?","导出/export","运行/work");
            case "stock_keeper","recycler" -> {
                row(g,o,107,"物品 ID/filter?","保留量/limit?","运行/work");
                if (k.equals("recycler")) {
                    button(g,o.getBoolean("void")?"销毁已开启 · 切回压缩":"输入 DELETE 开启销毁",14,158,152,"void?",o.getBoolean("void"));
                    label(g,o.getString("filter")+" × "+o.getInt("limit"),15,133,TEXT,285);
                    label(g,"只处理超额库存",174,162,MUTED,129);
                    return;
                }
            }
            case "fabricator" -> row(g,o,107,"允许自动提交建材合成/work");
            case "portal" -> row(g,o,107,"设置频段/band?","激活传送门/work");
            case "harvester" -> row(g,o,108,"运行/work","采矿模式/mine","资源 ID/filter?");
            case "flying_storage_bus" -> label(g,"同一人放置四角 · 同高度同编号 · 任一角接网",15,111,MUTED,282);
            case "logistics" -> row(g,o,108,"运行/work","导出模式/export","资源 ID/filter?");
            case "chunk_destroyer" -> row(g,o,108,"最低 Y/bottom?","过滤/filter?","回填/fill","掉落表/loot");
            case "spatial" -> row(g,o,108,"频段/band?","空间传送/travel");
            case "quantum" -> row(g,o,108,"频段/band?");
            case "power_flyer" -> row(g,o,108,"优先级/priority?","每轮上限/limit?");
            case "graphite_terminal" -> row(g,o,108,"存入手持物品/put","输入 ID 取一组/take?");
            default -> label(g,"绑定相同编号后自动查找附近网络",15,111,MUTED,282);
        }
        String info=switch(k) {
            case "power_flyer" -> "优先级 "+o.getInt("priority")+"   上限 "+o.getInt("limit")+" AE";
            case "quantum","spatial" -> "频段 "+o.getInt("band");
            case "graphite_terminal" -> data.getString("inventory");
            case "flying_storage_bus" -> "向下 64 格，边线除外。直接读写物品和流体，不搬空容器。";
            case "builder" -> "在机器东侧向东、南、上方建造";
            case "projector" -> "导入选区或读取蓝图，启动后在上方旋转预览";
            case "mothership" -> "手持平板 · 输入位移如 8,0,0 · 预检后确认";
            case "portal" -> "同组同网频段 "+o.getInt("band")+" · 走上方块传送";
            case "stock_keeper" -> o.getString("filter")+" · 目标 "+o.getInt("limit")+" 件";
            case "fabricator" -> "为同组建造设备补料 · ME 网络需样板及合成 CPU";
            case "wireless_interface" -> (o.contains("target")?"A "+BlockPos.of(o.getLong("target")).toShortString():"未绑定")+"  "+o.getString("filter");
            default -> (o.contains("bottom") ? "Y "+o.getInt("bottom")+"  " : "")+"过滤  "+o.getString("filter");
        };
        var lines=font.split(Component.literal(info),280);
        for (int j=0;j<Math.min(2,lines.size());j++) g.drawString(font,lines.get(j),x+15,y+132+j*12,TEXT,false);
        label(g,"加载偏移  "+o.getInt("cx")+" , "+o.getInt("cz")+"   /   输入区块相对坐标 −8 至 8",15,165,MUTED,286);
    }
    private void groups(GuiGraphics g) {
        label(g,"输入 1–9999 选择或创建集群，0 为公共层",15,56,CYAN,288);
        var lines=font.split(Component.literal(data.getString("groups")),282);
        scroll=Math.min(scroll,Math.max(0,lines.size()-4));
        for (int i=0;i<4 && i+scroll<lines.size();i++) g.drawString(font,lines.get(i+scroll),x+15,y+74+i*14,TEXT,false);
        row(g,data,133,"母舰预检 dx,dy,dz/preview?","确认移动/launch");
        button(g,"上页",211,162,42,"~-4",false);button(g,"下页",258,162,42,"~4",false);
        button(g,"按输入值升降",15,162,113,"shift?",false);
    }
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float dt) {}
}
