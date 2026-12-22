package com.flytech.logic;

import appeng.api.networking.IGrid;
import appeng.api.stacks.*;
import com.flytech.FlyTech;
import com.flytech.blockentity.FleetMachine;
import com.flytech.net.FleetPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.*;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

/** Server-side selection. The wire carries row numbers and a revision, never positions or recipes. */
public final class Bridge {
    static final int SIZE=5;
    private static final Map<UUID,Bridge> sessions=new HashMap<>();
    private static int revision;
    private final int fleet;
    private final FleetMachine pad;
    private final Flagship ship;
    private final BlockPos mark;
    private final ServerLevel here;
    private int tab,page,version,count,reportPage;
    private String category="";
    private AEKey product;
    private final Map<AEKey,List<Workshop.Process>> routes=new LinkedHashMap<>();
    private int routeFilter,returnPage;
    private List<?> routeRows() {
        routes.clear();
        for(var h:here.getRecipeManager().getRecipes()) {
            var r=Workshop.describe(here,h);
            if(r!=null && ship.supports(r.type()) && DeckProvider.encodable(r))
                routes.computeIfAbsent(RecipeRouting.product(r),k->new ArrayList<>()).add(r);
        }
        if(product!=null) {
            var choices=routes.get(product);
            if(choices!=null) {
                choices.sort(Comparator.comparing(RecipeRouting::id));
                return choices;
            }
            product=null;
            message="该物品没有已安装的舰载样板";
        }
        var rules=RecipeRouting.get(here,fleet);
        return routes.keySet().stream().filter(k->switch(routeFilter) {
            case 1 -> routes.get(k).size()>1;
            case 2 -> !rules.lock(k).isEmpty() || routes.get(k).stream().anyMatch(rules::disabled);
            default -> true;
        }).sorted(Comparator.<AEKey>comparingInt(k->routes.get(k).size()).reversed()
                .thenComparing(AEKey::getId)).toList();
    }
    private final Map<String,Integer> factoryCounts=new HashMap<>();
    private long last=-1;
    private String message="";
    private List<?> rows=List.of();
    private Bridge(ServerPlayer p,int id,FleetMachine m,Flagship f,BlockPos pos) {
        fleet=id; pad=m; ship=f; mark=pos; here=p.serverLevel();
        tab=pos==null?0:1;
        if (!valid(p)) { tell(p,"请先用调度终端选定有权限的非零集群"); return; }
        sessions.put(p.getUUID(),this);
        refresh(p); send(p,true);
    }
    public static void clear(ServerPlayer p) { sessions.remove(p.getUUID()); }
    private static void tell(ServerPlayer p,String s) { p.displayClientMessage(Component.literal(s),true); }
    public static void mark(ServerPlayer p,BlockPos pos) {
        int id=p.getVehicle() instanceof Flagship f?f.fleet:p.getPersistentData().getInt("flytechSelected");
        new Bridge(p,id,null,null,pos.immutable());
    }
    static void openCore(ServerPlayer p,FleetMachine m) { new Bridge(p,m.fleet(),m,null,null); }
    public static void openPilot(ServerPlayer p) {
        if(p.getVehicle() instanceof Flagship f && f.allowed(p)) {
            f.stop(); new Bridge(p,f.fleet,null,f,null);
        }
    }
    private boolean owner(ServerPlayer p) { return FleetData.owner(FleetData.profile(here,fleet),p); }
    private boolean valid(ServerPlayer p) {
        if(p.serverLevel()!=here || p.isSpectator() || fleet<=0) return false;
        if(ship!=null) return p.getVehicle()==ship && ship.allowed(p);
        if(mark!=null) return p.isHolding(FlyTech.NAV_MARKER.get()) && owner(p);
        return pad!=null && !pad.isRemoved() && pad.getLevel()==here && pad.fleet()==fleet && pad.mayOperate(p)
                && p.blockPosition().closerThan(pad.getBlockPos(),10) && owner(p);
    }
    private CompoundTag link() { return ship!=null?ship.uplink:pad!=null?pad.options.getCompound("uplink"):new CompoundTag(); }
    private IGrid grid() { return FlightLog.network(here,fleet,link(),false); }
    private void refresh(ServerPlayer p) {
        version=++revision;
        var log=FlightLog.get(here);
        if(tab==5) {
            factoryCounts.clear();
            for(var holder:here.getRecipeManager().getRecipes()) {
                var r=Workshop.describe(here,holder);
                if(r!=null) factoryCounts.merge(r.type(),1,Integer::sum);
            }
        }
        rows=switch(tab) {
            case 1 -> List.copyOf(log.chart(fleet).values());
            case 2 -> Fleet.devices.stream().filter(d->d instanceof FleetMachine)
                    .map(d->(FleetMachine)d).filter(m->!m.isRemoved() && m.fleet()==fleet && m.mayOperate(p)
                            && m.enabled() && m.isOnline()).map(FlightLog::link).toList();
            case 3 -> here.getRecipeManager().getRecipes().stream().map(r->Workshop.describe(here,r))
                    .filter(Objects::nonNull).filter(r->ship.supports(r.type())).filter(r->category.isEmpty() || category.equals(r.type()))
                    .sorted(Comparator.comparing(Workshop.Process::type).thenComparing(a->a.holder().id())).toList();
            case 4 -> grid()==null?List.of():grid().getCraftingService().getCraftables(k->true).stream()
                    .sorted(Comparator.comparing(AEKey::getId)).toList();
            case 5 -> List.copyOf(ship.layout());
            case 6 -> routeRows();
            default -> List.of();
        };
        page=Math.min(page,maxPage());
    }
    private int size() { return tab==5?8:tab==6?4:SIZE; }
    private int maxPage() { return Math.max(0,(rows.size()-1)/size()); }
    static void command(ServerPlayer p,String input) {
        String[] parts=input.split(" ",2);
        String op=parts[0], arg=parts.length==2?parts[1].strip():"";
        if(op.equals("close")) { clear(p); return; }
        if(op.equals("lift") && !p.isPassenger()) {
            var near=p.level().getEntitiesOfClass(Flagship.class,p.getBoundingBox().inflate(Flagship.radius(FactoryCatalog.get(p.serverLevel()).extra()),96,Flagship.radius(FactoryCatalog.get(p.serverLevel()).extra())),
                    f->!f.isVehicle() && f.allowed(p) && f.inLiftRange(p));
            var craft=near.stream().min(Comparator.comparingDouble(f->f.distanceToSqr(p))).orElse(null);
            if(craft==null || !p.startRiding(craft)) tell(p,"请靠近已授权的空闲母舰，在舰体下方按 V");
            return;
        }
        if(p.getVehicle() instanceof Interceptor jet) {
            jet.input(p,op,arg); return;
        }
        if(p.getVehicle() instanceof Flagship f) {
            if(op.equals("launch")) {
                var session=sessions.get(p.getUUID());
                if(session!=null) session.close(p);
                Interceptor.launch(p,f); return;
            }
            if(op.equals("fly")) {
                try { f.controls(Integer.parseInt(arg)); } catch(NumberFormatException ignored) {}
                return;
            }
            if(op.equals("exit")) {
                var session=sessions.get(p.getUUID()); if(session!=null) session.close(p);
                f.stop(); p.stopRiding(); p.fallDistance=0; return;
            }
            if(op.equals("panel")) { openPilot(p); return; }
        }
        var s=sessions.get(p.getUUID());
        if(s==null) return;
        if(!s.valid(p)) { s.close(p); return; }
        long now=p.level().getGameTime();
        if(s.last!=now) { s.count=0; s.last=now; }
        if(++s.count>3) return;
        try { s.act(p,op,arg); } catch(NumberFormatException ignored) { return; }
        if(sessions.get(p.getUUID())==s) s.send(p,false);
    }
    private void act(ServerPlayer p,String op,String arg) {
        if(op.equals("poll")) return;
        message="";
        if(op.equals("tab") && mark==null) {
            int n=Integer.parseInt(arg);
            if(n<0 || n>7 || n>=3 && ship==null || n>=2 && !owner(p)) return;
            category=""; product=null; routeFilter=0; routes.clear(); tab=n; page=0; refresh(p); return;
        }
        if(tab==7 && owner(p) && ship!=null && op.equals("industry")) {
            if(arg.equals("prev")) reportPage=Math.max(0,reportPage-1);
            else if(arg.equals("more")) reportPage=Math.min(Math.max(0,(ship.industry.planner.report.size()-1)/3),reportPage+1);
            else {
                if(arg.startsWith("plan ")) reportPage=0;
                message=ship.industry.action(ship,p,arg);
            }
            return;
        }
        if((op.equals("install") || op.equals("uninstall")) && ship!=null && tab==5 && owner(p)) {
            for(var f:ship.layout()) if(f.id.equals(arg)) {
                if(op.equals("install") && factoryCounts.getOrDefault(f.title,0)==0) message="当前整合包中没有可用配方";
                else message=ship.changeModule(p,f,op.equals("install"));
                break;
            }
            return;
        }
        if(tab==6 && ship!=null && owner(p)) {
            if(op.equals("mode") && Set.of("SAVE","STOCK","YIELD","SMART").contains(arg)) {
                message=RecipeRouting.get(here,fleet).change(here,fleet,arg,null);
                version=++revision; return;
            }
            if(op.equals("show")) {
                routeFilter=Math.clamp(Integer.parseInt(arg),0,2);
                page=product==null?0:returnPage; product=null; refresh(p); return;
            }
        }
        if(op.equals("line") && tab==5 && owner(p)) {
            for(var f:ship.layout()) if(f.id.equals(arg) && ship.installed(f)) {
                category=f.title; tab=3; page=0; refresh(p); break;
            }
            return;
        }
        if(op.equals("filter") && tab==3 && owner(p)) {
            category=arg; page=0; refresh(p); return;
        }
        if(op.equals("page")) {
            page=Math.clamp((long)page+Integer.signum(Integer.parseInt(arg)),0,maxPage());
            version=++revision; return;
        }
        if(op.equals("build") && pad!=null) { message=Airframe.assemble(p,pad); return; }
        if(op.equals("board") && pad!=null) {
            if(pad.options.hasUUID("lastShip") && here.getEntity(pad.options.getUUID("lastShip")) instanceof Flagship f
                    && f.distanceToSqr(Airframe.origin(pad).getCenter())<144 && f.allowed(p) && !f.isVehicle() && p.startRiding(f)) {
                close(p); return;
            }
            message="附近没有可登舰的母舰"; return;
        }
        if(ship!=null && (op.equals("craft") || op.equals("smith"))) {
            close(p);
            var access=ContainerLevelAccess.create(here,ship.blockPosition());
            p.openMenu(new SimpleMenuProvider((id,inv,user)->op.equals("smith")?new SmithingMenu(id,inv,access) {
                @Override public boolean stillValid(net.minecraft.world.entity.player.Player player) { return player.getVehicle()==ship; }
            }:new CraftingMenu(id,inv,access) {
                @Override public boolean stillValid(net.minecraft.world.entity.player.Player player) { return player.getVehicle()==ship; }
            },
                    Component.literal(op.equals("smith")?"舰内锻造":"舰内工作台")));
            return;
        }
        var log=FlightLog.get(here);
        if((op.equals("save") || op.equals("sky") && mark!=null) && (mark!=null || ship!=null) && owner(p)) {
            if(!nameOK(arg)) { message="请输入 1–24 字航点名"; return; }
            var point=log.add(fleet,arg,here,mark==null?ship.blockPosition():op.equals("sky")?mark.above(48):mark);
            tab=1; refresh(p); page=maxPage(); message="已标记 "+point.name(); return;
        }
        String[] args=arg.split(" ",3);
        if(args.length<2 || Integer.parseInt(args[0])!=version) return;
        int row=Integer.parseInt(args[1]);
        if(row<0 || row>=size() || page*size()+row>=rows.size()) return;
        Object selected=rows.get(page*size()+row);
        if(tab==2 && owner(p) && op.equals("cloud") && selected instanceof CompoundTag port) {
            var m=FlightLog.port(here,fleet,port,false);
            if(m!=null && m.mayOperate(p)) {
                message=FleetCloud.get(here).toggle(fleet,port);
                var pos=m.getBlockPos().getCenter();
                Industry.effect((ServerLevel)m.getLevel(),pos,pos.add(0,4,0),5);
            }
            else message="端口不可用";
            version=++revision; return;
        }
        if(tab==4 && owner(p) && ship!=null && op.equals("sample") && selected instanceof AEKey key) {
            ship.industry.planner.sample=key; tab=7; page=0; refresh(p); return;
        }
        if(ship!=null && owner(p) && op.equals("routes") && tab>=3) {
            if(selected instanceof AEKey key) product=key;
            else if(selected instanceof Workshop.Process recipe && DeckProvider.encodable(recipe))
                product=RecipeRouting.product(recipe);
            else { message="此配方无法编码为 ME 样板"; return; }
            returnPage=tab==6?page:0; tab=6; page=0; refresh(p); return;
        }
        if(tab==6) {
            if(ship!=null && owner(p) && selected instanceof Workshop.Process recipe
                    && Set.of("pin","unpin","ban","allow").contains(op)) {
                if(!ship.supports(recipe.type()) || here.getRecipeManager().byKey(recipe.holder().id()).orElse(null)!=recipe.holder()) {
                    message="工厂或配方有变，请重新选择"; refresh(p); return;
                }
                message=RecipeRouting.get(here,fleet).change(here,fleet,op,recipe);
                version=++revision;
            }
            return;
        }
        if(selected instanceof FlightLog.Point point) {
            if(!point.equals(log.chart(fleet).get(point.id()))) { refresh(p); message="航点有变，请重新选择"; return; }
            if(op.equals("site") && ship!=null && owner(p)) {
                message=ship.industry.bind(point); tab=7; page=0; refresh(p); return;
            }
            if(op.equals("warp") && ship!=null) {
                message=ship.jump(p,point);
                if(message.startsWith("已抵达")) { tell(p,message); close(p); }
            } else if(owner(p) && (op.equals("delete") || op.equals("rename"))) {
                if(op.equals("rename") && (args.length!=3 || !nameOK(args[2]))) { message="请输入新名称"; return; }
                log.update(fleet,point.id(),op.equals("delete")?null:args[2]); refresh(p); message="星图已更新";
            }
        } else if(owner(p) && selected instanceof CompoundTag port && op.equals("link")) {
            if(FlightLog.network(here,fleet,port,false)==null) { message="端口离线"; return; }
            if(ship!=null) {
                if(ship.busy() || ship.workshop.hasOutput()) { message="请先等待 CPU 和回存完成"; return; }
                ship.workshop.cancel(); ship.disconnect(); ship.uplink=port.copy(); ship.syncPort();
            }
            else { pad.options.put("uplink",port.copy()); pad.setChanged(); }
            message="网络已连接"; tab=0; page=0; refresh(p);
        } else if(ship!=null && owner(p) && (op.equals("run") || op.equals("bulk"))) {
            var g=grid();
            if(g==null) { message="ME 已离线"; return; }
            if(selected instanceof Workshop.Process recipe) message=ship.workshop.run(p,g,recipe,op.equals("bulk"));
            if(selected instanceof AEKey key) ship.workshop.order(p,g,key);
        }
    }
    private static boolean nameOK(String s) { return !s.isBlank() && s.length()<=24 && s.chars().noneMatch(c->c<32 || c==167); }
    private void close(ServerPlayer p) {
        clear(p); var n=new CompoundTag(); n.putBoolean("bridge",true); n.putBoolean("close",true);
        PacketDistributor.sendToPlayer(p,new FleetPacket(n));
    }
    private CompoundTag detail(Object selected) {
        if(selected instanceof FlightLog.Point point) return point.save();
        if(selected instanceof CompoundTag t) {
            var tag=t.copy();
            tag.putBoolean("cloud",FleetCloud.get(here).linked(fleet,t));
            return tag;
        }
        var n=new CompoundTag();
        if(selected instanceof Factory f) {
            n.putString("item",f.id); n.putString("type",f.title); n.putBoolean("active",ship.installed(f));
            n.putInt("count",factoryCounts.getOrDefault(f.title,0));
        }
        if(selected instanceof Workshop.Process process) {
            n.putString("type",process.type());
            var rules=RecipeRouting.get(here,fleet);
            n.putBoolean("disabled",rules.disabled(process));
            if(tab==6) {
                var g=grid();
                var score=rules.score(fleet,process,g==null?new KeyCounter():g.getStorageService().getCachedInventory());
                for(var f:ship.layout()) if(ship.installed(f) && f.title.equals(process.type())) {
                    n.putString("factory",f.id); break;
                }
                n.putString("id",score.id());
                n.putBoolean("pinned",rules.lock(product).equals(score.id()));
                n.putDouble("cost",score.cost());
                n.putLong("stock",score.available());
                n.putBoolean("tools",score.tools());
            }
            var inputs=new ListTag();
            for(var i:process.inputs()) inputs.add(keyTag(i.choices().getFirst(),i.count(),i.tool()));
            n.put("inputs",inputs);
            var outputs=new ListTag();
            process.outputs().forEach((k,v)->outputs.add(keyTag(k,v,false)));
            n.put("outputs",outputs);
        }
        if(selected instanceof AEKey k) {
            n=keyTag(k,k instanceof AEFluidKey?1000:1,false);
            n.putString("label",k.getDisplayName().getString());
            if(tab==6) {
                var rules=RecipeRouting.get(here,fleet);
                n.putBoolean("locked",!rules.lock(k).isEmpty());
                n.putInt("choices",routes.get(k).size());
                n.putInt("bans",(int)routes.get(k).stream().filter(rules::disabled).count());
            }
        }
        return n;
    }
    private CompoundTag keyTag(AEKey k,long amount,boolean tool) {
        var n=new CompoundTag(); n.putString("key",k.getId().toString());
        n.putLong("amount",amount); n.putBoolean("fluid",k instanceof AEFluidKey); n.putBoolean("tool",tool);
        return n;
    }
    private void send(ServerPlayer p,boolean open) {
        var n=new CompoundTag();
        n.putBoolean("bridge",true); n.putBoolean("open",open); n.putInt("fleet",fleet);
        n.putString("filter",category); n.putInt("tab",tab); n.putInt("page",page); n.putInt("max",maxPage());
        n.putInt("version",version); n.putInt("total",rows.size());
        n.putBoolean("owner",owner(p)); n.putBoolean("pilot",ship!=null);
        if(mark!=null) n.putLong("mark",mark.asLong());
        if(pad!=null) {
            var materials=new ListTag();
            Airframe.needed(here,pad).forEach((b,num)->materials.add(keyTag(AEItemKey.of(b.asItem()),num,false)));
            n.put("materials",materials); n.putString("report",pad.report);
            n.putBoolean("busy",pad.options.contains("buildAt"));
        }
        n.put("port",link().copy()); n.putBoolean("online",grid()!=null);
        if(ship!=null) {

            if(tab==7 && owner(p)) n.put("industry",ship.industry.snapshot(ship,reportPage));
            n.putBoolean("busy",ship.busy());
            n.putInt("energy",ship.energy()); n.putLong("pos",ship.blockPosition().asLong());
            n.putLong("cool",Math.max(0,ship.cooldown-here.getGameTime()));
            if((tab==3 || tab==4) && message.isEmpty()) n.putString("job",ship.workshop.status);
        }
        if(tab==6) {
            var rules=RecipeRouting.get(here,fleet);
            n.putString("mode",rules.mode().name());
            n.putInt("show",routeFilter);
            if(product!=null) {
                var item=keyTag(product,1,false);
                item.putString("label",product.getDisplayName().getString());
                n.put("product",item);
                n.putString("lock",rules.lock(product));
                var g=grid();
                if(g!=null) routes.get(product).stream().filter(rules::allows)
                        .map(r->rules.score(fleet,r,g.getStorageService().getCachedInventory()))
                        .min(RecipeRouting.Score.ORDER).ifPresent(best->n.putString("best",best.id()));
            }
        }
        n.putInt("addons",FactoryCatalog.get(here).addonCount());
        n.putInt("length",Flagship.LENGTH+FactoryCatalog.get(here).extra());
        var list=new ListTag();
        for(int i=page*size();i<Math.min(rows.size(),(page+1)*size());i++) list.add(detail(rows.get(i)));
        n.put("rows",list); n.putString("message",message);
        PacketDistributor.sendToPlayer(p,new FleetPacket(n));
    }
}
