package com.flytech.logic;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import java.util.*;

/** Module identity is the registry name of its physical item, never a bit index. */
public final class Factory {
    public static final int SPEED=Integer.MAX_VALUE;
    public static final Factory INSCRIBER=new Factory("压印","ae2:inscriber",-36,-118);
    public static final Factory CHARGER=new Factory("充能","ae2:charger",-37,-3);
    static final List<Factory> BASE=List.of(INSCRIBER,CHARGER,
            new Factory("浸泡","ae2:growth_accelerator",-37,22),
            new Factory("爆炸","ae2:condenser",-37,47),
            new Factory("熵变","ae2:entropy_manipulator",37,-118),
            new Factory("熔炼","minecraft:blast_furnace",38,-62),
            new Factory("切石","minecraft:stonecutter",38,-36),
            new Factory("装配","ae2:molecular_assembler",38,-10));
    public final String title,id;
    public final int x,z;
    Factory(String type,String item,int x,int z) { title=type; id=item; this.x=x; this.z=z; }
    public Item item() { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)); }
    public static Factory[] values() { return BASE.toArray(Factory[]::new); }
    public static Factory at(int index,String type,String id) {
        if(index<BASE.size()) return BASE.get(index);
        int n=index-BASE.size();
        return new Factory(type,id,n%2==0?-38:38,-95-16*(n/2));
    }
    static int extra(int size) { return Math.max(0,(size-BASE.size()+1)/2)*16; }
}
