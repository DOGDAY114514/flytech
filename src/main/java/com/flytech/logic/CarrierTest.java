package com.flytech.logic;

import com.flytech.FlyTech;
import com.flytech.blockentity.*;
import appeng.api.stacks.AEItemKey;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.nbt.*;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/** Only run by the opt-in, disposable self-test. */
final class CarrierTest {
    static final BlockPos P=new BlockPos(7,239,10);
    static FleetMachine machine(ServerLevel l,int i,String k) {
        var at=P.east(i);
        l.setBlockAndUpdate(at,FlyTech.MODULES.get(k).get().defaultBlockState());
        var m=(FleetMachine)l.getBlockEntity(at);
        m.bind(75);
        return m;
    }
    static FleetMachine get(ServerLevel l,int i) { return (FleetMachine)l.getBlockEntity(P.east(i)); }
    private static net.minecraft.world.entity.monster.Zombie hostile;
    private static net.minecraft.world.entity.projectile.Arrow arrow;
    static void engage(ServerLevel l) {
        var pad=get(l,2);
        pad.options.putInt("role",3);
        hostile=new net.minecraft.world.entity.monster.Zombie(l);
        hostile.setNoAi(true); hostile.setNoGravity(true); hostile.setPersistenceRequired();
        hostile.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD,new ItemStack(Items.IRON_HELMET));
        hostile.setPos(P.east(2).above(3).getCenter()); l.addFreshEntity(hostile);
        arrow=new net.minecraft.world.entity.projectile.Arrow(net.minecraft.world.entity.EntityType.ARROW,l);
        arrow.setPos(4.5,200,10.5); arrow.setDeltaMovement(0,0,-1); l.addFreshEntity(arrow);
        var glass=new BlockPos(4,200,5);
        l.setBlockAndUpdate(glass,Blocks.GLASS.defaultBlockState());
        l.explode(null,4.5,200.5,5.5,1.5f,net.minecraft.world.level.Level.ExplosionInteraction.TNT);
    }
    static boolean disengage(ServerLevel l) {
        get(l,2).options.putBoolean("work",false);
        boolean protectedGlass=l.getBlockState(new BlockPos(4,200,5)).is(Blocks.GLASS);
        boolean intercepted=arrow.isRemoved(), attacked=hostile.getHealth()<20;
        FlyTech.LOGGER.info("[fleet-test] arrow={} blast={} guard={} hp={}",intercepted,protectedGlass,attacked,hostile.getHealth());
        hostile.discard(); arrow.discard(); hostile=null; arrow=null;
        return protectedGlass && intercepted && attacked;
    }
    static final BlockPos WORK=P.below(12);
    static FleetMachine workshop(ServerLevel l,int x,String id) {
        var at=WORK.east(x);
        l.setBlockAndUpdate(at,FlyTech.MODULES.get(id).get().defaultBlockState());
        var m=(FleetMachine)l.getBlockEntity(at);
        m.bind(76); m.options.putBoolean("work",true); return m;
    }
    static void crafting(ServerLevel l) {
        l.setBlockAndUpdate(WORK,FlyTech.FLY_CONTROLLER.get().defaultBlockState());
        String[] parts={"creative_energy_cell","1k_crafting_storage","pattern_provider","molecular_assembler"};
        BlockPos[] at={WORK.below(),WORK.north(),WORK.above(),WORK.above(2)};
        for(int i=0;i<parts.length;i++)
            l.setBlockAndUpdate(at[i],BuiltInRegistries.BLOCK.get(ResourceLocation.parse("ae2:"+parts[i])).defaultBlockState());
        var provider=((appeng.blockentity.crafting.PatternProviderBlockEntity)l.getBlockEntity(at[2])).getLogic();
        var store=workshop(l,1,"graphite_storage");
        int slot=0;
        for(var ingot:new Item[]{Items.GOLD_INGOT,Items.IRON_INGOT}) {
            var input=new ItemStack[9];
            java.util.Arrays.setAll(input,i->new ItemStack(ingot));
            var table=net.minecraft.world.item.crafting.CraftingInput.of(3,3,java.util.Arrays.asList(input));
            var recipe=l.getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING,table,l).orElseThrow();
            var output=recipe.value().assemble(table,l.registryAccess());
            var pattern=appeng.api.crafting.PatternDetailsHelper.encodeCraftingPattern(recipe,input,output,false,false);
            provider.getPatternInv().setItemDirect(slot++,pattern);
            store.vault.insertInternal(AEItemKey.of(ingot),27);
        }
        provider.updatePatterns();
        var stock=workshop(l,2,"stock_keeper");
        stock.options.putString("filter","minecraft:gold_block");
        stock.options.putInt("limit",2);
        workshop(l,3,"fabricator");
        var builder=workshop(l,4,"builder");
        var e=new CompoundTag(); e.putString("block","minecraft:iron_block");
        var plan=new ListTag(); plan.add(e); builder.options.put("plan",plan);
    }
    static boolean crafted(ServerLevel l) {
        var store=(FleetMachine)l.getBlockEntity(WORK.east());
        var stock=(FleetMachine)l.getBlockEntity(WORK.east(2));
        var fab=(FleetMachine)l.getBlockEntity(WORK.east(3));
        var v=store.vault.view();
        boolean target=v.getLong(AEItemKey.of(Items.GOLD_BLOCK))==2 && v.getLong(AEItemKey.of(Items.GOLD_INGOT))==9;
        boolean build=l.getBlockState(WORK.east(5)).is(Blocks.IRON_BLOCK) && v.getLong(AEItemKey.of(Items.IRON_INGOT))==18;
        FlyTech.LOGGER.info("[fleet-test] stockCraft={} buildingCraft={} stock={} fab={} vault={}",target,build,stock.report,fab.report,v);
        return target && build;
    }
    static void setup(ServerLevel l) {
        crafting(l);
        var user=FakePlayerFactory.getMinecraft(l);
        FleetData.select(l,75,user);
        l.setChunkForced(1,0,true);
        l.setBlockAndUpdate(P,FlyTech.FLY_CONTROLLER.get().defaultBlockState());
        l.setBlockAndUpdate(P.above(),FlyTech.ME_FLYER.get().defaultBlockState());
        var engine=(MeFlyerBlockEntity)l.getBlockEntity(P.above());
        engine.bind(75); engine.setAirborne(true);
        l.setBlockAndUpdate(P.below(),BuiltInRegistries.BLOCK.get(ResourceLocation.parse("ae2:creative_energy_cell")).defaultBlockState());
        var core=machine(l,1,"mothership");
        core.options.putLong("lo",P.below().subtract(core.getBlockPos()).asLong());
        core.options.putLong("hi",P.offset(8,2,2).subtract(core.getBlockPos()).asLong());
        var pad=machine(l,2,"hangar");
        var store=machine(l,3,"graphite_storage");
        store.vault.insertInternal(AEItemKey.of(Items.GOLD_INGOT),21);
        store.vault.insertInternal(AEItemKey.of(Items.BRICKS),6);
        var recycle=machine(l,4,"recycler");
        recycle.options.putString("filter","minecraft:gold_ingot");
        recycle.options.putInt("limit",3);
        recycle.options.putBoolean("work",true);
        var port=machine(l,5,"wireless_interface");
        for (var m:new FleetMachine[]{pad,port}) {
            var chest=m.getBlockPos().south(2);
            l.setBlockAndUpdate(chest,Blocks.CHEST.defaultBlockState());
            ((Container)l.getBlockEntity(chest)).setItem(0,new ItemStack(m==pad?Items.CARROT:Items.POTATO,11));
            m.options.putLong("target",chest.asLong()); m.options.putBoolean("work",true);
        }
        for(int i=6;i<=7;i++) machine(l,i,"portal").options.putBoolean("work",true);
        var stock=machine(l,8,"stock_keeper");
        stock.options.putString("filter","minecraft:emerald"); stock.options.putInt("limit",16);
        stock.options.putBoolean("work",true);
    }
    static boolean first(ServerLevel l) {
        var v=get(l,3).vault.view();
        var pad=get(l,2);
        boolean ports=Defence.peer(get(l,6))==get(l,7);
        boolean stock=get(l,8).report.contains("缺样板");
        boolean delivery=v.getLong(AEItemKey.of(Items.CARROT))==11 && v.getLong(AEItemKey.of(Items.POTATO))==11;
        boolean pack=v.getLong(AEItemKey.of(Items.GOLD_BLOCK))==2 && v.getLong(AEItemKey.of(Items.GOLD_INGOT))==3;
        FlyTech.LOGGER.info("[fleet-test] portals={} stock={} cargo={} packing={} pad={} stockInfo={} vault={}",ports,stock,delivery,pack,pad.report,get(l,8).report,v);
        ListTag plan=new ListTag();
        for (int i=0;i<4;i++) {
            var e=new CompoundTag(); e.putString("block","minecraft:bricks"); e.putInt("offset",i+64);
            plan.add(e);
        }
        var bin=get(l,4);
        bin.options.putString("filter","minecraft:dirt");
        bin.options.putBoolean("void",true);
        get(l,3).vault.insertInternal(AEItemKey.of(Items.DIRT),30);
        var cauldron=P.east(5).north(2);
        l.setBlockAndUpdate(cauldron,Blocks.WATER_CAULDRON.defaultBlockState()
                .setValue(net.minecraft.world.level.block.LayeredCauldronBlock.LEVEL,3));
        get(l,5).options.putLong("target",cauldron.asLong());
        pad.options.put("plan",plan);
        pad.options.putInt("role",1);
        return ports && stock && delivery && pack;
    }
    static boolean second(ServerLevel l) {
        var pad=get(l,2);
        var loc=P.east(3).south();
        boolean build=true;
        for(int i=0;i<4;i++) build &= l.getBlockState(loc.east(i)).is(Blocks.BRICKS);
        l.removeBlock(loc,false);
        pad.options.putLong("origin",BlockPos.ZERO.east().asLong());
        pad.options.putInt("role",2);
        FlyTech.LOGGER.info("[fleet-test] swarm={} projection={}",build,Supply.projection(pad).length);
        var water=appeng.api.stacks.AEFluidKey.of(net.minecraft.world.level.material.Fluids.WATER);
        boolean reserve=get(l,3).vault.view().getLong(AEItemKey.of(Items.DIRT))==3;
        get(l,4).options.putBoolean("work",false);
        FlyTech.LOGGER.info("[fleet-test] disposalReserve={}",reserve);
        boolean drained=get(l,3).vault.view().getLong(water)==1000 && l.getBlockState(P.east(5).north(2)).is(Blocks.CAULDRON);
        var port=get(l,5);
        port.options.putBoolean("export",true); port.options.putString("filter","minecraft:water"); port.install("filter");
        FlyTech.LOGGER.info("[fleet-test] wirelessFluidIn={}",drained);
        return build && reserve && drained && Supply.projection(pad).length==8;
    }
    // Only exercised in a disposable world with the separate QA addon and both flags.
    static final BlockPos JUMP=new BlockPos(12,1,0);
    static final BlockPos RELAY=P.east(3).above();
    static final BlockPos DISPENSER=P.east(4).above();
    static boolean adapterChecks(ServerLevel l) {
        var player=FakePlayerFactory.getMinecraft(l);
        var id=ResourceLocation.parse("ship_example:relay");
        if (!BuiltInRegistries.BLOCK.containsKey(id)) return false;
        l.setBlockAndUpdate(RELAY,Blocks.JUKEBOX.defaultBlockState());
        boolean unknown=Ship.command(player,75,"12,1,0",false).contains("未适配");
        l.setBlockAndUpdate(RELAY,BuiltInRegistries.BLOCK.get(id).defaultBlockState());
        var be=l.getBlockEntity(RELAY);
        var tag=be.saveWithFullMetadata(l.registryAccess());
        tag.putInt("counter",23);
        tag.putLong("anchor",P.below(4).asLong());
        be.loadWithComponents(tag,l.registryAccess());
        boolean partial=Ship.command(player,75,"12,1,0",false).contains("框入");
        tag.putLong("anchor",RELAY.below().asLong());
        be.loadWithComponents(tag,l.registryAccess());
        l.setBlockAndUpdate(DISPENSER,Blocks.DISPENSER.defaultBlockState());
        ((Container)l.getBlockEntity(DISPENSER)).setItem(0,new ItemStack(Items.QUARTZ,7));
        boolean ok=Ship.command(player,75,"12,1,0",false).contains("AE");
        l.setBlockAndUpdate(RELAY.above(),Blocks.REDSTONE_BLOCK.defaultBlockState());
        boolean veto=Ship.command(player,75,"",true).contains("红石") && l.getBlockEntity(RELAY)==be;
        l.removeBlock(RELAY.above(),false);
        FlyTech.LOGGER.info("[ship-api] unknown={} partial={} preview={} vetoOnConfirm={}",unknown,partial,ok,veto);
        return unknown && partial && ok && veto;
    }
    static boolean intact(ServerLevel l) {
        var pos=RELAY.offset(JUMP);
        var be=l.getBlockEntity(pos);
        if (be==null || !(l.getBlockEntity(DISPENSER.offset(JUMP)) instanceof Container inv)) return false;
        var n=be.saveWithFullMetadata(l.registryAccess());
        return n.getLong("anchor")==pos.below().asLong() && n.getInt("counter")==23
                && inv.getItem(0).is(Items.QUARTZ) && inv.getItem(0).getCount()==7 && l.isEmptyBlock(RELAY);
    }
    static boolean adapterRollback(ServerLevel l) {
        var player=FakePlayerFactory.getMinecraft(l);
        var at=P.east(7).above().offset(JUMP);
        boolean landed=intact(l);
        l.setBlockAndUpdate(at,Blocks.DROPPER.defaultBlockState());
        var pre=Ship.command(player,75,"1,0,0",false);
        var result=Ship.command(player,75,"",true);
        var machine=l.getBlockEntity(at);
        boolean restored=result.contains("已还原") && intact(l) && machine!=null
                && machine.getPersistentData().getBoolean("qaRollback") && l.isEmptyBlock(at.east());
        FlyTech.LOGGER.info("[ship-api] landed={} overlappingRollback={} preview={} result={}",landed,restored,pre,result);
        return landed && restored;
    }
    static boolean move(ServerLevel l) {
        var user=FakePlayerFactory.getMinecraft(l);
        var pos=P.east(2).south(2);
        ((Container)l.getBlockEntity(pos)).setItem(0,new ItemStack(Items.AMETHYST_SHARD,13));
        boolean repair=l.getBlockState(P.east(3).south()).is(Blocks.BRICKS);
        var d=new BlockPos(12,1,0);
        var wall=P.offset(d);
        l.setBlockAndUpdate(wall,Blocks.OBSIDIAN.defaultBlockState());
        var denied=Ship.command(user,75,"12,1,0",false);
        l.removeBlock(wall,false);
        var preview=Ship.command(user,75,"12,1,0",false);
        var result=Ship.command(user,75,"",true);
        boolean moved=l.isEmptyBlock(pos) && l.getBlockEntity(pos.offset(d)) instanceof Container c
                && c.getItem(0).getCount()==13 && l.getBlockEntity(P.east(3).offset(d)) instanceof FleetMachine f
                && f.vault.view().getLong(AEItemKey.of(Items.BRICKS))==1;
        FlyTech.LOGGER.info("[fleet-test] repair={} blocked={} preview={} move={} cargoPreserved={}",repair,denied,preview,result,moved);
        boolean filled=l.getBlockState(P.east(5).north(2)).is(Blocks.WATER_CAULDRON);
        boolean clean=l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                new net.minecraft.world.phys.AABB(P).inflate(6)).isEmpty();
        FlyTech.LOGGER.info("[fleet-test] wirelessFluidOut={} noContainerDrops={}",filled,clean);
        return repair && denied.contains("被挡") && moved && filled && clean;
    }
}
