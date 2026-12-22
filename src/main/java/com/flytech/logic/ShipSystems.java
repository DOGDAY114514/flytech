package com.flytech.logic;

import appeng.api.stacks.AEItemKey;
import com.flytech.blockentity.FleetMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import java.util.*;

final class ShipSystems {
    static boolean docked(ServerLevel l,FleetMachine m){
        if(m.fleet()!=0&&m.isOnline())for(var other:Fleet.devices)
            if(other instanceof FleetMachine f&&(f.kind.equals("mothership")||f.kind.equals("star_dock")&&f.active&&Objects.equals(f.owner(),m.owner()))&&f.enabled()&&!f.isRemoved()
                &&f.fleet()==m.fleet()&&f.isOnline()&&f.gridNode().getGrid()==m.gridNode().getGrid())return true;
        m.report="等待同号母舰核心与 ME 网络";return false;
    }
    static boolean linked(Flagship ship,String type){
        var g=ship.network(false);
        if(g==null)return false;
        for(var d:Fleet.devices)if(d instanceof FleetMachine f&&f.kind.equals(type)&&f.fleet()==ship.fleet
                &&(!type.equals("star_dock")||f.active&&f.options.getBoolean("fighters")&&Objects.equals(f.owner(),ship.owner))
                &&(!type.equals("ship_satellite")||f.options.getBoolean("work"))
                &&!f.isRemoved()&&f.enabled()&&f.isOnline()&&f.gridNode().getGrid()==g)return true;
        return false;
    }
    static void work(ServerLevel l,Plant p){
        var m=p.m;
        if(p.id.equals("ship_transport")){m.report="框选机器区 · 输入航点编号";return;}
        if(p.id.equals("ship_hangar")){
            m.report="增设 6 个机位 · "+m.flights.size()+" 架巡逻";
            m.options.putInt("role",3);m.options.putBoolean("work",true);
            Scout.dispatch(l,m);return;
        }
        if(p.id.equals("ship_replicator")){
            var target=p.selected();
            if(!Arrays.asList(Plant.ORES).contains(target)){m.report="指定矿产 ID 作为样本";return;}
            if(p.grid().getStorageService().getCachedInventory().get(AEItemKey.of(target))<1){m.report="网络内无样本";return;}
            if(p.spend(32768))p.produce(target,8*m.rate());
            return;
        }
        if(p.id.equals("ship_collector")){
            for(var dim:List.of(Level.OVERWORLD,Level.NETHER,Level.END)){
                if(l.getServer().getLevel(dim)==null||!p.spend(1024))continue;
                p.produce(dim==Level.END?Items.ENDER_PEARL:dim==Level.NETHER?Items.QUARTZ:Items.IRON_INGOT,8*m.rate());
            }
            m.report="三维采集";return;
        }
        if(p.id.equals("ship_satellite")){
            if(!m.options.getBoolean("work")){m.report="等待发射";return;}
            if(!p.spend(512))return;
            var at=m.getBlockPos();
            double t=l.getGameTime()*.025;
            l.sendParticles(ParticleTypes.END_ROD,at.getX()+.5+Math.cos(t)*5,at.getY()+11,at.getZ()+.5+Math.sin(t)*5,12,.5,.1,.5,.02);
            p.produce(Items.REDSTONE,4*m.rate());m.report="在轨采集 · 红石";
            return;
        }
        if(p.spend(2048))p.produce(p.mineral(l),16*m.rate());
    }
}
