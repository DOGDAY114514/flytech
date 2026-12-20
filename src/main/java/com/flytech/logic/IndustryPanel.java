package com.flytech.logic;

import appeng.api.stacks.*;
import com.flytech.blockentity.FleetMachine;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.item.Items;
import java.util.*;

final class IndustryPanel {
    static boolean hub(String id){return id.equals("industry_hub")||id.equals("ship_production")||id.equals("dimension_core");}
    static String action(ServerPlayer player,FleetMachine m,String key,String arg){
        var p=m.plant;
        if(key.equals("assemble"))return Structure.assemble(player,m);
        if(key.equals("file")&&m.kind.equals("area_builder"))return Blueprints.load(m,arg);
        if(key.equals("jumpzone")&&m.kind.equals("ship_transport"))return Ship.transport(player,m,Long.parseLong(arg));
        if(key.equals("depth")){m.options.putInt("depth",Math.clamp(Integer.parseInt(arg),1,64));return "拆除深度已更新";}
        if(key.equals("feed")){
            var hand=player.getMainHandItem();if(hand.isEmpty())return "请手持原料";
            int n=hand.getCount();
            var left=net.neoforged.neoforge.items.ItemHandlerHelper.insertItemStacked(p,hand.copy(),false);
            hand.shrink(n-left.getCount());return "已放入 "+(n-left.getCount());
        }
        if(key.equals("collect")){
            for(int i=9;i<18;i++)if(!p.getStackInSlot(i).isEmpty()){
                player.getInventory().placeItemBackInInventory(p.extractItem(i,64,false));return "取出一组产物";
            }
            for(int i=0;i<9;i++)if(!p.getStackInSlot(i).isEmpty()){
                player.getInventory().placeItemBackInInventory(p.extractItem(i,64,false));return "取回原料";
            }
            return "缓存为空";
        }
        if(!hub(m.kind))return null;
        var planner=p.planner;
        if(key.equals("cycle"))return planner.next();
        if(key.equals("analyze")&&p.grid()!=null)return planner.plan(m,planner.sample,1,true);
        if(key.equals("goal")){
            var fields=arg.split(",");
            if(fields.length!=3)return "输入物品ID,下限,目标";
            var id=ResourceLocation.parse(fields[0].trim());var item=BuiltInRegistries.ITEM.get(id);
            if(item==Items.AIR)return "物品 ID 无效";
            long low=Long.parseLong(fields[1].trim()),high=Long.parseLong(fields[2].trim());
            if(low<0||high<low||high>Integer.MAX_VALUE)return "0 ≤ 下限 ≤ 目标 ≤ 2147483647";
            planner.sample=AEItemKey.of(item);
            String result=planner.set(high);
            if(high>0)planner.low.put(planner.sample,low);
            return result;
        }
        return null;
    }
    static boolean source(FleetMachine m,AEKey key){
        if(!(key instanceof AEItemKey k)||!Arrays.asList(Plant.ORES).contains(k.getItem())||!m.isOnline())return false;
        boolean found=false;
        for(var other:m.gridNode().getGrid().getMachines(FleetMachine.class)){
            if(other.plant==null||!other.enabled()||other.isRemoved()||!other.isOnline()||
                    !Set.of("ship_mine","void_rift","space_elevator").contains(other.kind))continue;
            other.plant.requested=k.getItem();
            other.plant.requestUntil=other.getLevel().getGameTime()+39;
            found=true;
        }
        return found;
    }
    static String compact(long v){
        if(v>1_000_000_000_000L)return String.format(Locale.ROOT,"%.1fT",v/1e12);
        if(v>1_000_000_000L)return String.format(Locale.ROOT,"%.1fG",v/1e9);
        if(v>1_000_000L)return String.format(Locale.ROOT,"%.1fM",v/1e6);
        return Long.toString(v);
    }
    static void control(Plant p,ServerLevel l){
        var g=p.grid();var planner=p.planner;
        long now=l.getServer().getTickCount();
        planner.tick(p.m,now);
        p.m.report=planner.status;
        if(now-p.last>=20||p.last==0){
            long items=0,fluids=0;
            for(var entry:g.getStorageService().getCachedInventory()){
                if(entry.getKey() instanceof AEItemKey)items+=entry.getLongValue();
                if(entry.getKey() instanceof AEFluidKey)fluids+=entry.getLongValue();
            }
            if(p.last>0)p.flow=(items-p.stock)*1200/Math.max(1,now-p.last);
            p.stock=items;p.last=now;
            p.metrics="物品 "+compact(items)+"   流体 "+compact(fluids)+" mB   净变化 "+compact(p.flow)+"/分";

        }
        if(p.id.equals("dimension_core")&&p.m.fleet()>0)
            for(var device:List.copyOf(Fleet.devices))if(device instanceof FleetMachine f&&f!=p.m&&f.fleet()==p.m.fleet()
                    &&f.getLevel()!=l&&f.enabled()&&f.isOnline()&&Objects.equals(f.owner(),p.m.owner())&&f.plant!=null){
                for(var k:List.copyOf(f.vault.view().keySet())){
                    long accepted=g.getStorageService().getInventory().insert(k,f.vault.view().getLong(k),appeng.api.config.Actionable.MODULATE,Automation.SOURCE);
                    f.vault.extract(k,accepted,appeng.api.config.Actionable.MODULATE,Automation.SOURCE);
                }
            }
    }
    static void snapshot(Plant p,CompoundTag n){
        var g=p.grid();
        n.putInt("buffer",p.power);
        n.putString("material",p.input.getStackInSlot(0).getHoverName().getString());
        n.putInt("missing",Structure.radius(p.id)>0?Structure.missing((ServerLevel)p.m.getLevel(),p.m).size():0);
        if(!hub(p.id)||g==null)return;
        var planner=p.planner;
        n.putString("metrics",p.metrics);
        planner.snapshot(n,g);
        n.putLong("low",planner.low.getOrDefault(planner.sample,0L));
        var cpus=g.getCraftingService().getCpus();
        int busy=0;
        for(var c:cpus)if(c.isBusy()){
            busy++;
            var job=c.getJobStatus();
            if(job!=null&&job.crafting()!=null){
                double left=(job.totalItems()-job.progress())*(job.elapsedTimeNanos()/1e9)/Math.max(1,job.progress());
                n.putString("job",job.crafting().what().getDisplayName().getString()+" "+job.progress()+"/"+job.totalItems()+"  ≈"+(long)left+" 秒");
            }
        }
        n.putString("energy","AE "+compact((long)g.getEnergyService().getStoredPower())+" / "+compact((long)g.getEnergyService().getMaxStoredPower())+"   CPU "+busy+"/"+cpus.size());
        n.putString("analysis",String.join("  ",planner.report.stream().limit(4).toList()));
    }
}
