package com.flytech.logic;

import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import com.flytech.FlyTech;
import com.flytech.blockentity.FleetMachine;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import java.util.*;
import static appeng.api.config.Actionable.*;

/** Both the assembly preview and the server validation use this exact blueprint. */
public final class Airframe {
    public static final Map<BlockPos,Block> PARTS=blueprint();
    private static Map<BlockPos,Block> blueprint() {
        var map=new LinkedHashMap<BlockPos,Block>();
        // Structural keel and deck trusses. North is the bow.
        for(int z=-64;z<=64;z++) {
            int w=beam(z);
            map.put(new BlockPos(0,0,z),Blocks.POLISHED_BLACKSTONE);
            for(int side:new int[]{-1,1}) {
                map.put(new BlockPos(side*w,10,z),z%8==0?Blocks.SEA_LANTERN:Blocks.POLISHED_BLACKSTONE);
                map.put(new BlockPos(side*6,12,z),z%6==0?Blocks.IRON_BLOCK:Blocks.BLACK_CONCRETE);
                map.put(new BlockPos(side*3,3,z),Blocks.BLACK_CONCRETE);
            }
            if(z%8!=0) continue;
            for(int y=1;y<12;y++) map.put(new BlockPos(0,y,z),Blocks.IRON_BLOCK);
            for(int x=-w;x<=w;x++) map.put(new BlockPos(x,10,z),Blocks.BLACK_CONCRETE);
            for(int side:new int[]{-1,1}) {
                for(int x=1;x<=w;x++) {
                    int y=1+8*x/w;
                    map.put(new BlockPos(side*x,y,z),Blocks.POLISHED_BLACKSTONE);
                }
                for(int y=1;y<=9;y++) map.put(new BlockPos(side*((Math.min(y,8)*w+7)/8),y,z),Blocks.POLISHED_BLACKSTONE);
                for(int y=11;y<=12;y++) map.put(new BlockPos(side*6,y,z),Blocks.AMETHYST_BLOCK);
            }
        }
        for(int x:new int[]{-18,-10}) for(int z:new int[]{0,16}) {
            for(int y=11;y<=22;y++) map.put(new BlockPos(x,y,z),Blocks.IRON_BLOCK);
        }
        for(int z=0;z<=16;z++) for(int x=-18;x<=-10;x++) {
            map.put(new BlockPos(x,22,z),Blocks.BLACK_CONCRETE);
            if(x==-18 || x==-10 || z==0 || z==16) {
                map.put(new BlockPos(x,20,z),Blocks.TINTED_GLASS);
                map.put(new BlockPos(x,21,z),Blocks.TINTED_GLASS);
            }
        }
        for(int y=23;y<28;y++) map.put(new BlockPos(-14,y,9),Blocks.IRON_BLOCK);
        map.put(new BlockPos(-14,28,9),Blocks.SEA_LANTERN);
        return Collections.unmodifiableMap(map);
    }
    public static int beam(int z) {
        return z<-40?10+(z+64)*18/24:z<40?30:z<55?28:24;
    }
    static BlockPos origin(FleetMachine pad) { return pad.getBlockPos().above(pad.kind.equals("star_dock")?53:24); }
    static Map<Block,Integer> needed(ServerLevel l,FleetMachine pad) {
        Map<Block,Integer> result=new LinkedHashMap<>();
        PARTS.forEach((offset,block)->{
            var at=origin(pad).offset(offset);
            if (!l.isLoaded(at) || !l.getBlockState(at).is(block)) result.merge(block,1,Integer::sum);
        });
        return result;
    }
    static String inspect(ServerPlayer p,FleetMachine pad,boolean complete) {
        var l=p.serverLevel(); var base=origin(pad);
        if (LayerMover.isMoving(l) || !pad.enabled()) return "请先停稳并开启核心";
        if(pad.kind.equals("star_dock")&&!Structure.formed(l,pad))return "请先修复船厂";
        int extra=FactoryCatalog.get(l).extra();
        var box=Flagship.bounds(base,extra);
        var protectedBlocks=com.flytech.FlyTechConfig.protectedBlocks();
        if(!l.isInWorldBounds(base.above(Flagship.HEIGHT-1))) return "发射台过高，核心上方需留 "+(base.getY()-pad.getBlockPos().getY()-1+Flagship.HEIGHT)+" 格";
        if(!Flagship.spaceFree(l,box,p.getUUID(),true,base)) return "发射区被挡、越界或无领地权限";
        for(var e:PARTS.entrySet()) {
            var pos=base.offset(e.getKey());
            if(protectedBlocks.contains(e.getValue()) || l.getServer().isUnderSpawnProtection(l,pos,p))
                return "建材或位置受保护 "+pos.toShortString();
            if(complete && !l.getBlockState(pos).is(e.getValue())) return "结构缺块 "+pos.toShortString();
        }
        if (!l.getEntitiesOfClass(LivingEntity.class,box,e->!e.isSpectator()).isEmpty()
                || Flagship.occupied(l,box,null)) return "发射区有生物或舰船";
        return "";
    }
    static String assemble(ServerPlayer p,FleetMachine pad) {
        var l=p.serverLevel(); var o=pad.options;
        if (pad.fleet()==0 || !FleetData.owner(FleetData.profile(l,pad.fleet()),p)) return "仅集群所有者可组装";
        if (o.contains("buildAt")) return "正在启动";
        var problem=inspect(p,pad,false);
        if(!problem.isEmpty()) return problem;
        var g=FlightLog.network(l,pad.fleet(),o.getCompound("uplink"),false);
        if(g==null) return "请先选择在线 ME 网络";
        var inv=g.getStorageService().getInventory();
        var source=IActionSource.ofPlayer(p);
        var requirements=needed(l,pad);
        var taken=new LinkedHashMap<AEItemKey,Integer>();
        var placed=new ArrayList<BlockPos>();
        boolean success=false;
        try {
            if(!p.isCreative()) {
                for(var e:requirements.entrySet()) {
                    var k=AEItemKey.of(e.getKey().asItem());
                    if (inv.extract(k,e.getValue(),SIMULATE,source)<e.getValue())
                        return "材料不足 "+k.getId().getPath()+" × "+e.getValue();
                }
                for(var e:requirements.entrySet()) {
                    var k=AEItemKey.of(e.getKey().asItem());
                    int got=(int)inv.extract(k,e.getValue(),MODULATE,source);
                    taken.put(k,got);
                    if(got!=e.getValue()) return "库存变化，请重试";
                }
            }
            for(var e:PARTS.entrySet()) {
                var pos=origin(pad).offset(e.getKey());
                if(l.getBlockState(pos).is(e.getValue())) continue;
                if(!l.isEmptyBlock(pos) || !l.setBlock(pos,e.getValue().defaultBlockState(),18)) return "放置失败";
                placed.add(pos);
            }
            success=true;
            o.putLong("buildAt",l.getGameTime()+55); o.putUUID("captain",p.getUUID());
            pad.setChanged(); pad.report="装配完成 · 点火中";
            return "舰体就绪，约 3 秒后升空";
        } finally {
            if(!success) {
                for(var pos:placed) l.setBlock(pos,Blocks.AIR.defaultBlockState(),18);
                taken.forEach((k,n)->Automation.refund(l,pad,inv,k,n));
            }
        }
    }
    static void complete(ServerLevel l,FleetMachine pad) {
        var o=pad.options;
        var center=origin(pad);
        l.sendParticles(ParticleTypes.END_ROD,center.getX()+.5,center.getY()+8,center.getZ()+.5,160,14,4,30,.04);
        if(l.getGameTime()<o.getLong("buildAt")) return;
        o.remove("buildAt"); pad.setChanged();
        var p=l.getServer().getPlayerList().getPlayer(o.getUUID("captain"));
        o.remove("captain");
        if(p==null||p.level()!=l||pad.fleet()==0||!FleetData.owner(FleetData.profile(l,pad.fleet()),p)) {
            pad.report="请所有者重新启动"; return;
        }
        var problem=inspect(p,pad,true);
        if(!problem.isBlank()) { pad.report=problem; return; }
        var uplink=o.getCompound("uplink");
        var grid=FlightLog.network(l,pad.fleet(),uplink,false);
        if(!Fleet.pay(grid,8192)) { pad.report="点火需 8192 AE，补电后重试"; return; }
        var ship=new Flagship(FlyTech.FLAGSHIP.get(),l);
        ship.initialize(pad.fleet(),p.getUUID(),uplink);
        ship.moveTo(center.getX()+.5,center.getY()+.35,center.getZ()+.5,180,0);
        var cleared=new ArrayList<BlockPos>();
        boolean success=false;
        try {
            for (var offset:PARTS.keySet()) {
                if(!l.setBlock(center.offset(offset),Blocks.AIR.defaultBlockState(),18)) return;
                cleared.add(offset);
            }
            success=l.addFreshEntity(ship);
            if(success) {
                pad.report="母舰已升空 · 按 V 登舰";
                o.putUUID("lastShip",ship.getUUID()); pad.setChanged();
                Defence.ripple(l,ship.position());
            }
        } finally {
            if(!success) {
                for (var offset:cleared) l.setBlock(center.offset(offset),PARTS.get(offset).defaultBlockState(),18);
                pad.report="点火失败，已恢复舰体";
            }
        }
    }
}
