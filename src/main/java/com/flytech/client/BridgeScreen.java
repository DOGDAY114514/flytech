package com.flytech.client;

import com.flytech.logic.Airframe;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import java.util.*;

final class BridgeScreen extends Screen {
    private static final int WHITE=0xffedf0ff,DIM=0xffa5afcb,CYAN=0xff6eeaff,VIOLET=0xffc6a1ff,AMBER=0xffffc28b;
    private CompoundTag data;
    private int x,y,mx,my,ticks,row=-1,layer=-1;
    private String confirm="",tip="";
    private EditBox name,amount;
    private int section;
    private record Hit(int a,int b,int w,int h,String cmd) {}
    private final List<Hit> hits=new ArrayList<>();
    private BridgeScreen(CompoundTag n) { super(Component.literal("母舰 · 舰桥")); data=n; }
    static void receive(CompoundTag n) {
        var mc=Minecraft.getInstance();
        if(n.getBoolean("open")) mc.setScreen(new BridgeScreen(n));
        else if(mc.screen instanceof BridgeScreen s) {
            if(n.getBoolean("close")) { mc.setScreen(null); return; }
            if(n.getInt("version")!=s.data.getInt("version")) { s.row=-1; s.confirm=""; s.hits.clear(); }
            s.data=n;
        }
    }
    @Override public void renderBackground(GuiGraphics g,int x,int y,float dt) {}
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { FlightInput.send("close"); super.onClose(); }
    @Override public void tick() { if(++ticks%20==0) FlightInput.send("poll"); }
    @Override protected void init() {
        x=(width-318)/2; y=(height-230)/2;
        var old=name;
        name=new EditBox(font,x+10,y+176,126,15,Component.literal("航点名称"));
        name.setMaxLength(24); name.setHint(Component.literal("输入航点名称"));
        if(old!=null) name.setValue(old.getValue());
        addRenderableWidget(name);
        String value=amount==null?"64":amount.getValue();
        amount=new EditBox(font,x+10,y+110,73,15,Component.literal("保有 / 试算数量"));
        amount.setMaxLength(10);
        amount.setFilter(v->v.matches("[0-9]{0,10}") && (v.isEmpty() || Long.parseLong(v)<=Integer.MAX_VALUE));
        amount.setValue(value);
        addRenderableWidget(amount);
    }
    private boolean hover(int a,int b,int w,int h) { return mx>=a && mx<a+w && my>=b && my<b+h; }
    private void box(GuiGraphics g,int a,int b,int w,int h,int c) { g.fill(x+a,y+b,x+a+w,y+b+h,c); }
    private void text(GuiGraphics g,String s,int a,int b,int c,int w) {
        g.drawString(font,font.plainSubstrByWidth(s,w),x+a,y+b,c,false);
    }
    private void button(GuiGraphics g,String s,int a,int b,int w,String cmd,boolean active) {
        boolean over=hover(a,b,w,16);
        box(g,a,b,w,16,over?0xff434766:active?0xff393061:0xff272c43);
        box(g,a,b+15,w,1,over?CYAN:active?VIOLET:0xff39405d);
        text(g,s,a+Math.max(2,(w-font.width(s))/2),b+4,over?CYAN:active?VIOLET:WHITE,w-3);
        hits.add(new Hit(a,b,w,16,cmd));
    }
    @Override public boolean mouseClicked(double ax,double ay,int key) {
        for(var h:hits) if(ax-x>=h.a && ax-x<h.a+h.w && ay-y>=h.b && ay-y<h.b+h.h) {
            String cmd=h.cmd;
            setFocused(null);
            if(cmd.startsWith("!")) { section=Integer.parseInt(cmd.substring(1)); confirm=""; return true; }
            if(cmd.equals("sample")) section=1;
            if(cmd.startsWith("#")) {
                row=Integer.parseInt(cmd.substring(1)); confirm="";
                if(data.getInt("tab")==1) name.setValue(data.getList("rows",10).getCompound(row).getString("name"));
            } else if(cmd.equals("layer")) { layer=layer==28?-1:layer+1; }
            else if((cmd.equals("cloud") || cmd.equals("warp") || cmd.equals("delete")
                    || (Set.of("industry laser","industry remote","industry build","industry cargo").contains(cmd)
                    && !data.getCompound("industry").getBoolean(cmd.substring(9))) || cmd.startsWith("uninstall ") || cmd.equals("bulk")) && !confirm.equals(cmd)) confirm=cmd;
            else {
                if(Set.of("warp","delete","rename","link","run","bulk","routes","cloud","site","sample").contains(cmd))
                    cmd+=" "+data.getInt("version")+" "+row;
                if(cmd.equals("sky") || cmd.equals("save") || cmd.startsWith("rename ")) cmd+=" "+name.getValue();
                if(cmd.equals("industry plan") || cmd.equals("industry keep")) {
                    if(amount.getValue().isEmpty() || Integer.parseInt(amount.getValue())<1) return true;
                    cmd+=" "+amount.getValue();
                }
                FlightInput.send(cmd); confirm="";
            }
            return true;
        }
        return super.mouseClicked(ax,ay,key);
    }
    private String at(CompoundTag t) { return BlockPos.of(t.getLong("pos")).toShortString(); }
    private String location(CompoundTag t) { return t.getString("dim").replace("minecraft:","")+"   "+at(t); }
    private String port(CompoundTag t) { return Component.translatable("block.flytech."+t.getString("name")).getString(); }
    private ItemStack icon(CompoundTag n) {
        var id=ResourceLocation.parse(n.getString("key"));
        if(n.getBoolean("fluid")) return new ItemStack(BuiltInRegistries.FLUID.get(id).getBucket());
        return new ItemStack(BuiltInRegistries.ITEM.get(id));
    }
    private String label(CompoundTag n) {
        var stack=icon(n);
        long count=n.getLong("amount");
        return (stack.isEmpty()?n.getString("key"):stack.getHoverName().getString())
                +(n.getBoolean("fluid")?" "+count+"mB":count==1?"":" ×"+count)+(n.getBoolean("tool")?"*":"");
    }
    private String compactInputs(ListTag list) {
        var join=new StringJoiner(" + ");
        for(var tag:list) {
            var part=(CompoundTag)tag;
            var stack=icon(part);
            if(part.getBoolean("fluid") && part.getLong("amount")==1000 && !stack.isEmpty())
                join.add(stack.getHoverName().getString()+(part.getBoolean("tool")?"*":""));
            else join.add(label(part));
        }
        return join.toString();
    }
    private String ingredients(ListTag list) {
        var join=new StringJoiner(" + ");
        for(var tag:list) join.add(label((CompoundTag)tag));
        return join.toString();
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial) {
        mx=mouseX-x; my=mouseY-y; tip=""; hits.clear();
        int tab=data.getInt("tab");
        boolean pilot=data.getBoolean("pilot"),marker=data.contains("mark"),owner=data.getBoolean("owner");
        name.visible=tab==1 && owner;
        amount.visible=tab==7 && section==1;
        box(g,0,0,318,230,0xff515772); box(g,1,1,316,228,0xff0e101b);
        box(g,1,1,316,21,0xff1e2134); box(g,1,1,3,21,VIOLET);
        text(g,"FT   /   "+(marker?"虚空航标":pilot?"母舰驾驶舱":"母舰发射台")+"   #"+data.getInt("fleet"),10,8,VIOLET,160);
        boolean on=data.getBoolean("online");
        text(g,marker?BlockPos.of(data.getLong("mark")).toShortString():(pilot?data.getInt("energy")+" AE    ":"")+
                (on?"ME 在线":"ME 未连接"),174,8,on||marker?CYAN:AMBER,136);
        if(marker) text(g,"右击位置已锁定 · 输入名称保存，选中已有航点可编辑",10,32,DIM,297);
        else {
            String[] tabs={"总览","航点","网络","加工","样板","工厂","调度","工业"};
            int count=owner?pilot?8:3:2;
            for(int i=0;i<count;i++) button(g,tabs[i],9+300/count*i,27,300/count-2,"tab "+i,tab==i);
        }
        if(tab==0) overview(g,pilot);
        else if(tab==5) factories(g);
        else if(tab==6) routing(g);
        else if(tab==7) industry(g);
        else list(g,tab,owner,pilot,marker);
        String msg=data.getString("message");
        if(msg.isBlank()) msg=data.getString("job");
        if(confirm.startsWith("uninstall ")) msg="再次点击拆卸 · 设备退回 ME，撤下对应样板";
        else if(confirm.equals("bulk")) msg="再次点击将用尽可用材料 · 单批最多 2,147,483,647 次";
        else if(confirm.equals("cloud")) msg="再次点击切换该 ME 网络的舰队云仓读写授权";
        else if(confirm.startsWith("industry ")) msg=switch(confirm) {
            case "industry build" -> "确认从 ME 扣料建造 · 跳过被占用的位置";
            case "industry cargo" -> "确认顶部投入样本 · 从底部回收非样本物品";
            default -> "确认开采真实矿石 · 矿石方块会从世界移除";
        };
        else if(!confirm.isBlank()) msg=confirm.equals("warp")?"再次点击确认跃迁 · 消耗 4096 AE":"再次点击将永久删除选中航点";
        text(g,msg.isBlank()?switch(tab) {
            case 1 -> "选择航点 · 目的地需要 103 × 93 × "+data.getInt("length")+" 的净空";
            case 2 -> "选择同集群的在线设备作为网络接入点";
            case 3 -> "* 为保留的模具或介质 · 每次加工 256 AE";
            case 5 -> "检测到 "+data.getInt("addons")+" 个关联模组 · 从 ME 安装或退回设备";
            case 6 -> data.contains("product")?"产 = 每批产量 · 耗 = 单位原料消耗 · 悬停查看详情":"同产物的配方排在前面 · 点击产物比较或指定配方";
            case 7 -> data.getCompound("industry").getString("state")+"  /  点击快捷栏取样 · 航点页可设作业点";
            case 4 -> "向目标网络的合成 CPU 提交 1 件或 1 桶";
            default -> pilot?"WASD 移动 · 空格升 · 潜行降 · 疾跑加速":"核心上方 24 格组装 · 宽 103 高 93 长 "+data.getInt("length");
        }:msg,10,215,msg.isBlank()?DIM:AMBER,298);
        super.render(g,mouseX,mouseY,partial);
        if(!tip.isBlank()) g.renderTooltip(font,font.split(Component.literal(tip),Math.min(255,width-28)),mouseX,mouseY);
    }
    private void industry(GuiGraphics g) {
        var n=data.getCompound("industry");
        String[] titles={"资源采集","库存与分析","远程作业"};
        for(int i=0;i<3;i++) button(g,titles[i],9+76*i,47,73,"!"+i,section==i);
        button(g,"全部停机",237,47,71,"industry halt",false);
        var inv=Minecraft.getInstance().player.getInventory();
        for(int i=0;i<9;i++) {
            int a=10+i*21;
            var stack=inv.getItem(i);
            box(g,a,68,19,19,hover(a,68,19,19)?0xff475077:0xff222639);
            g.renderItem(stack,x+a+1,y+69);
            hits.add(new Hit(a,68,19,19,"industry pick "+i));
            if(!stack.isEmpty() && hover(a,68,19,19)) tip="点击取样 · "+stack.getHoverName().getString();
        }
        text(g,"当前样本",205,67,DIM,100);
        text(g,n.getString("sample"),205,79,CYAN,103);
        if(section==1) {
            text(g,"库存 "+n.getLong("stock")+"  /  保有 "+n.getLong("goal")+"  ·  "+n.getInt("goals")+" 项",10,93,WHITE,211);
            button(g,"下一目标",226,90,82,"industry next",false);
            button(g,"设保有",87,110,52,"industry keep",true);
            button(g,"移除",142,110,44,"industry keep 0",false);
            button(g,"试算",189,110,49,"industry plan",false);
            button(g,n.getBoolean("hold")?"恢复补货":"暂停补货",241,110,67,"industry hold",false);
            text(g,n.getString("status"),11,131,AMBER,295);
            box(g,9,144,299,43,0xff181d30);
            if(!n.contains("line0")) text(g,"填入数量后试算 AE2 合成链 · 流体以 mB 计",16,160,DIM,284);
            for(int i=0;i<3;i++) text(g,n.getString("line"+i),16,148+i*13,i==0?CYAN:WHITE,287);
            button(g,"‹",9,192,30,"industry prev",false);
            text(g,"分析 "+(n.getInt("page")+1)+" / "+(n.getInt("max")+1),48,196,DIM,95);
            button(g,"›",137,192,30,"industry more",false);
            button(g,"从 ME 样板选择",176,192,132,"tab 4",true);
            return;
        }
        text(g,"作业点  /  "+n.getString("site"),10,94,VIOLET,298);
        if(section==0) {
            task(g,n,"laser","轨道激光","舰底真实采矿 · 256 AE",108,0xffffb067);
            task(g,n,"void","虚空采矿","矿石 / "+n.getString("ore")+" · 2048 AE",135,VIOLET);
            task(g,n,"bio","生物模拟",n.getString("mob").isEmpty()?"先在作业点附近扫描":n.getString("mob")+" · 1024 AE",162,0xff62f5bd);
            button(g,"扫描生物",9,193,92,"industry scan",false);
            button(g,"选择作业点",105,193,98,"tab 1",false);
            button(g,"网络与云仓",207,193,101,"tab 2",true);
        } else {
            task(g,n,"remote","维度采矿","作业点下方真实采矿 · 512 AE",108,0xffff8789);
            task(g,n,"cargo","自动物流","上进下出 / "+n.getString("feed"),135,CYAN);
            task(g,n,"build","蓝图建造","扫描 "+n.getInt("cursor")+" / "+n.getInt("size")+" · 32 AE",162,AMBER);
            button(g,"导入框选蓝图",9,193,111,"industry import",true);
            button(g,"选择作业点",124,193,90,"tab 1",false);
            button(g,"网络与云仓",218,193,90,"tab 2",false);
        }
    }
    private void task(GuiGraphics g,CompoundTag n,String id,String title,String hint,int b,int color) {
        boolean active=n.getBoolean(id);
        box(g,9,b,299,25,active?0xff20293b:0xff191c2c);
        box(g,9,b,2,25,active?color:0xff434863);
        for(int j=0;j<8;j++) {
            int height=active?3+(int)(6+6*Math.sin(ticks*.32+j*.82)):3;
            box(g,16+2*j,b+13-height/2,1,height,active?color:DIM);
        }
        text(g,title,38,b+3,color,65);
        text(g,hint,38,b+14,DIM,194);
        text(g,n.getString(id+"Info"),112,b+3,active?WHITE:DIM,122);
        String cmd="industry "+id;
        button(g,confirm.equals(cmd)?"确认启动":active?"停止":"启动",237,b+4,67,cmd,active);
    }
    private void overview(GuiGraphics g,boolean pilot) {
        var t=data.getCompound("port");
        box(g,9,49,300,19,0xff1b2031);
        text(g,t.isEmpty()?"第一步 · 在 ME 网络页选择设备":port(t)+"    /    "+location(t),15,55,CYAN,286);
        box(g,9,72,109,116,0xff151a2c);
        for(int i=0;i<12;i++) { box(g,14+i*9,80,1,100,0xff23283d); box(g,14,80+i*9,100,1,0xff23283d); }
        tip="";
        Airframe.PARTS.forEach((pos,block)->{
            if(layer!=-1 && pos.getY()!=layer) return;
            int a=63+pos.getX(),b=130+pos.getZ()*4/5;
            int c=block==Blocks.AMETHYST_BLOCK?VIOLET:block==Blocks.TINTED_GLASS?0xff4481ae:
                    block==Blocks.BLACK_CONCRETE?0xff343851:block==Blocks.POLISHED_BLACKSTONE?0xff676c8c:
                    block==Blocks.IRON_BLOCK?WHITE:CYAN;
            box(g,a,b,1,1,c);
            if(hover(a,b,1,1)) tip=block.getName().getString()+"   Y+"+(24+pos.getY());
        });
        button(g,layer==-1?"组装骨架 · 北 ↑":"第 "+(layer+1)+" 层 · Y+"+(layer+24),9,191,109,"layer",false);
        if(pilot) {
            text(g,"母舰坐标   "+at(data),128,80,WHITE,178);
            box(g,128,102,175,5,0xff282e45); box(g,128,102,data.getInt("energy")*175/65536,5,CYAN);
            text(g,"储能    "+data.getInt("energy")+" / 65536 AE",128,115,DIM,178);
            long cool=data.getLong("cool");
            text(g,cool>0?"引擎冷却    "+(cool+19)/20+" 秒":"虚空引擎就绪",128,133,VIOLET,178);
            button(g,"航点与虚空跃迁",128,151,180,"tab 1",true);
            button(g,"工作台",128,171,88,"craft",false); button(g,"锻造台",220,171,88,"smith",false);
            button(g,"舰载机出击",128,191,88,"launch",true); button(g,"离开驾驶舱",220,191,88,"exit",false);
        } else {
            var list=data.getList("materials",10);
            text(g,"待补材料  /  创造模式免材料",128,75,VIOLET,180);
            for(int i=0;i<list.size();i++) {
                var entry=list.getCompound(i);
                text(g,label(entry),129,89+12*i,WHITE,178);
            }
            text(g,data.getString("report"),128,172,AMBER,180);
            button(g,data.getBoolean("busy")?"正在点火":list.isEmpty()?"点火升空":"一键搭建",128,191,90,"build",true);
            button(g,"登舰",222,191,86,"board",false);
        }
    }
    private void factories(GuiGraphics g) {
        var entries=data.getList("rows",10);
        text(g,"CPU  /  "+(data.getBoolean("busy")?"运行":"待机")+"  2,147,483,647 B · 同等并行",10,51,VIOLET,228);
        text(g,data.getInt("length")+" m",260,51,CYAN,48);
        for(int i=0;i<entries.size();i++) {
            var f=entries.getCompound(i);
            int a=9+i%2*151,b=65+i/2*32;
            boolean active=f.getBoolean("active");
            String id=f.getString("item");
            String cmd=(active?"uninstall ":"install ")+id;
            boolean over=hover(a,b,148,29);
            box(g,a,b,148,29,over?0xff343853:active?0xff162e38:0xff191e30);
            box(g,a,b,2,29,active?CYAN:VIOLET);
            var stack=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)));
            g.renderItem(stack,x+a+6,y+b+6);
            String kind=f.getString("type");
            if(kind.contains(":")) kind="附属";
            text(g,kind+"  /  "+f.getInt("count")+" 配方",a+27,b+4,active?CYAN:WHITE,82);
            text(g,stack.getHoverName().getString(),a+27,b+16,DIM,115);
            text(g,cmd.equals(confirm)?"确认":active?"拆卸":f.getInt("count")==0?"待适配":"安装",a+112,b+4,active?CYAN:VIOLET,34);
            if(over) tip=id+(active?" · 点击左侧查看配方":" · 从 ME 取出 1 件");
            if(active) hits.add(new Hit(a,b,105,29,"line "+id));
            hits.add(new Hit(a,b,148,29,cmd));
        }
        button(g,"上一页",9,195,58,"page -1",false);
        text(g,"甲板   "+(data.getInt("page")+1)+" / "+(data.getInt("max")+1)+"   ·   "+data.getInt("total")+" 座工厂",83,199,DIM,158);
        button(g,"下一页",250,195,58,"page 1",false);
    }
    private void routing(GuiGraphics g) {
        String[] modes={"SAVE","STOCK","YIELD","SMART"};
        String[] titles={"节省材料","库存优先","最大产量","智能调度"};
        String[] hints={"优先使用每单位成品消耗原料最少的配方","按当前原料库存可生产的成品数量排序","优先使用单次产量最高的配方","综合库存、单位材料、估算能耗和加工时间"};
        for(int i=0;i<4;i++) {
            button(g,titles[i],9+i*76,48,73,"mode "+modes[i],modes[i].equals(data.getString("mode")));
            if(hover(9+i*76,48,73,16)) tip=hints[i]+"，有现货的配方优先";
        }
        var entries=data.getList("rows",10);
        int filter=data.getInt("show");
        boolean detail=data.contains("product"),locked=!data.getString("lock").isEmpty();
        if(detail) {
            var item=data.getCompound("product");
            button(g,"‹ 返回",9,68,48,"show "+filter,false);
            g.renderItem(icon(item),x+62,y+68);
            text(g,item.getString("label"),82,72,WHITE,158);
            if(locked) {
                button(g,"解除锁定",241,68,67,"unpin "+data.getInt("version")+" 0",true);
                if(hover(241,68,67,16)) tip="已指定 "+data.getString("lock")+"，解除后恢复自动选择";
            } else text(g,"自动选择",255,72,CYAN,52);
        } else {
            String[] filters={"全部产物","多配方","已设规则"};
            for(int i=0;i<3;i++) button(g,filters[i],9+i*101,68,98,"show "+i,filter==i);
        }
        if(entries.isEmpty()) text(g,filter==0?"暂无舰载样板，请先安装工厂":"没有符合条件的产物，试试全部产物",21,114,DIM,270);
        for(int i=0;i<entries.size();i++) {
            var t=entries.getCompound(i);
            int b=88+i*25;
            String at=" "+data.getInt("version")+" "+i;
            boolean over=hover(9,b,300,23);
            boolean best=detail && t.getString("id").equals(data.getString("best"));
            box(g,9,b,300,23,over?0xff323853:best?0xff162e38:0xff191d2d);
            box(g,9,b,2,23,best?CYAN:0xff444364);
            if(!detail) {
                g.renderItem(icon(t),x+15,y+b+3);
                text(g,t.getString("label"),37,b+7,WHITE,140);
                int bans=t.getInt("bans");
                text(g,t.getInt("choices")+" 种"+(bans>0?"  禁 "+bans:""),180,b+7,bans>0?AMBER:DIM,68);
                text(g,t.getBoolean("locked")?"已锁定  ›":"查看  ›",251,b+7,CYAN,54);
                hits.add(new Hit(9,b,300,23,"routes"+at));
                if(over) tip=t.getString("key");
                continue;
            }
            boolean ban=t.getBoolean("disabled"),pin=t.getBoolean("pinned");
            String needs=ingredients(t.getList("inputs",10));
            String out=ingredients(t.getList("outputs",10));
            var primary=t.getList("outputs",10).getCompound(0);
            String unit=primary.getBoolean("fluid")?"mB":"";
            String cost=java.math.BigDecimal.valueOf(t.getDouble("cost")).round(new java.math.MathContext(4)).stripTrailingZeros().toPlainString();
            String stock=!data.getBoolean("online")?"离线":!t.getBoolean("tools")?"缺工具":"可做 "+t.getLong("stock")+unit;
            String machine=t.getString("type");
            if(t.contains("factory")) {
                var factory=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(t.getString("factory"))));
                g.renderItem(factory,x+14,y+b+3);
                machine=factory.getHoverName().getString();
            }
            text(g,pin?"锁定":ban?"禁用":locked?"停用":best?"首选":"候选",34,b+3,ban?AMBER:best?CYAN:DIM,25);
            String summary=compactInputs(t.getList("inputs",10));
            if(font.width(summary)>155) summary=font.plainSubstrByWidth(summary,143)+"…";
            text(g,summary,59,b+3,ban?DIM:WHITE,155);
            text(g,"产 "+primary.getLong("amount")+unit+"   耗 "+cost+"   "+stock,34,b+13,DIM,180);
            if(hover(9,b,207,23)) tip=machine+"  /  "+t.getString("id")+"\n"+needs+" → "+out+"\n"+stock;
            if(!ban && !pin) button(g,"指定",218,b+3,43,"pin"+at,false);
            if(!pin) button(g,ban?"启用":"禁用",264,b+3,41,(ban?"allow":"ban")+at,ban);
            else text(g,"已指定",249,b+7,VIOLET,54);
        }
        button(g,"上一页",9,193,58,"page -1",false);
        text(g,(data.getInt("page")+1)+" / "+(data.getInt("max")+1)+"   ·   "+data.getInt("total")+(detail?" 条配方":" 种产物"),107,197,DIM,139);
        button(g,"下一页",250,193,58,"page 1",false);
    }
    private void list(GuiGraphics g,int tab,boolean owner,boolean pilot,boolean marker) {
        var list=data.getList("rows",10);
        for(int i=0;i<list.size();i++) {
            int y=48+i*24;
            boolean over=hover(9,y,300,23);
            box(g,9,y,300,23,over?0xff353850:row==i?0xff302954:0xff191d2d);
            box(g,9,y,2,23,row==i?VIOLET:0xff343951);
            var t=list.getCompound(i);
            if(tab<=2) {
                text(g,tab==1?t.getString("name"):port(t),16,y+3,WHITE,280);
                text(g,location(t),16,y+13,DIM,275);
                if(tab==2 && t.getBoolean("cloud")) text(g,"云仓",258,y+7,VIOLET,30);
                if(tab==2 && t.getUUID("uuid").equals(data.getCompound("port").hasUUID("uuid")?data.getCompound("port").getUUID("uuid"):null)) text(g,"✓",293,y+7,CYAN,14);
            } else if(tab==3) {
                var out=t.getList("outputs",10);
                var input=t.getList("inputs",10);
                String title=out.isEmpty()?"蒸发 · 无产物":ingredients(out);
                String needs=ingredients(input);
                if(t.getBoolean("disabled")) title="已禁用 · "+title;
                if(!out.isEmpty()) g.renderItem(icon(out.getCompound(0)),x+15,this.y+y+3);
                text(g,t.getString("type").contains(":")?"附属":t.getString("type"),36,y+7,CYAN,31);
                text(g,title,70,y+3,WHITE,230); text(g,needs,70,y+13,DIM,230);
                if(over && font.width(needs)>230) tip=needs+" → "+title;
            } else {
                g.renderItem(icon(t),x+16,this.y+y+3);
                text(g,t.getString("label"),40,y+8,WHITE,265);
            }
            hits.add(new Hit(9,y,300,23,"#"+i));
        }
        if(list.isEmpty()) text(g,switch(tab) {
            case 1 -> "暂无航点 · 使用虚空航标或直接记录舰位";
            case 2 -> "无在线端口 · 检查设备绑定、供电和频道";
            case 3 -> "请先在工厂页安装对应设备";
            default -> "没有可用样板 · 检查网络和样板供应器";
        },20,88,DIM,280);
        if(tab==3) {
            var filters=new String[]{"","压印","充能","浸泡","爆炸","熵变","熔炼","切石","装配"};
            for(int i=0;i<filters.length;i++) button(g,i==0?"全部":filters[i],9+33*i,175,31,
                    "filter "+filters[i],filters[i].equals(data.getString("filter")));
        }
        if(tab==1 && owner) {
            if(pilot || marker) button(g,marker?"原位标记":"记录舰位",142,176,62,"save",true);
            if(row>=0) {
                button(g,"改名",208,176,44,"rename",false);
                button(g,confirm.equals("delete")?"确认删除":"删除",256,176,52,"delete",false);
            }
        }
        button(g,"‹",9,195,24,"page -1",false);
        text(g,(data.getInt("page")+1)+" / "+(data.getInt("max")+1)+"   ·   "+data.getInt("total"),39,199,DIM,95);
        button(g,"›",136,195,24,"page 1",false);
        if(marker) button(g,"标记上空 +48",168,195,140,"sky",true);
        if(row>=0) {
            if(tab==1 && pilot) {
                if(owner) button(g,"设作业点",164,195,69,"site",false);
                button(g,confirm.equals("warp")?"确认跃迁":"虚空跃迁",236,195,72,"warp",true);
            }
            if(tab==2) {
                button(g,confirm.equals("cloud")?"确认":list.getCompound(row).getBoolean("cloud")?"断开云仓":"接入云仓",164,195,69,"cloud",false);
                button(g,"连接网络",236,195,72,"link",true);
            }
            if(tab==3 || tab==4) button(g,"调度",165,195,39,"routes",false);
            if(tab==3 && !list.getCompound(row).getBoolean("disabled")) {
                button(g,"一次",207,195,39,"run",true);
                button(g,confirm.equals("bulk")?"确认批量":"最大批量",249,195,59,"bulk",false);
            }
            if(tab==4) {
                button(g,"取样",207,195,39,"sample",false);
                button(g,"提交合成",249,195,59,"run",true);
            }
        }
    }
}
