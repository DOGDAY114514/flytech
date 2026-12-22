package com.flytech.logic;

import appeng.api.stacks.*;
import com.flytech.FlyTech;
import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.ModList;
import java.util.*;

/** Common-side discovery. Only loaded recipes are examined, after data pack conditions. */
@net.neoforged.fml.common.EventBusSubscriber(modid="flytech")
public final class FactoryCatalog {
    @net.neoforged.bus.api.SubscribeEvent
    public static void start(net.neoforged.neoforge.event.server.ServerStartedEvent event) {
        get(event.getServer().overworld());
    }
    @net.neoforged.bus.api.SubscribeEvent
    public static void reload(net.neoforged.neoforge.event.OnDatapackSyncEvent event) {
        if(event.getPlayer()==null) {
            reset();
            get(event.getPlayerList().getServer().overworld());
        }
    }
    private static FactoryCatalog current;
    private final Object manager;
    final List<Factory> factories=new ArrayList<>(Factory.BASE);
    final Map<RecipeHolder<?>,Workshop.Process> machines=new IdentityHashMap<>();
    final Set<ResourceLocation> failed=new HashSet<>();
    private final Set<String> addons=new HashSet<>();
    private final Map<String,String> mappings=new TreeMap<>();
    static FactoryCatalog get(ServerLevel l) {
        if(current==null || current.manager!=l.getRecipeManager()) current=new FactoryCatalog(l);
        return current;
    }
    int addonCount() { return addons.size(); }
    static void reset() { current=null; }
    int extra() { return Factory.extra(factories.size()); }
    boolean recipeSource(ResourceLocation id) { return id.getNamespace().equals("ae2") || addons.contains(id.getNamespace()); }
    private FactoryCatalog(ServerLevel l) {
        manager=l.getRecipeManager();
        for(var mod:ModList.get().getMods()) {
            String id=mod.getModId();
            if(!id.equals("flytech") && !id.equals("ae2") && (id.contains("ae2") ||
                    mod.getDependencies().stream().anyMatch(d->d.getModId().equals("ae2")))) addons.add(id);
        }
        boolean changed;
        do {
            changed=false;
            for(var mod:ModList.get().getMods()) {
                String id=mod.getModId();
                if(!addons.contains(id) && !Set.of("minecraft","neoforge","flytech","ae2").contains(id)
                        && mod.getDependencies().stream().anyMatch(d->addons.contains(d.getModId()) && d.getType().name().equals("REQUIRED")))
                    changed|=addons.add(id);
            }
        } while(changed);
        // Upgraded devices often reuse AE2 recipe types instead of registering their own.
        var aliases=Map.of("inscriber","压印","charger","充能","molecular_assembler","装配");
        for(var block:BuiltInRegistries.BLOCK.keySet()) {
            if(!addons.contains(block.getNamespace()) || !BuiltInRegistries.ITEM.containsKey(block)) continue;
            for(var family:aliases.entrySet()) {
                if(block.getPath().equals(family.getKey()) || block.getPath().endsWith("_"+family.getKey()))
                    mappings.put(block.toString(),family.getValue());
            }
        }
        var overrides=new HashMap<String,String>(com.flytech.api.industry.IndustrialAPI.machines());
        l.getServer().getResourceManager().listResources("flytech/factories",r->r.getPath().endsWith(".json")).forEach((id,res)->{
            try(var reader=res.openAsReader()) {
                var map=JsonParser.parseReader(reader).getAsJsonObject();
                var block=ResourceLocation.parse(map.get("block").getAsString());
                if(!BuiltInRegistries.ITEM.containsKey(block) || !BuiltInRegistries.BLOCK.containsKey(block)) return;
                for(var entry:map.getAsJsonArray("types")) overrides.put(entry.getAsString(),block.toString());
            } catch(Exception err) { FlyTech.LOGGER.warn("Cannot read factory mapping {}",id,err); }
        });
        var ignored=new HashSet<String>();
        for(var holder:l.getRecipeManager().getRecipes()) {
            var recipe=holder.value();
            var type=BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
            var serializer=BuiltInRegistries.RECIPE_SERIALIZER.getKey(recipe.getSerializer());
            if(type==null) type=serializer;
            if(type==null) continue;
            String id=overrides.get(type.toString());
            if(id==null && serializer!=null) id=overrides.get(serializer.toString());
            if(id==null) id=findMachine(recipe,type,serializer);
            if(id==null) continue;
            if(addons.contains(ResourceLocation.parse(id).getNamespace())) mappings.put(id,id);
            try {
                var json=Recipe.CODEC.encodeStart(l.registryAccess().createSerializationContext(JsonOps.INSTANCE),recipe)
                        .getOrThrow().getAsJsonObject();
                var process=parse(l,holder,id,json);
                if(process!=null) { mappings.put(id,id); machines.put(holder,process); }
                else ignored.add(type.toString());
            } catch(RuntimeException e) {
                if(ignored.add(type.toString())) FlyTech.LOGGER.warn("Skipped {} ({})",holder.id(),e.toString());
            }
        }
        mappings.forEach((id,family)->factories.add(Factory.at(factories.size(),family,id)));
        FlyTech.LOGGER.info("Carrier factories {} extraLength={} recipes={} unsupported={} detectedMods={}",mappings,extra(),machines.size(),ignored,addons);
    }
    private boolean industrial(ResourceLocation id) {
        return !Set.of("ae2","minecraft","neoforge","flytech").contains(id.getNamespace());
    }
    private String findMachine(Recipe<?> recipe,ResourceLocation type,ResourceLocation serializer) {
        if(recipe instanceof CraftingRecipe || recipe instanceof AbstractCookingRecipe || recipe instanceof StonecutterRecipe
                || recipe instanceof SmithingRecipe) return null;
        var candidates=new LinkedHashSet<ResourceLocation>();
        if(serializer!=null && industrial(serializer)) candidates.add(serializer);
        if(industrial(type)) candidates.add(type);
        if(candidates.isEmpty()) return null;
        String name=recipe.getClass().getSimpleName().replaceFirst("Recipe$","")
                .replaceAll("([a-z0-9])([A-Z])","$1_$2").toLowerCase(Locale.ROOT);
        for(var candidate:candidates) {
            var paths=new LinkedHashSet<String>();
            paths.add(candidate.getPath());
            paths.add(candidate.getPath().replaceFirst("^.*/",""));
            if(candidate.getNamespace().equals("mekanism")) {
                switch(candidate.getPath()) {
                    case "crushing" -> paths.add("crusher");
                    case "enriching" -> paths.add("enrichment_chamber");
                    case "smelting" -> paths.add("energized_smelter");
                }
            }
            if(ResourceLocation.isValidPath(name) && !name.isEmpty()) paths.add(name);
            paths.add(candidate.getPath().replaceFirst("(_recipe|_processing)$",""));
            for(var path:paths) for(String suffix:List.of("","_chamber","_machine","_factory","_processor","_assembler")) {
                var block=candidate.withPath(path+suffix);
                if(BuiltInRegistries.BLOCK.containsKey(block) && BuiltInRegistries.ITEM.containsKey(block))
                    return block.toString();
            }
        }
        try {
            var icon=recipe.getToastSymbol();
            if(icon.getItem() instanceof BlockItem b) {
                var key=BuiltInRegistries.BLOCK.getKey(b.getBlock());
                if(candidates.stream().anyMatch(c->c.getNamespace().equals(key.getNamespace()))) return key.toString();
            }
        } catch(RuntimeException ignored) {}
        return null;
    }
    private static final Set<String> FIELDS=Set.of("type","input_items","input_fluid","input_fluids","inputs","input","ingredients",
            "ingredient","fuel","output","outputs","result","results","input_energy","energy","time","duration","chance","group","neoforge:conditions");
    private static Workshop.Process parse(ServerLevel l,RecipeHolder<?> holder,String id,JsonObject json) {
        if(!FIELDS.containsAll(json.keySet())) return null;
        boolean fixer=id.equals("extendedae:crystal_fixer");
        if(json.has("chance") && !fixer) return null;
        var in=new ArrayList<Workshop.Input>();
        var out=new LinkedHashMap<AEKey,Long>();
        for(String key:List.of("input_items","input_fluid","input_fluids","inputs","input","ingredients","ingredient","fuel")) {
            if(!json.has(key)) continue;
            for(var raw:entries(json.get(key))) {
                var part=raw.getAsJsonObject();
                if(part.has("chance") || part.has("amount") && part.has("count")) return null;
                if(part.has("ingredient") && !Set.of("ingredient","amount","count").containsAll(part.keySet())) return null;
                long count=count(part);
                if(fixer && key.equals("fuel") && json.has("chance")) {
                    int chance=json.get("chance").getAsInt();
                    if(chance<=0 || chance>10000) return null;
                    count*=Math.ceilDiv(10000,chance);
                }
                var spec=part.has("ingredient")?part.getAsJsonObject("ingredient"):part;
                if(spec!=part && (spec.has("amount") || spec.has("count"))) return null;
                if(spec.has("id") && !Set.of("id","components","count","amount").containsAll(spec.keySet())) return null;
                if(spec.has("fluid") && !Set.of("fluid","amount","count").containsAll(spec.keySet())) return null;
                List<AEKey> choices;
                if(spec.has("fluid") || key.startsWith("input_fluid")) {
                    var fluid=BuiltInRegistries.FLUID.get(ResourceLocation.parse(spec.get("fluid").getAsString()));
                    if(fluid==Fluids.EMPTY) return null;
                    choices=List.of(AEFluidKey.of(fluid));
                } else if(spec.has("id")) {
                    var item=ItemStack.CODEC.parse(l.registryAccess().createSerializationContext(JsonOps.INSTANCE),spec).getOrThrow();
                    choices=List.of(AEItemKey.of(item));
                } else {
                    if(!Set.of("tag","item","amount","count").containsAll(spec.keySet())) return null;
                    var ingredient=Ingredient.CODEC.parse(l.registryAccess().createSerializationContext(JsonOps.INSTANCE),spec).getOrThrow();
                    choices=Arrays.stream(ingredient.getItems()).filter(i->!i.isEmpty() && ingredient.test(i)).map(i->(AEKey)AEItemKey.of(i)).toList();
                }
                if(count<=0 || count>Integer.MAX_VALUE || choices.isEmpty()) return null;
                in.add(new Workshop.Input(choices,count,false));
            }
        }
        for(String key:List.of("output","outputs","result","results")) {
            if(!json.has(key)) continue;
            for(var raw:entries(json.get(key))) {
                var part=raw.getAsJsonObject();
                if(part.has("chance")) return null;
                long count=count(part);
                AEKey result;
                if(part.has("#t")) {
                    var stack=GenericStack.CODEC.parse(l.registryAccess().createSerializationContext(JsonOps.INSTANCE),part).getOrThrow();
                    result=stack.what(); count=stack.amount();
                } else {
                    if(!part.has("id") || !Set.of("id","components","count").containsAll(part.keySet())) return null;
                    result=AEItemKey.of(ItemStack.CODEC.parse(l.registryAccess().createSerializationContext(JsonOps.INSTANCE),part).getOrThrow());
                }
                if(count<=0 || count>Integer.MAX_VALUE || result==null) return null;
                out.merge(result,count,Long::sum);
            }
        }
        if(in.isEmpty() || out.isEmpty() || in.size()>9 || out.size()>3
                || in.stream().mapToLong(Workshop.Input::count).sum()>Integer.MAX_VALUE
                || out.values().stream().anyMatch(n->n>Integer.MAX_VALUE)) return null;
        return new Workshop.Process(holder,id,in,out);
    }
    private static long count(JsonObject o) {
        return o.has("amount")?o.get("amount").getAsLong():o.has("count")?o.get("count").getAsLong():1;
    }
    private static Iterable<JsonElement> entries(JsonElement part) { return part.isJsonArray()?part.getAsJsonArray():List.of(part); }
}
