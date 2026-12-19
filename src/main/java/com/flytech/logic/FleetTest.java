package com.flytech.logic;

import com.flytech.FlyTech;
import com.flytech.blockentity.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.*;
import net.minecraft.world.item.*;
import net.minecraft.nbt.*;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import appeng.api.stacks.AEItemKey;

/** Invoked only in the flag-driven disposable test world. */
final class FleetTest {
    static final BlockPos P=new BlockPos(1,210,1);
    static FleetMachine device(ServerLevel l,String id,int x) {
        var p=P.offset(x,-2,4);
        l.setBlockAndUpdate(p,FlyTech.MODULES.get(id).get().defaultBlockState());
        var m=(FleetMachine)l.getBlockEntity(p);
        m.bind(71);
        return m;
    }
    static void setup(ServerLevel l) {
        var user=FakePlayerFactory.getMinecraft(l);
        FleetData.select(l,71,user);
        var g=FleetData.profile(l,71);
        for (String key:new String[]{"floor","dry","pickup","shield"}) g.putBoolean(key,true);
        for (int i:new int[]{0,8,11}) for (int j:new int[]{0,8}) {
            var p=P.offset(i,0,j);
            l.setBlockAndUpdate(p.below(),FlyTech.FLY_CONTROLLER.get().defaultBlockState());
            l.setBlockAndUpdate(p,FlyTech.ME_FLYER.get().defaultBlockState());
            var f=(MeFlyerBlockEntity)l.getBlockEntity(p);
            f.bind(i==11 ? 72 : 71); f.setAirborne(true);
        }
        l.setBlockAndUpdate(P.below(2),BuiltInRegistries.BLOCK.get(ResourceLocation.parse("ae2:creative_energy_cell")).defaultBlockState());
        var storage=device(l,"graphite_storage",0); storage.install("wireless");
        storage.vault.insertInternal(AEItemKey.of(Items.STONE),8);
        var logistics=device(l,"logistics",2);
        l.setBlockAndUpdate(logistics.getBlockPos().below(),Blocks.CHEST.defaultBlockState());
        ((net.minecraft.world.Container)l.getBlockEntity(logistics.getBlockPos().below())).setItem(0,new ItemStack(Items.APPLE,7));
        logistics.options.putBoolean("work",true);
        var b=device(l,"builder",4);
        var entry=new CompoundTag(); entry.putString("block","minecraft:stone");
        var plan=new ListTag(); plan.add(entry); b.options.put("plan",plan);
        b.options.putBoolean("work",true); b.install("repair");
        var weather=device(l,"weather",6); weather.install("loader");
        weather.options.putInt("cx",4);
        // Keep the crop machine out of the radio's physical AE connection.
        var gather=device(l,"harvester",14);
        // Extend perpendicular to the row, away from the weather machine at x=6.
        var cablePos=P.offset(8,-2,5);
        l.setBlockAndUpdate(cablePos,FlyTech.MODULES.get("graphite_cable").get().defaultBlockState());
        ((FleetMachine)l.getBlockEntity(cablePos)).bind(71);
        var crop=gather.getBlockPos().below();
        l.setBlockAndUpdate(crop.below(),Blocks.FARMLAND.defaultBlockState());
        l.setBlockAndUpdate(crop,((CropBlock)Blocks.WHEAT).getStateForAge(7));
        gather.options.putBoolean("work",true);
        var drop=new net.minecraft.world.entity.item.ItemEntity(l,4.5,208,4.5,new ItemStack(Items.IRON_INGOT,3));
        drop.setNoGravity(true);
        l.addFreshEntity(drop);
        device(l,"wireless",8);
        var gate=device(l,"spatial",12);
        var other=l.getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        other.setChunkForced(0,0,true);
        other.setBlockAndUpdate(P,FlyTech.MODULES.get("spatial").get().defaultBlockState());
        ((FleetMachine)other.getBlockEntity(P)).bind(71);
        var h=device(l,"harvester",10);
        l.setBlockAndUpdate(h.getBlockPos().below(),Blocks.DIAMOND_ORE.defaultBlockState());
        h.install("silk"); h.options.putBoolean("work",true); h.options.putBoolean("mine",true);
    }
    static boolean check(ServerLevel l) {
        var a=(MeFlyerBlockEntity)l.getBlockEntity(P);
        var b=(MeFlyerBlockEntity)l.getBlockEntity(P.east(11));
        var vault=(FleetMachine)l.getBlockEntity(P.offset(0,-2,4));
        var radio=(FleetMachine)l.getBlockEntity(P.offset(8,-2,4));
        var other=l.getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        var gate=(FleetMachine)other.getBlockEntity(P);
        boolean cross=gate.isOnline() && gate.gridNode().getGrid()==FlyerRegistry.nodeAt(l,P.below()).getGrid();
        gate.options.putInt("band",5);
        FlyTech.LOGGER.info("[fleet-test] crossDimension={}",cross);
        boolean groups=a.getGroupSize()==4 && b.getGroupSize()==2 &&
            FlyerRegistry.nodeAt(l,P.below()).getGrid()!=FlyerRegistry.nodeAt(l,P.east(11).below()).getGrid();
        boolean floor=l.getBlockState(P.offset(1,-4,1)).is(FlyTech.FIELD.get());
        boolean dry=Fleet.dry(l,P.below(2));
        boolean wireless=radio.isOnline() && radio.gridNode().getGrid()==FlyerRegistry.nodeAt(l,P.below()).getGrid();
        boolean build=l.getBlockState(P.offset(5,-2,4)).is(Blocks.STONE);
        boolean item=vault.vault.view().getLong(AEItemKey.of(Items.APPLE))==7;
        boolean mine=vault.vault.view().getLong(AEItemKey.of(Items.DIAMOND_ORE))==1;
        FlyTech.LOGGER.info("[fleet-test] groups={} floor={} dry={} wireless={} build={} logistics={} mining={} vault={}",
                groups,floor,dry,wireless,build,item,mine,vault.vault.view());
        boolean crops=vault.vault.view().getLong(AEItemKey.of(Items.WHEAT))==1;
        boolean pickup=vault.vault.view().getLong(AEItemKey.of(Items.IRON_INGOT))==3;
        boolean loaded=l.isLoaded(P.east(64));
        var water=appeng.api.stacks.AEFluidKey.of(net.minecraft.world.level.material.Fluids.WATER);
        vault.vault.insertInternal(water,1000);
        var drops=Block.getDrops(vault.getBlockState(),l,vault.getBlockPos(),vault);
        var tag=drops.getFirst().get(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA).copyTag();
        var restored=new FleetMachine(vault.getBlockPos(),vault.getBlockState());
        restored.loadWithComponents(tag,l.registryAccess());
        boolean preserved=restored.vault.view().getLong(water)==1000 && restored.chip("wireless")
                && restored.vault.view().getLong(AEItemKey.of(Items.APPLE))==7 && restored.fleet()==0;
        FlyTech.LOGGER.info("[fleet-test] crops={} pickup={} chunk={} drop={}",crops,pickup,loaded,preserved);
        FleetData.profile(l,71).putBoolean("floor",false);
        l.removeBlock(P.offset(5,-2,4),false);
        radio.bind(73);
        return crops && pickup && loaded && preserved && cross && groups && floor && dry && wireless && build && item && mine;
    }
    static boolean cleanup(ServerLevel l) {
        var radio=(FleetMachine)l.getBlockEntity(P.offset(8,-2,4));
        var other=l.getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        var gate=(FleetMachine)other.getBlockEntity(P);
        boolean separated=gate.gridNode().getGrid()!=FlyerRegistry.nodeAt(l,P.below()).getGrid();
        other.setChunkForced(0,0,false);
        FlyTech.LOGGER.info("[fleet-test] crossDisconnect={}",separated);
        boolean disconnect=radio.gridNode().getGrid()!=FlyerRegistry.nodeAt(l,P.below()).getGrid();
        var cable=(FleetMachine)l.getBlockEntity(P.offset(8,-2,5));
        boolean adjacent=cable.gridNode().getGrid()==radio.gridNode().getGrid();
        FlyTech.LOGGER.info("[fleet-test] physicalCableRemains={}",adjacent);
        boolean repair=l.getBlockState(P.offset(5,-2,4)).is(Blocks.STONE);
        boolean floor=l.isEmptyBlock(P.offset(1,-4,1));
        FlyTech.LOGGER.info("[fleet-test] disconnect={} repaired={} floorRemoved={}",disconnect,repair,floor);
        return adjacent && separated && disconnect && repair && floor;
    }
}
