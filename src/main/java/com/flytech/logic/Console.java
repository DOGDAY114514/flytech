package com.flytech.logic;

import com.flytech.FlyTech;
import com.flytech.blockentity.*;
import com.flytech.net.FleetPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;
import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;

public final class Console {
    private static final class Session {
        int id, index;
        long last=-1;
        int commands;
        OwnedMachine local;
        boolean backpack;
        String message="";
    }
    private static final Map<UUID,Session> sessions=new HashMap<>();
    private static final Set<UUID> indoor=new HashSet<>();
    public static void clear(ServerPlayer p) { Bridge.clear(p); sessions.remove(p.getUUID()); indoor.remove(p.getUUID()); }
    public static void rain(ServerPlayer p,boolean dry) {
        if (dry ? indoor.add(p.getUUID()) : indoor.remove(p.getUUID())) {
            var n=new CompoundTag(); n.putBoolean("rain",dry);
            PacketDistributor.sendToPlayer(p,new FleetPacket(n));
        }
    }
    static void backpack(ServerPlayer p,FleetMachine m){open(p,m,true);}
    public static void open(ServerPlayer p,OwnedMachine machine) {open(p,machine,false);}
    private static void open(ServerPlayer p,OwnedMachine machine,boolean backpack) {
        if (p.isSpectator() || machine!=null && !machine.mayOperate(p)) return;
        Session s=new Session();
        s.local=machine;s.backpack=backpack;
        s.id=machine==null ? p.getPersistentData().getInt("flytechSelected") : machine.fleet();
        if (!FleetData.allowed(p.serverLevel(),s.id,p)) s.id=0;
        if (machine!=null) {
            var views=list(p,s);
            for (int i=0;i<views.size();i++) {
                var a=views.get(i);
                if (a.level==p.level() && (machine instanceof StatusControllerBlockEntity sc ? sc.getLayerY()==a.y :
                        machine instanceof MeFlyerBlockEntity f ? a.flyers.contains(f) : a==Fleet.nearest(machine))) s.index=i;
            }
        }
        sessions.put(p.getUUID(),s);
        send(p,s,true);
    }
    private static boolean remote(ServerPlayer p) { return p.isHolding(FlyTech.REMOTE.get()); }
    private static List<Fleet.Layer> list(ServerPlayer p,Session s) {
        return Fleet.layers.stream().filter(a -> a.id==s.id && (a.id!=0 || a.level==p.level()))
                .sorted(Comparator.comparing((Fleet.Layer a)->a.level.dimension().location()).thenComparingInt(a->a.y)).toList();
    }
    private static Fleet.Layer current(ServerPlayer p,Session s) {
        var views=list(p,s);
        if (views.isEmpty()) return null;
        s.index=Math.floorMod(s.index,views.size());
        return views.get(s.index);
    }
    public static void act(ServerPlayer p,String input) {
        if (input.startsWith("air ")) { Bridge.command(p,input.substring(4)); return; }
        Session s=sessions.get(p.getUUID());
        if (s==null) return;
        var m=s.local;
        if (p.isSpectator() || !FleetData.allowed(p.serverLevel(),s.id,p)
                || (m==null ? !remote(p) : !s.backpack && m.getLevel()!=p.level() || m.isRemoved() ||
                !m.mayOperate(p) || m.fleet()!=s.id || (s.backpack ? !p.isHolding(FlyTech.INDUSTRY.get("void_pack").get())||Equipment.network(p)!=m :
                !p.blockPosition().closerThan(m.getBlockPos(),10)))) {
            sessions.remove(p.getUUID()); return;
        }
        long now=p.level().getGameTime();
        if (s.last!=now) s.commands=0;
        if (++s.commands>3 || s.last==now && input.isBlank()) return;
        s.last=now;
        if (!input.isBlank()) {
            try { s.message=change(p,s,input.trim()); }
            catch (IllegalArgumentException ex) { s.message="参数无效，请检查编号、数值或资源 ID"; }
        }
        send(p,s,false);
    }
    private static String change(ServerPlayer p,Session s,String input) {
        String[] parts=input.split(" ",2);
        String key=parts[0], arg=parts.length>1 ? parts[1].trim() : "";
        var l=p.serverLevel(); var m=s.local;
        var g=FleetData.profile(l,s.id);
        if(s.backpack&&!Set.of("put","take").contains(key))return "背包仅允许存取";
        if (key.equals("id") && remote(p)) {
            int id=Integer.parseInt(arg);
            if (!FleetData.select(l,id,p)) return "编号已占用或超出 0–9999";
            s.local=null; s.id=id; s.index=0;
            return "已选择 #"+id+" · 潜行用平板右击机器绑定";
        }
        if (remote(p) && (key.equals("preview") || key.equals("launch")))
            return Ship.command(p,s.id,arg,key.equals("launch"));
        if (key.equals("next")) { s.index++; return "已切换飞行层"; }
        if (key.equals("shift") && s.id>0 && remote(p)) {
            var a=current(p,s);
            int dy=Integer.parseInt(arg);
            return a!=null && FlyerRegistry.shiftLayer(a.level,a.y,dy,p,s.id) ? "升降中" : "路径被挡或无可用飞行层";
        }
        if (s.id>0 && FleetData.owner(g,p)) {
            FleetData.get(l).setDirty();
            switch (key) {
                case "name" -> { g.putString(key,arg.substring(0,Math.min(20,arg.length()))); return "已命名"; }
                case "rgb" -> { g.putInt(key,Math.clamp(Integer.parseInt(arg.replace("#",""),16),0,0xffffff)); return "已设置颜色"; }
                case "alpha" -> { g.putInt(key,Math.clamp(Integer.parseInt(arg),0,255)); return "已设置透明度"; }
                case "mobs" -> { g.putString(key,ids(arg)); return "已更新生物名单"; }
                case "pulse","hide","exclude","floor","dry","pickup","flight","shield" -> {
                    g.putBoolean(key,!g.getBoolean(key)); return "已更新基地设置";
                }
                case "allow","pilots" -> {
                    var target=l.getServer().getPlayerList().getPlayerByName(arg);
                    if (target==null) return "请填写在线玩家名";
                    var ids=new HashSet<>(Arrays.asList(g.getString(key).split(",")));
                    ids.remove("");
                    String uuid=target.getStringUUID();
                    boolean add=ids.add(uuid);
                    if (!add) ids.remove(uuid);
                    g.putString(key,String.join(",",ids));
                    return (add ? "已授权 " : "已移除 ")+arg;
                }
            }
        }
        if (m==null) return "先选择自己拥有的非零集群，或用平板右击设备";
        if (m instanceof ChunkDestroyerBlockEntity d && (d.isRunning() || d.isPreviewing())) return "调整前请停止采掘并关闭预览";
        var o=m.options;
        if (key.equals("eject")) { m.eject(); return "芯片已弹出"; }
        if (m instanceof FleetMachine fm) {
            fm.setChanged();
            if(fm.plant!=null){
                String response=IndustryPanel.action(p,fm,key,arg);
                if(response!=null)return response;
            }
            if (key.equals("bridge") && fm.kind.equals("mothership")) {
                Bridge.openCore(p,fm);
                return "舰桥";
            }
            if (key.equals("mark") && fm.kind.equals("mothership") && s.id>0 && FleetData.owner(g,p))
                return Ship.mark(p,fm);
            if (fm.kind.equals("recycler")) {
                if (key.equals("void")) {
                    if (!o.getBoolean("void") && (!arg.equals("DELETE") || Supply.item(fm)==null || !o.contains("limit")))
                        return "设定物品和保留量，输入 DELETE 确认销毁超额";
                    o.putBoolean("void",!o.getBoolean("void")); o.putBoolean("work",false);
                    return "模式已切换，请核对后启动";
                }
                if (List.of("filter","limit").contains(key)) { o.putBoolean("void",false); o.putBoolean("work",false); }
            }
            if (key.equals("role") && fm.kind.equals("hangar")) {
                o.putInt("role",(o.getInt("role")+1)%4);
                o.putBoolean("work",false); fm.scan=0;
                return "任务已切换，启动后派遣";
            }
            if (key.equals("target") && List.of("hangar","wireless_interface").contains(fm.kind)) {
                var sel=FlyerSelection.get(p);
                if (sel==null || !l.isLoaded(sel.a()) || !Claims.allowed(l,sel.a(),fm)
                        || !sel.a().closerThan(fm.getBlockPos(),fm.chip("range")?129:65)) return "请在航程内用框选器选容器为 A 点";
                o.putLong("target",sel.a().asLong()); o.putBoolean("work",false);
                return "已绑定 "+sel.a().toShortString();
            }
            if (List.of("builder","hangar","projector","area_builder").contains(fm.kind)) {
                if (key.equals("capture")) return Automation.capture(p,fm);
                if (key.equals("saveplan") && !o.getList("plan",10).isEmpty()) {
                    blueprints(p).put("flytechBlueprint",o.getList("plan",10).copy());
                    return "已保存至个人蓝图槽";
                }
                if (key.equals("readplan")) {
                    var plan=blueprints(p).getList("flytechBlueprint",10);
                    if (plan.isEmpty()) return "个人蓝图槽为空";
                    if(fm.kind.equals("area_builder")){
                        Blueprints.replace(fm,plan.copy());return "已载入 "+plan.size()+" 格 · 西北角内侧对齐";
                    }
                    var legacy=Blueprints.legacy(plan);
                    if(legacy==null)return "超过旧设备范围，请使用四角飞行建筑器";
                    o.put("plan",legacy); o.putLong("origin",BlockPos.ZERO.east().asLong());
                    o.putBoolean("work",false); fm.scan=0;
                    return "已载入 "+plan.size()+" 格，原点在设备东侧";
                }
            }
            if (key.equals("travel") && fm.kind.equals("spatial") && fm.isOnline() && fm.enabled() && fm.fleet()>0) {
                for (var v:Fleet.devices) if (v instanceof FleetMachine dest && dest!=fm && dest.kind.equals("spatial")
                        && dest.fleet()==fm.fleet() && dest.options.getInt("band")==o.getInt("band")
                        && dest.getLevel() instanceof ServerLevel other && dest.enabled() && dest.isOnline()
                        && dest.gridNode().getGrid()==fm.gridNode().getGrid()) {
                    var at=dest.getBlockPos().above();
                    if (!other.isInWorldBounds(at.above()) || !other.isEmptyBlock(at) || !other.isEmptyBlock(at.above())
                            || !other.getWorldBorder().isWithinBounds(at) || !Fleet.pay(fm.gridNode().getGrid(),4096)) return "落点受阻或缺少 4096 AE";
                    p.teleportTo(other,at.getX()+.5,at.getY(),at.getZ()+.5,p.getYRot(),p.getXRot());
                    p.fallDistance=0; return "已传送";
                }
                return "未找到已连接的空间端点";
            }
            if ((s.backpack||fm.kind.equals("graphite_terminal")) && fm.isOnline() && (key.equals("take") || key.equals("put"))) {
                var inv=fm.gridNode().getGrid().getStorageService().getInventory();
                var source=IActionSource.ofPlayer(p);
                if (key.equals("put")) {
                    ItemStack hand=s.backpack&&p.getMainHandItem().is(FlyTech.INDUSTRY.get("void_pack").get())?p.getOffhandItem():p.getMainHandItem();
                    if (hand.isEmpty() || hand.is(FlyTech.REMOTE.get())) return "请手持要存入的物品";
                    int n=(int)inv.insert(AEItemKey.of(hand),hand.getCount(),Actionable.MODULATE,source);
                    hand.shrink(n); return "已存入 "+n;
                }
                var id=ResourceLocation.tryParse(arg);
                if (id==null || !BuiltInRegistries.ITEM.containsKey(id)) return "请输入物品 ID";
                var item=BuiltInRegistries.ITEM.get(id);
                var k=AEItemKey.of(item);
                if (k==null) return "物品无效";
                int n=(int)inv.extract(k,item.getDefaultMaxStackSize(),Actionable.MODULATE,source);
                if (n>0) p.getInventory().placeItemBackInInventory(k.toStack(n));
                return "已取出 "+n;
            }
        }
        m.setChanged();
        if(m instanceof FleetMachine a && a.kind.equals("area_demolisher") && key.equals("work")){
            if(!o.getBoolean("work")&&!arg.equals("CLEAR"))return "输入 CLEAR 确认";
            a.scan=0;
        }
        switch (key) {
            case "bottom" -> {
                if (m.getBlockPos().getY()<=l.getMinBuildHeight()) return "已在世界底部";
                o.putInt(key,Math.clamp(Integer.parseInt(arg),l.getMinBuildHeight(),m.getBlockPos().getY()-1));
            }
            case "limit" -> o.putInt(key,Math.clamp(Integer.parseInt(arg),0,100000000));
            case "band","priority" -> o.putInt(key,Math.clamp(Integer.parseInt(arg),0,9999));
            case "cx","cz" -> o.putInt(key,Math.clamp(Integer.parseInt(arg),-8,8));
            case "filter" -> o.putString(key,ids(arg));
            case "work","pause","mine","export","fill","loot" -> o.putBoolean(key,!o.getBoolean(key));
            default -> { return "此操作需要集群所有者或相应设备"; }
        }
        return "已更新设备";
    }
    private static CompoundTag blueprints(ServerPlayer p) {
        var data=p.getPersistentData();
        String key=net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG;
        if (!data.contains(key)) data.put(key,new CompoundTag());
        return data.getCompound(key);
    }
    private static String ids(String text) {
        if (text.isBlank()) return "";
        return String.join(",",Arrays.stream(text.split(",")).map(String::trim).map(ResourceLocation::parse).map(Object::toString).toList());
    }
    private static void send(ServerPlayer p,Session s,boolean open) {
        var l=p.serverLevel();
        var n=FleetData.profile(l,s.id).copy();
        n.remove("routing"); n.remove("owner"); n.remove("allow"); n.remove("pilots");
        n.putBoolean("open",open); n.putInt("id",s.id); n.putBoolean("remote",remote(p));
        n.putString("msg",s.message);
        var names=new ArrayList<String>();
        for (String k:FleetData.get(l).groups.getAllKeys()) if (FleetData.allowed(l,Integer.parseInt(k),p) && names.size()<64)
            names.add("#"+k+" "+FleetData.profile(l,Integer.parseInt(k)).getString("name"));
        n.putString("groups",String.join("  ",names));
        var a=current(p,s);
        if (a!=null) {
            n.putString("dim",a.level.dimension().location().getPath()+"   Y "+a.y+"   "+(s.index+1)+"/"+list(p,s).size());
            n.putInt("used",a.used); n.putInt("max",a.max);
            n.putBoolean("paid",a.paid); n.putBoolean("formed",a.formed); n.putDouble("cost",a.cost);
            if (a.grid()!=null) {
                var es=a.grid().getEnergyService();
                n.putDouble("usage",es.getAvgPowerUsage()); n.putDouble("power",es.getStoredPower());
            }
        }
        var points=new ListTag();
        for (var d:List.copyOf(Fleet.devices)) {
            if (d.isRemoved() || d.fleet()!=s.id || !d.mayOperate(p) || points.size()>=256) continue;
            if (a!=null ? a.level!=d.getLevel() : l!=d.getLevel()) continue;
            if (d instanceof MeFlyerBlockEntity f && a!=null && !a.flyers.contains(f)) continue;
            if (s.id==0 && !p.blockPosition().closerThan(d.getBlockPos(),256)) continue;
            var t=new CompoundTag();
            t.putString("kind",BuiltInRegistries.BLOCK.getKey(d.getBlockState().getBlock()).getPath());
            t.putLong("pos",d.getBlockPos().asLong());
            t.putBoolean("ok",d.enabled() && (d instanceof MeFlyerBlockEntity f ? f.isAnchored() &&
                    f.getLevel().getBlockEntity(f.getBlockPos().below()) instanceof appeng.blockentity.networking.ControllerBlockEntity c &&
                    c.getMainNode().isOnline() : !(d instanceof AeFlyerBlockEntity ae) || ae.isOnline()));
            if (a!=null && a.grid()!=null && (d instanceof MeFlyerBlockEntity ||
                    d instanceof AeFlyerBlockEntity dev && dev.gridNode()!=null && dev.gridNode().getGrid()==a.grid()))
                t.putBoolean("linked",true);
            if (d instanceof FleetMachine fm) t.putString("report",fm.report);
            if (!d.enabled()) t.putString("report","暂停或红石");
            else if (d instanceof FleetMachine fm && fm.bus!=null) {
                t.putBoolean("ok",fm.active);
                t.putBoolean("linked",fm.active);
            } else if (d instanceof AeFlyerBlockEntity ae) {
                var node=ae.gridNode();
                var reason=node==null || node.getConnections().isEmpty() ? "未连接" :
                        !node.isPowered() ? "缺电" : !node.hasGridBooted() ? "启动中" :
                        !node.meetsChannelRequirements() ? "频道不足" : "";
                if (!reason.isEmpty()) t.putString("report",reason);
                else if (t.getString("report").isBlank() || t.getString("report").equals("在线"))
                    t.putString("report","频道 "+node.getUsedChannels()+"/"+node.getMaxChannels());
            } else if (!t.getBoolean("ok")) t.putString("report","检查锚点");
            points.add(t);
        }
        n.put("points",points);
        if (s.local!=null) {
            var m=s.local;
            n.putString("kind",BuiltInRegistries.BLOCK.getKey(m.getBlockState().getBlock()).getPath());
            n.putString("slots",m.slots());
            n.putString("cards",m.cards.summary());
            var options=new CompoundTag();
            for (String key:m.options.getAllKeys()) if (!key.equals("plan") && !key.equals("matrixCPU")) options.put(key,m.options.get(key).copy());
            options.putInt("size",m.options.getList("plan",10).size());
            n.put("options",options);
            if (m instanceof FleetMachine f) {
                n.putString("report",f.report);
                if(f.plant!=null)IndustryPanel.snapshot(f.plant,n);
                if(s.backpack)n.putString("kind","graphite_terminal");
                if ((s.backpack||f.kind.equals("graphite_terminal")) && f.isOnline()) {
                    var keys=f.gridNode().getGrid().getStorageService().getCachedInventory();
                    var items=new ArrayList<String>();
                    for (var k:keys) {
                        if (items.size()>=64) break;
                        items.add(k.getKey().getId()+" × "+k.getLongValue());
                    }
                    n.putString("inventory",String.join("   ",items));
                }
            }
        }
        PacketDistributor.sendToPlayer(p,new FleetPacket(n));
    }
}
