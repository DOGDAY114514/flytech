package com.flytech.logic;

import appeng.api.stacks.AEItemKey;
import com.flytech.block.StarGlass;
import com.flytech.blockentity.FleetMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.CollisionContext;
import java.util.*;

public final class Structure {
    public static int radius(String type){
        return switch(type){
            case "quantum_matrix"->7;case "fusion_reactor"->15;case "void_rift"->20;case "space_elevator"->10;
            case "artificial_sun"->32;case "dimension_core"->40;case "dyson_sphere"->128;
            case "quantum_copier"->15;case "universal_factory"->20;case "black_hole"->32;case "infinite_core"->10;
            case "star_dock"->64;case "terraformer"->24;case "star_gate"->25;default->0;
        };
    }
    private static Block material(boolean glass){return glass?StarGlass.GLASS.get():StarGlass.CASING.get();}
    private static BlockPos at(BlockPos base,IndustrialFrame.Part part){return base.offset(part.x(),part.y(),part.z());}
    private static IndustrialFrame.Plan current(FleetMachine m){return IndustrialFrame.plan(m.plant.legacyFrame?"legacy":m.kind);}

    // Claim checks are per chunk. Never fetch a missing chunk merely to validate a frame.
    static boolean formed(ServerLevel level,FleetMachine m){
        var pos=new BlockPos.MutableBlockPos();var origin=m.getBlockPos();
        var checked=new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        for(var part:current(m).parts()){
            pos.setWithOffset(origin,part.x(),part.y(),part.z());
            if(!level.isInWorldBounds(pos)||!level.getWorldBorder().isWithinBounds(pos)){
                m.report="超出世界边界 "+pos.toShortString();return false;
            }
            long chunk=net.minecraft.world.level.ChunkPos.asLong(pos.getX()>>4,pos.getZ()>>4);
            if(checked.add(chunk)&&(!level.isLoaded(pos)||!Claims.allowed(level,pos,m))){
                m.report="区块未加载或受保护 "+pos.toShortString();return false;
            }
            if(!level.getBlockState(pos).is(material(part.glass()))){
                m.report=(part.glass()?"缺星璃水晶块 ":"缺工业框架 ")+pos.toShortString();return false;
            }
        }
        return true;
    }
    private record Site(BlockPos pos,boolean glass) {}
    private static List<Site> missing(ServerLevel level,FleetMachine m,IndustrialFrame.Plan plan){
        var list=new ArrayList<Site>();
        for(var part:plan.parts()){
            var pos=at(m.getBlockPos(),part);
            if(!AreaWork.available(level,pos,m)||!level.getBlockState(pos).is(material(part.glass())))list.add(new Site(pos,part.glass()));
        }
        return list;
    }
    static int missingCount(ServerLevel l,FleetMachine m){return missing(l,m,current(m)).size();}
    static void snapshot(FleetMachine m,CompoundTag n){
        var plan=IndustrialFrame.plan(m.kind);
        if(plan==null)return;
        var level=(ServerLevel)m.getLevel();
        var sites=missing(level,m,plan);
        int glass=(int)sites.stream().filter(Site::glass).count();
        n.putInt("frameGlass",glass);n.putInt("frameMetal",sites.size()-glass);
        n.putBoolean("legacyFrame",m.plant.legacyFrame);
        n.putInt("missing",m.plant.legacyFrame?missingCount(level,m):sites.size());
        for(var site:sites){
            var pos=site.pos();
            if(!AreaWork.available(level,pos,m)||!level.isEmptyBlock(pos)){
                n.putString("frameBlocker",pos.toShortString());break;
            }
        }
    }
    private static boolean ready(ServerPlayer p,Plant plant,Item item,int count){
        int rest=count-p.getInventory().countItem(item);
        return rest<=0||plant.available(AEItemKey.of(item),rest);
    }
    private static boolean take(ServerPlayer p,Plant plant,Item item,int count){
        int local=Math.min(count,p.getInventory().countItem(item));
        if(count>local&&!plant.take(AEItemKey.of(item),count-local))return false;
        if(local>0)p.getInventory().clearOrCountMatchingItems(s->s.is(item),local,p.inventoryMenu.getCraftSlots());
        return true;
    }
    private static void refund(ServerPlayer p,Item item,int count){
        while(count>0){int batch=Math.min(64,count);p.getInventory().placeItemBackInInventory(new ItemStack(item,batch));count-=batch;}
    }
    private static boolean clear(ServerPlayer p,FleetMachine m,Site site){
        var level=p.serverLevel();var pos=site.pos();
        return AreaWork.available(level,pos,m)&&level.mayInteract(p,pos)&&level.isEmptyBlock(pos)
                &&level.isUnobstructed(material(site.glass()).defaultBlockState(),pos,CollisionContext.empty());
    }
    static String assemble(ServerPlayer p,FleetMachine m){return assemble(p,m,false);}
    static String assemble(ServerPlayer p,FleetMachine m,boolean repairLegacy){
        var level=p.serverLevel();
        if(radius(m.kind)==0||level!=m.getLevel()||!p.mayBuild()||repairLegacy&&!m.plant.legacyFrame)return "不可搭建";
        var plan=repairLegacy?current(m):IndustrialFrame.plan(m.kind);
        var list=missing(level,m,plan);
        int glass=0,metal=0;
        for(var site:list){
            if(!clear(p,m,site))return "搭建受阻 "+site.pos().toShortString();
            if(site.glass())glass++;else metal++;
        }
        var crystal=material(true).asItem();var casing=material(false).asItem();
        if(!p.isCreative()){
            if(!ready(p,m.plant,crystal,glass)||!ready(p,m.plant,casing,metal))return "需工业框架 ×"+metal+"，星璃水晶块 ×"+glass;
            if(!take(p,m.plant,crystal,glass))return "星璃库存发生变化";
            if(!take(p,m.plant,casing,metal)){refund(p,crystal,glass);return "框架库存发生变化";}
        }
        // Neighbour updates can invalidate a later position. Retain placed blocks and return only the unused balance.
        for(var site:list){
            if(!clear(p,m,site)||!level.setBlockAndUpdate(site.pos(),material(site.glass()).defaultBlockState())){
                if(!p.isCreative()){refund(p,crystal,glass);refund(p,casing,metal);}
                return "搭建中断，未用材料已退回 "+site.pos().toShortString();
            }
            if(site.glass())glass--;else metal--;
        }
        if(!missing(level,m,plan).isEmpty())return "结构发生变化，请再次检查";
        m.plant.legacyFrame=repairLegacy;m.setChanged();
        if(!list.isEmpty()){
            var fx=new CompoundTag();fx.putLong("frameFx",m.getBlockPos().asLong());
            var sample=new net.minecraft.nbt.ListTag();
            for(int i=0;i<list.size();i+=Math.max(1,(list.size()+119)/120)){
                var site=list.get(i);var t=new CompoundTag();t.putLong("pos",site.pos().subtract(m.getBlockPos()).asLong());t.putBoolean("glass",site.glass());sample.add(t);
            }
            fx.put("sample",sample);
            for(var viewer:level.players())if(viewer.distanceToSqr(m.getBlockPos().getCenter())<16384)
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(viewer,new com.flytech.net.FleetPacket(fx));
        }
        return repairLegacy?"旧锚点就绪":"结构就绪 · "+plan.dimensions();
    }
}
