package com.flytech.logic;

import appeng.api.stacks.AEItemKey;
import com.flytech.block.StarGlass;
import com.flytech.blockentity.FleetMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;
import java.util.*;

public final class Structure {
    public static int radius(String type){
        return switch(type){
            case "quantum_matrix"->7;case "fusion_reactor"->15;case "void_rift"->20;case "space_elevator"->10;
            case "artificial_sun"->32;case "dimension_core"->40;case "dyson_sphere"->128;default->0;
        };
    }
    // The eight actual anchor blocks are kept close to the controller. The rest is projected.
    static List<BlockPos> missing(ServerLevel l,FleetMachine m){
        List<BlockPos> out=new ArrayList<>();
        for(int x:new int[]{-2,2})for(int y:new int[]{0,2})for(int z:new int[]{-2,2}){
            var pos=m.getBlockPos().offset(x,y,z);
            if(!AreaWork.available(l,pos,m)||!l.getBlockState(pos).is(StarGlass.GLASS.get()))out.add(pos);
        }
        return out;
    }
    static boolean formed(ServerLevel l,FleetMachine m){
        var list=missing(l,m);
        if(!list.isEmpty())m.report="缺 "+list.size()+" 个星璃水晶块 · 可一键搭建";
        return list.isEmpty();
    }
    static String assemble(ServerPlayer p,FleetMachine m){
        var l=p.serverLevel();var list=missing(l,m);
        if(radius(m.kind)==0||!p.mayBuild())return "不可搭建";
        for(var pos:list)if(!AreaWork.available(l,pos,m)||!l.mayInteract(p,pos)||!l.isEmptyBlock(pos)
                ||!l.isUnobstructed(StarGlass.GLASS.get().defaultBlockState(),pos,net.minecraft.world.phys.shapes.CollisionContext.empty()))return "锚点受阻 "+pos.toShortString();
        var item=StarGlass.GLASS.get().asItem();
        if(!p.isCreative()&&!list.isEmpty()){
            if(p.getInventory().countItem(item)>=list.size())p.getInventory().clearOrCountMatchingItems(s->s.is(item),list.size(),p.inventoryMenu.getCraftSlots());
            else if(!m.plant.take(AEItemKey.of(item),list.size()))return "需要星璃水晶块 ×"+list.size();
        }
        for(var pos:list)if(!l.setBlockAndUpdate(pos,StarGlass.GLASS.get().defaultBlockState())&&!p.isCreative())
            p.getInventory().placeItemBackInInventory(new ItemStack(item));
        return formed(l,m)?"锚点就绪":m.report;
    }
}
