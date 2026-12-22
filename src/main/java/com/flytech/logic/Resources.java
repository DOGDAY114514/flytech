package com.flytech.logic;

import com.flytech.api.industry.IndustrialAPI;
import appeng.api.stacks.*;
import appeng.api.networking.crafting.ICraftingProvider;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import java.util.*;

/** Use AE2's emitter contract for real no-input orders. Never insert a simulated crop. */
final class Resources {
    private static Object source;
    private static List<Item> ores=List.of();
    private static Set<AEKey> keys=Set.of();
    static List<Item> ores(ServerLevel l){
        var catalog=FactoryCatalog.get(l);
        if(catalog!=source){
            source=catalog;var items=new ArrayList<Item>();var result=new LinkedHashSet<AEKey>();
            for(var item:BuiltInRegistries.ITEM)if(Empire.ore(item)){items.add(item);result.add(AEItemKey.of(item));}
            ores=List.copyOf(items);keys=Collections.unmodifiableSet(result);
        }
        return ores;
    }
    static void machines(Item i,Set<String> kinds){
        String id=BuiltInRegistries.ITEM.getKey(i).toString();if(IndustrialAPI.machines().containsValue(id))kinds.add(id);
    }
    static void publish(Plant p,Set<AEKey> next){
        if(p.emitted==next||p.emitted.equals(next))return;
        p.emitted=next==keys?keys:Set.copyOf(next);if(p.m.gridNode()!=null)ICraftingProvider.requestUpdate(p.m.mainNode());
    }
    static void update(ServerLevel l,Plant p){
        if(!Set.of("void_rift","space_elevator","ship_mine").contains(p.id))return;
        if(!p.m.options.getBoolean("orders")||p.grid()==null||p.m.options.getBoolean("orbit")){publish(p,Set.of());return;}
        ores(l);publish(p,keys);
        var service=p.grid().getCraftingService();
        if(!service.isRequestingAny())return;
        for(int i=0;i<Math.min(128,ores.size());i++){
            var item=ores.get(Math.floorMod(p.targetCursor++,ores.size()));
            if(service.isRequesting(AEItemKey.of(item))){p.requested=item;p.requestUntil=l.getGameTime()+9;return;}
        }
    }
    static void farm(Plant p,boolean on){
        p.orderSeed=null;
        if(!on||p.grid()==null){publish(p,Set.of());return;}
        long now=p.m.getLevel().getGameTime();p.harvests.values().removeIf(last->now-last>1200);
        var result=new LinkedHashSet<AEKey>(p.harvests.keySet());
        for(var entry:IndustrialAPI.crops().entrySet()){
            var seed=BuiltInRegistries.ITEM.get(entry.getKey());var product=BuiltInRegistries.ITEM.get(entry.getValue());
            if(product!=Items.AIR&&seed instanceof BlockItem bi&&AreaWork.crop(bi.getBlock().defaultBlockState())&&p.available(AEItemKey.of(seed),1)){
                result.add(AEItemKey.of(product));
                if(p.grid().getCraftingService().isRequesting(AEItemKey.of(product)))p.orderSeed=AEItemKey.of(seed);
            }
        }
        publish(p,result);
    }
}
