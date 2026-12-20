package com.flytech.logic;

import appeng.api.stacks.*;
import appeng.api.config.Actionable;
import com.flytech.FlyTech;
import com.flytech.blockentity.FleetMachine;
import net.minecraft.client.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.nbt.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.util.*;
import java.nio.file.*;

@EventBusSubscriber(modid="flytech",value=Dist.CLIENT)
public class EmpireCheck {
    static int ticks,age;
    static final BlockPos P=new BlockPos(46,157,38), C=P.offset(2,-1,2);
    static FleetMachine farm,hub,generator,refinery,builder,matrix;
    static ServerLevel l;
    static Block block(String name){return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(name));}
    static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        FlyTech.LOGGER.info("[industry2] PASS "+message);
    }
    static FleetMachine put(ServerPlayer p,BlockPos at,String id){
        l.setBlockAndUpdate(at,FlyTech.MODULES.get(id).get().defaultBlockState());
        var m=(FleetMachine)l.getBlockEntity(at);m.placedBy(p);return m;
    }
    static void test(ServerPlayer p,int t)throws Exception{
        l=p.serverLevel();
        if(t==4){
            p.setGameMode(GameType.CREATIVE);p.getAbilities().flying=true;p.onUpdateAbilities();
            p.teleportTo(l,54,162,48,147,30);
            l.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,l.getServer());l.setDayTime(2000);
            l.setWeatherParameters(8000,0,false,false);
        }
        if(t==28){
            for(int x=0;x<=5;x++)for(int z=0;z<=5;z++){
                var at=P.offset(x,-2,z);
                l.setBlockAndUpdate(at,Blocks.FARMLAND.defaultBlockState());
                if(x>0&&x<5&&z>0&&z<5)l.setBlockAndUpdate(at.above(),Blocks.WHEAT.defaultBlockState());
            }
            l.setBlockAndUpdate(C.below(),block("mysticalagriculture:inferium_farmland").defaultBlockState());
            l.setBlockAndUpdate(C,block("mysticalagriculture:inferium_crop").defaultBlockState());
            farm=put(p,P,"area_farm");put(p,P.east(5),"area_farm");put(p,P.south(5),"area_farm");put(p,P.offset(5,0,5),"area_farm");
            farm.plant.receiveEnergy(500000,false);
            hub=put(p,P.west(3),"industry_hub");
            l.setBlockAndUpdate(P.west(3).below(),block("ae2:creative_energy_cell").defaultBlockState());
            l.setBlockAndUpdate(P.west(4),block("ae2:drive").defaultBlockState());
            var drive=(appeng.blockentity.storage.DriveBlockEntity)l.getBlockEntity(P.west(4));
            drive.getInternalInventory().setItemDirect(0,new ItemStack(Plant.item("appflux:fe_1k_cell")));
            drive.getInternalInventory().setItemDirect(1,new ItemStack(Plant.item("ae2:item_storage_cell_64k")));
            generator=put(p,P.west(5),"fusion_reactor");
            check(Structure.assemble(p,generator).contains("就绪"),"anchors");
            generator.plant.input.setStackInSlot(0,new ItemStack(Plant.item("starglass_crystal"),2));
            refinery=put(p,P.west(2),"crystal_refinery");
            refinery.plant.input.setStackInSlot(0,new ItemStack(Plant.item("starglass_crystal"),4));
            builder=put(p,P.offset(0,0,-5),"area_builder");
            matrix=put(p,P.west(6),"quantum_matrix");
            check(Structure.assemble(p,matrix).contains("就绪"),"matrix frame");
        }
        if(t==35){
            var card=new ItemStack(Plant.item("ae2:speed_card"));
            check(farm.cards.add(card)&&farm.rate()==5,"AE speed card");
            var copy=new Cards();var tag=new CompoundTag();farm.cards.save(tag,l.registryAccess());copy.load(tag,l.registryAccess());
            check(copy.speed()==5,"persist card");
        }
        if(t==50){
            Files.createDirectories(Path.of("schematics"));
            for(String name:List.of("base.nbt","base.rts","base.litematic","base.json")){
                var file=Path.of("schematics",name);
                if(name.endsWith(".json")){
                    var json=new com.google.gson.JsonObject();json.addProperty("statePosArrayList","{startpos:{X:0,Y:0,Z:0},endpos:{X:0,Y:0,Z:0},blockstatemap:[{Name:'minecraft:stone'}],statelist:[I;0]}");
                    Files.writeString(file,json.toString());
                }else{
                    var tag=TagParser.parseTag(name.endsWith(".litematic")?"{Regions:{a:{Position:{x:0,y:0,z:0},Size:{x:-1,y:1,z:1},BlockStatePalette:[{Name:'minecraft:stone'}],BlockStates:[L;0L]}}}":"{palette:[{Name:'minecraft:stone'}],blocks:[{pos:[0,0,0],state:0}]}");
                    NbtIo.writeCompressed(tag,file);
                }
                check(Blueprints.load(builder,name).contains("已导入"),"blueprint "+name);
            }
            var rts=new com.rtsbuilding.rtsbuilding.common.blueprint.model.RtsBlueprint("src","sample",
                    com.rtsbuilding.rtsbuilding.common.blueprint.model.BlueprintFormat.VANILLA_NBT,
                    new Vec3i(1,1,1),List.of(new com.rtsbuilding.rtsbuilding.common.blueprint.model.RtsBlueprintBlock(
                    BlockPos.ZERO,Blocks.STONE.defaultBlockState(),new CompoundTag())),Map.of());
            com.rtsbuilding.rtsbuilding.common.blueprint.io.BlueprintWriters.writeVanillaStructure(rts,Path.of("schematics/rts.nbt"));
            check(Blueprints.load(builder,"rts.nbt").contains("已导入"),"RTS writer round trip");
            builder.plant.receiveEnergy(10000,false);
            builder.plant.input.setStackInSlot(0,new ItemStack(Items.STONE));
            Blueprints.build(l,builder.plant,builder,P.north(4),2,2,1);
            check(l.getBlockState(P.north(4)).is(Blocks.STONE)&&builder.plant.input.getStackInSlot(0).isEmpty(),"build debits");
        }
        if(t==61){
            var off=put(p,P.north(10),"crystal_refinery");
            off.plant.input.setStackInSlot(0,new ItemStack(Plant.item("starglass_crystal"),4));
            off.plant.update(l);
            check(off.plant.input.getStackInSlot(0).getCount()==4&&off.vault.view().isEmpty(),"no power no consumption");
            off.plant.receiveEnergy(300,false);off.plant.update(l);
            int remaining=off.plant.power;
            off.plant.update(l);
            check(remaining==off.plant.power&&remaining==268,"idle power preserved");
            var copy=new FleetMachine(off.getBlockPos(),off.getBlockState());
            copy.loadWithComponents(off.saveWithoutMetadata(l.registryAccess()),l.registryAccess());
            check(copy.plant.power==268&&copy.plant.extractItem(9,1,false).is(Plant.item("pure_starglass")),"buffer persistence");
            var press=put(p,P.north(12),"singularity_press");
            press.plant.receiveEnergy(4096,false);
            for(int i=0;i<8;i++)press.plant.insertItem(i,new ItemStack(Items.STONE,64),false);
            press.plant.update(l);
            check(press.plant.extractItem(9,1,false).is(Plant.item("industrial_singularity")),"singularity press");
            var re=put(p,P.north(14),"reconstructor");
            re.options.putString("filter","minecraft:diamond");
            re.plant.receiveEnergy(4096,false);re.plant.insertItem(0,new ItemStack(Items.COBBLESTONE,8),false);
            re.plant.update(l);
            check(re.plant.extractItem(9,1,false).is(Items.DIAMOND),"reconstruct");
            var right=P.east(11);
            var power=put(p,right,"area_power");
            var recv=put(p,right.offset(1,0,1),"reconstructor");
            power.plant.receiveEnergy(10000,false);
            AreaWork.supply(l,power.plant,recv.getBlockPos(),4096);
            check(recv.plant.power==4096&&power.plant.power==5904,"wireless FE conservation");
            check(Blueprints.load(builder,"../base.nbt").startsWith("请"),"file boundary");
        }
        if(t==80){
            var source=P.offset(9,0,-8);
            var nether=l.getServer().getLevel(Level.NETHER);
            nether.setChunkForced(3,2,true);
            FleetData.select(l,822,p);
            var m=put(p,source,"ship_transport");m.bind(822);
            var core=put(p,source.east(),"mothership");core.bind(822);
            l.setBlockAndUpdate(source.below(),block("ae2:creative_energy_cell").defaultBlockState());
            var at=source.south(2);
            l.setBlockAndUpdate(at,Blocks.BARREL.defaultBlockState());
            ((net.minecraft.world.Container)l.getBlockEntity(at)).setItem(0,new ItemStack(Items.EMERALD,6));
        }
        if(t==156){
            var source=P.offset(9,0,-8);
            var m=(FleetMachine)l.getBlockEntity(source);
            var at=source.south(2);
            var nether=l.getServer().getLevel(Level.NETHER);
            var target=new BlockPos(54,190,37);
            var mark=FlightLog.get(l).add(822,"test",nether,target);
            FlyerSelection.clear(p);FlyerSelection.select(p,at);FlyerSelection.select(p,at);
            nether.setBlockAndUpdate(target,Blocks.OBSIDIAN.defaultBlockState());
            Ship.transport(p,m,mark.id());
            check(l.getBlockState(at).is(Blocks.BARREL)&&nether.getBlockState(target).is(Blocks.OBSIDIAN),"blocked landing");
            nether.removeBlock(target,false);
            String msg=Ship.transport(p,m,mark.id());
            check(l.isEmptyBlock(at)&&nether.getBlockEntity(target) instanceof net.minecraft.world.Container c
                    &&c.getItem(0).getCount()==6,"transport "+msg);
        }
        if(t==88){
            var at=P.south(12);
            var impl=put(p,at,"area_pattern");
            put(p,at.east(4),"area_pattern");put(p,at.south(4),"area_pattern");put(p,at.offset(4,0,4),"area_pattern");
            l.setBlockAndUpdate(at.below(),block("ae2:creative_energy_cell").defaultBlockState());
            l.setBlockAndUpdate(at.offset(2,-1,2),Blocks.BLAST_FURNACE.defaultBlockState());
            var store=put(p,at.west(),"graphite_storage");
            store.vault.insertInternal(AEItemKey.of(Items.RAW_IRON),24);
            var cpu=put(p,at.west(2),"quantum_matrix");
            Structure.assemble(p,cpu);
            put(p,at.west(3),"industry_hub");
        }
        if(t==116){
            FlyTech.LOGGER.info("[industry2] farm "+farm.report+" "+farm.vault.view()+" generator "+generator.report+" hub "+hub.report+" matrix "+matrix.report);
            check(farm.active&&farm.vault.view().getLong(AEItemKey.of(Items.WHEAT))>=8,"offline FE farm");
            check(farm.vault.view().getLong(AEItemKey.of(Plant.item("mysticalagriculture:inferium_essence")))>0,"Mystical Agriculture harvest");
        }
        if(t==124){
            var g=hub.gridNode().getGrid();var inv=g.getStorageService().getInventory();
            FlyTech.LOGGER.info("[industry2] network "+inv.getAvailableStacks()+" "+refinery.report+" "+matrix.deck.cpus());
            check(hub.isOnline()&&generator.isOnline()&&refinery.isOnline(),"network online");
            check(inv.getAvailableStacks().get(AEItemKey.of(Plant.item("pure_starglass")))>0,"refined crystal returned");
            check(matrix.isOnline()&&!matrix.deck.cpus().isEmpty()&&g.getCraftingService().getCpus().stream().anyMatch(cpu->cpu.getCoProcessors()>100000),"matrix CPU");
        }
        if(t==130){
            var g=hub.gridNode().getGrid();var inv=g.getStorageService().getInventory();
            var type=Class.forName("com.glodblock.github.appflux.common.me.key.type.EnergyType");
            var k=(AEKey)Class.forName("com.glodblock.github.appflux.common.me.key.FluxKey").getMethod("of",type).invoke(null,type.getField("FE").get(null));
            long before=inv.getAvailableStacks().get(k);
            check(before>0,"generator to Applied Flux "+before);
            hub.plant.power=0;
            check(hub.plant.spend(81)&&inv.getAvailableStacks().get(k)==before-81,"consume stored FE");
            l.removeBlock(generator.getBlockPos().offset(2,2,2),false);
            l.setBlockAndUpdate(P.west(),FlyTech.MODULES.get("graphite_cable").get().defaultBlockState());
        }
        if(t==170){
            var impl=(FleetMachine)l.getBlockEntity(P.south(12));
            check(!impl.deck.getAvailablePatterns().isEmpty(),"area patterns "+impl.deck.getAvailablePatterns().size());
            var inventory=impl.gridNode().getGrid().getStorageService().getInventory();
            check(impl.gridNode().getGrid().getCraftingService().isCraftable(AEItemKey.of(Items.IRON_INGOT)),"visible processing");
            var manager=(FleetMachine)l.getBlockEntity(P.south(12).west(3));
            IndustryPanel.action(p,manager,"goal","minecraft:iron_ingot,2,4");
        }
        if(t==312){
            var manager=(FleetMachine)l.getBlockEntity(P.south(12).west(3));
            var store=(FleetMachine)l.getBlockEntity(P.south(12).west());
            var stock=store.vault.view();
            check(stock.getLong(AEItemKey.of(Items.IRON_INGOT))==4&&stock.getLong(AEItemKey.of(Items.RAW_IRON))==20,"order completion "+stock+" "+manager.report);
        }
        if(t==186){
            var id=IndustryPanel.action(p,hub,"goal","minecraft:iron_ingot,100,1000");
            var n=new CompoundTag();IndustryPanel.snapshot(hub.plant,n);
            check(n.getLong("low")==100&&n.getLong("goal")==1000,"stock threshold");
        }
        if(t==194){
            check(!generator.active,"missing anchor shutdown");
            check(farm.isOnline()&&hub.gridNode().getGrid().getStorageService().getInventory().getAvailableStacks().get(AEItemKey.of(Items.WHEAT))>0,"reconnect flush");
            p.teleportTo(l,49,161,44,134,30);
            Console.open(p,hub);
        }
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){
        var mc=Minecraft.getInstance();
        if(++age>2000){mc.stop();return;}
        if(mc.player==null||mc.level==null||mc.getSingleplayerServer()==null)return;
        int t=++ticks;
        var server=mc.getSingleplayerServer();var uid=mc.player.getUUID();
        server.execute(()->{var p=server.getPlayerList().getPlayer(uid);if(p!=null)try{test(p,t);}catch(Throwable x){FlyTech.LOGGER.error("[industry2] error "+t,x);}});
        mc.options.hideGui=true;
        if(t==112||t==209)Screenshot.grab(mc.gameDirectory,"empire"+t+".png",mc.getMainRenderTarget(),s->{});
        if(t==215)try{
            var cls=Class.forName("com.flytech.client.GuideScreen");
            var constructor=cls.getDeclaredConstructor(ItemStack.class);constructor.setAccessible(true);
            var screen=(net.minecraft.client.gui.screens.Screen)constructor.newInstance(new ItemStack(FlyTech.MODULES.get("area_farm").get()));
            mc.setScreen(screen);
            var field=cls.getDeclaredField("time");field.setAccessible(true);field.setFloat(screen,2.35f);
        }catch(Exception ex){throw new AssertionError(ex);}
        if(t==226)Screenshot.grab(mc.gameDirectory,"guide.png",mc.getMainRenderTarget(),s->{});
        if(t==240)mc.setScreen(null);
        if(t==348)mc.stop();
    }
}
