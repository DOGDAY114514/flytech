package com.flytech.api.industry;

import java.util.*;
import java.util.concurrent.*;
import net.minecraft.resources.ResourceLocation;

/** Register from common setup, before recipes are loaded. IDs are resolved on server data reload. */
public final class IndustrialAPI {
    private static final Set<ResourceLocation> ores=ConcurrentHashMap.newKeySet();
    private static final Map<String,String> machines=new ConcurrentHashMap<>();
    private static final Map<ResourceLocation,ResourceLocation> crops=new ConcurrentHashMap<>();
    private IndustrialAPI(){}
    public static void mineral(ResourceLocation item){ores.add(item);}
    public static void machine(ResourceLocation block,ResourceLocation recipeType){machines.put(recipeType.toString(),block.toString());}
    public static void crop(ResourceLocation seed,ResourceLocation product){crops.put(seed,product);}
    public static boolean isMineral(ResourceLocation id){return ores.contains(id);}
    public static Map<String,String> machines(){return Map.copyOf(machines);}
    public static Map<ResourceLocation,ResourceLocation> crops(){return Map.copyOf(crops);}
}
