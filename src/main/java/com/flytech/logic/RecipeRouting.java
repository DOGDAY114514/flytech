package com.flytech.logic;

import appeng.api.stacks.*;
import com.flytech.blockentity.FleetMachine;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import java.util.*;

/** Server-side fleet rules. The first output is the product, and includes item components. */
final class RecipeRouting {
    enum Mode { SAVE, STOCK, YIELD, SMART }
    private Mode mode=Mode.SAVE;
    private final Map<AEKey,String> locks=new HashMap<>();
    private final Set<String> disabled=new HashSet<>();

    static RecipeRouting get(ServerLevel level,int fleet) {
        return FleetData.get(level).routing.computeIfAbsent(fleet,id->load(level,FleetData.profile(level,id).getCompound("routing")));
    }
    static RecipeRouting load(ServerLevel level,CompoundTag tag) {
        var rules=new RecipeRouting();
        for(var v:Mode.values()) if(v.name().equals(tag.getString("mode"))) rules.mode=v;
        for(var t:tag.getList("disabled",8)) rules.disabled.add(t.getAsString());
        for(var raw:tag.getList("locks",10)) {
            var t=(CompoundTag)raw;
            var k=AEKey.fromTagGeneric(level.registryAccess(),t.getCompound("key"));
            if(k!=null) rules.locks.put(k,t.getString("recipe"));
        }
        return rules;
    }
    CompoundTag save(ServerLevel level) {
        var tag=new CompoundTag(); tag.putString("mode",mode.name());
        var bans=new ListTag(); disabled.forEach(s->bans.add(StringTag.valueOf(s))); tag.put("disabled",bans);
        var pins=new ListTag();
        locks.forEach((k,id)->{
            var t=new CompoundTag(); t.put("key",k.toTagGeneric(level.registryAccess()));
            t.putString("recipe",id); pins.add(t);
        });
        tag.put("locks",pins);
        return tag;
    }
    Mode mode() { return mode; }
    static String id(Workshop.Process p) { return p.holder().id().toString(); }
    static AEKey product(Workshop.Process p) { return p.outputs().keySet().iterator().next(); }
    String lock(AEKey key) { return locks.getOrDefault(key,""); }
    boolean disabled(Workshop.Process p) { return disabled.contains(id(p)); }
    boolean allows(Workshop.Process p) {
        String selected=lock(product(p));
        return !disabled(p) && (selected.isEmpty() || selected.equals(id(p)));
    }
    String change(ServerLevel level,int fleet,String action,Workshop.Process p) {
        var ports=Fleet.devices.stream().filter(m->m instanceof FleetMachine && !m.isRemoved() && m.fleet()==fleet)
                .map(m->((FleetMachine)m).deck).filter(deck->!deck.cpus().isEmpty()||!deck.getAvailablePatterns().isEmpty()).toList();
        boolean automatic=action.equals("SMART") || action.equals("SAVE") || action.equals("YIELD") || action.equals("STOCK");
        if(!automatic && ports.stream().anyMatch(DeckProvider::working)) return "集群正在合成，请完成或取消订单后再修改";
        String status;
        switch(action) {
            case "SAVE","STOCK","YIELD","SMART" -> { mode=Mode.valueOf(action); status="已更新集群的自动调度策略"; }
            case "pin" -> {
                if(p==null || disabled(p)) return "请先启用此配方";
                locks.put(product(p),id(p)); status="已锁定，缺料时不会改用其他舰载配方";
            }
            case "unpin" -> {
                if(p==null) return "请先选择产物";
                locks.remove(product(p)); status="已恢复自动调度";
            }
            case "ban" -> {
                if(p==null) return "请先选择配方";
                if(lock(product(p)).equals(id(p))) return "请先解除该配方的锁定";
                disabled.add(id(p)); status="已禁用此舰载配方";
            }
            case "allow" -> {
                if(p==null) return "请先选择配方";
                disabled.remove(id(p)); status="已重新启用此配方";
            }
            default -> { return "无效调度操作"; }
        }
        FleetData.profile(level,fleet).put("routing",save(level));
        FleetData.get(level).setDirty();
        if(automatic) ports.forEach(DeckProvider::updateScores);
        else ports.forEach(DeckProvider::rulesChanged);
        return status;
    }

    // Immutable values are copied from the server's ME cache. Planning threads never read the world.
    record Score(int group,Mode mode,String id,boolean tools,long yield,double cost,long available) {
        static final Comparator<Score> ORDER=Comparator.comparingInt(Score::readiness)
                .thenComparing(Score::mode)
                .thenComparingLong(s->switch(s.mode) {
                    case SAVE,SMART -> 0L;
                    case STOCK -> -s.available;
                    case YIELD -> -s.yield;
                }).thenComparingDouble(Score::cost).thenComparing(Score::id);
        int readiness() { return !tools?2:available>0?0:1; }
    }
    Score score(int fleet,Workshop.Process recipe,KeyCounter stock) {
        var consumed=new HashMap<AEKey,Long>();
        var reserve=new HashMap<AEKey,Long>();
        boolean tools=true;
        for(var i:recipe.inputs()) {
            var k=i.choices().getFirst();
            if(i.tool()) {
                var held=i.choices().stream().filter(candidate->stock.get(candidate)-reserve.getOrDefault(candidate,0L)>=i.count()).findFirst();
                if(held.isEmpty()) tools=false;
                else reserve.merge(held.get(),i.count(),Long::sum);
            } else consumed.merge(k,i.count(),Long::sum);
        }
        long quantity=recipe.outputs().get(product(recipe));
        long runs=Long.MAX_VALUE;
        double units=0;
        for(var e:consumed.entrySet()) {
            var k=e.getKey();
            units+=e.getValue()/(k instanceof AEFluidKey?1000d:1d);
            runs=Math.min(runs,Math.max(0,stock.get(k)-reserve.getOrDefault(k,0L))/e.getValue());
        }
        long available=tools?Math.min(Long.MAX_VALUE/quantity,runs)*quantity:0;
        double cost=units/quantity;
        if(mode==Mode.SMART){
            int ticks=recipe.holder().value() instanceof net.minecraft.world.item.crafting.AbstractCookingRecipe cook?cook.getCookingTime():1;
            double energy=64+units*2;
            cost+=(energy/64+Math.log1p(ticks))/quantity+128d/(1d+available);
        }
        return new Score(fleet,mode,id(recipe),tools,quantity,cost,available);
    }
}
