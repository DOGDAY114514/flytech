package com.flytech.logic;

import appeng.api.stacks.*;
import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import com.flytech.FlyTech;
import com.flytech.blockentity.FleetMachine;
import net.minecraft.client.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import java.util.*;

// Disposable client fixture. The test tank capability is never present in a release.
@EventBusSubscriber(modid="flytech",value=Dist.CLIENT)
public class BusCheck {
    static final BlockPos P=new BlockPos(8,159,8), Q=P.offset(6,0,6), BOX=P.offset(2,0,2);
    static final String ID="flying_storage_bus";
    static int ticks,age;
    static FleetMachine main,corner,nested;
    static FluidTank tank=new FluidTank(8000);
    @EventBusSubscriber(modid="flytech",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
    public static class TestTank {
        @SubscribeEvent public static void register(RegisterCapabilitiesEvent e){
            e.registerBlock(Capabilities.FluidHandler.BLOCK,(l,p,s,b,d)->d==Direction.WEST?tank:null,Blocks.BEACON);
        }
    }
    static void check(boolean ok,String message) {
        if(!ok)throw new AssertionError(message);
        FlyTech.LOGGER.info("[bus-test] PASS "+message);
    }
    static FleetMachine put(ServerPlayer p,BlockPos at){
        var l=p.serverLevel();
        l.setBlockAndUpdate(at,FlyTech.MODULES.get(ID).get().defaultBlockState());
        var m=(FleetMachine)l.getBlockEntity(at);m.placedBy(p);return m;
    }
    static void barrel(ServerLevel l,BlockPos at,int n) {
        l.setBlockAndUpdate(at,Blocks.BARREL.defaultBlockState());
        ((Container)l.getBlockEntity(at)).setItem(0,new ItemStack(Items.DIAMOND,n));
    }
    static void pair(ServerLevel l,BlockPos at,int n){
        for(int i=0;i<2;i++){
            l.setBlock(at.east(i),Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.NORTH)
                    .setValue(ChestBlock.TYPE,i==0?ChestType.LEFT:ChestType.RIGHT),2);
            ((Container)l.getBlockEntity(at.east(i))).setItem(0,new ItemStack(Items.DIAMOND,n));
        }
    }
    static void craft(ServerLevel l,String id,Item corner,Item side,Item center){
        var stacks=List.of(corner,side,corner,side,center,side,corner,side,corner).stream().map(Item::getDefaultInstance).toList();
        var in=CraftingInput.of(3,3,stacks);
        var recipe=l.getRecipeManager().getRecipeFor(RecipeType.CRAFTING,in,l).orElseThrow();
        var out=recipe.value().assemble(in,l.registryAccess());
        check(recipe.id().toString().equals("flytech:"+id)&&out.getCount()==4,"craft "+id);
    }
    static void test(ServerPlayer p,int t){
        var l=p.serverLevel();
        var power=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("ae2:creative_energy_cell")).defaultBlockState();
        if(t==10){
            p.setGameMode(GameType.CREATIVE);p.getAbilities().flying=true;p.onUpdateAbilities();
            p.teleportTo(l,18,165,20,145,31);
            l.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,l.getServer());l.setDayTime(12800);l.setWeatherParameters(8000,0,false,false);
            main=put(p,P);put(p,P.east(6));put(p,P.south(6));corner=put(p,Q);
            l.setBlockAndUpdate(P.below(),power);
            var locked=BOX.below(2);
            barrel(l,locked,46);
            var be=l.getBlockEntity(locked);
            var data=be.saveWithoutMetadata(l.registryAccess());
            data.putString("Lock","key");
            be.loadWithComponents(data,l.registryAccess());
            barrel(l,BOX,10);barrel(l,BOX.below(64),4);barrel(l,BOX.below(65),30);
            barrel(l,P.south(2),50);barrel(l,BOX.above(),41);barrel(l,P.west(2),32);
            pair(l,BOX.south(2),7);pair(l,BOX.east(3),16);
            l.setBlockAndUpdate(BOX.east(2),Blocks.BEACON.defaultBlockState());
            craft(l,"flight_frame",Items.AIR,Items.IRON_INGOT,Items.COPPER_INGOT);
            craft(l,"me_flyer",Items.REDSTONE,FlyTech.FLIGHT_FRAME.get(),Items.COPPER_INGOT);
            craft(l,ID,com.flytech.block.StarGlass.CRYSTAL.get(),FlyTech.ME_FLYER_ITEM.get(),Items.CHEST);
            for(var id:List.of("projector","wireless_interface","portal","mothership","quantum","spatial","fabricator","stock_keeper")){
                var recipe=l.getRecipeManager().byKey(ResourceLocation.parse("flytech:"+id)).orElseThrow();
                check(recipe.value().getIngredients().stream().anyMatch(i->i.test(new ItemStack(com.flytech.block.StarGlass.CRYSTAL.get()))
                    || i.test(new ItemStack(com.flytech.block.StarGlass.GLASS.get()))),"starglass "+id);
            }
        }
        if(t<72)return;
        var service=main.gridNode().getGrid().getStorageService();
        var inv=service.getInventory();
        var key=AEItemKey.of(Items.DIAMOND);
        var water=AEFluidKey.of(Fluids.WATER);
        var source=IActionSource.ofPlayer(p);
        if(t==72){
            check(main.isOnline()&&corner.active,"one online corner "+main.report);
            long count=inv.getAvailableStacks().get(key);
            check(count==28,"bounds and double chest "+count);
            check(inv.extract(key,100,Actionable.SIMULATE,source)==28&&inv.getAvailableStacks().get(key)==28,"simulate extract");
            check(inv.insert(key,128,Actionable.SIMULATE,source)==128&&inv.getAvailableStacks().get(key)==28,"simulate insert");
            check(inv.insert(key,128,Actionable.MODULATE,source)==128&&inv.getAvailableStacks().get(key)==156,"insert across slots");
            check(inv.extract(key,156,Actionable.MODULATE,source)==156&&inv.getAvailableStacks().get(key)==0,"extract across containers");
            check(inv.insert(water,3500,Actionable.MODULATE,source)==3500&&tank.getFluidAmount()==3500,"fluid insert");
            check(inv.getAvailableStacks().get(water)==3500&&inv.extract(water,500,Actionable.MODULATE,source)==500&&tank.getFluidAmount()==3000,"fluid extract");
            barrel(l,BOX,22);
        }
        if(t==94){
            check(service.getCachedInventory().get(key)==22,"external change");
            corner.options.putBoolean("pause",true);
            check(inv.extract(key,1,Actionable.MODULATE,source)==0,"pause blocks access immediately");
            corner.options.putBoolean("pause",false);
            l.removeBlock(Q,false);
            check(inv.getAvailableStacks().get(key)==0&&((Container)l.getBlockEntity(BOX)).getItem(0).getCount()==22,"detach retains stock");
        }
        if(t==110){corner=put(p,Q);corner.bind(7);}
        if(t==136){
            check(!main.active&&inv.getAvailableStacks().get(key)==0,"different fleet");
            corner.bind(0);
        }
        if(t==166){
            check(inv.getAvailableStacks().get(key)==22,"rejoin");
            l.setBlockAndUpdate(Q.below(),power);
        }
        if(t==221){
            check(corner.isOnline()&&!main.active&&inv.getAvailableStacks().get(key)==0,"two grids conflict");
            l.removeBlock(Q.below(),false);
        }
        if(t==272){
            check(main.active&&inv.getAvailableStacks().get(key)==22,"network recovery");
            l.removeBlock(BOX,false);
            check(inv.getAvailableStacks().get(key)==0,"broken container");
            barrel(l,BOX,11);
            l.removeBlock(BOX.above(),false);
            for(int i=0;i<=6;i++)l.setBlockAndUpdate(P.offset(i,0,0).north(),FlyTech.MODULES.get("graphite_cable").get().defaultBlockState());
        }
        if(t==330){
            var b=(FleetMachine)l.getBlockEntity(P.east(6));
            check(b.isOnline()&&b.gridNode().getGrid()==main.gridNode().getGrid()&&inv.getAvailableStacks().get(key)==11,"two corners one mount");
            var at=P.offset(1,3,1);
            nested=put(p,at);put(p,at.east(4));put(p,at.south(4));put(p,at.offset(4,0,4));
            l.setBlockAndUpdate(at.below(),power);
        }
        if(t==384){
            var other=nested.gridNode().getGrid().getStorageService().getInventory();
            check(nested.active&&main.active&&other.getAvailableStacks().get(key)==11&&inv.getAvailableStacks().get(key)==0,"overlap single owner");
            l.removeBlock(nested.getBlockPos(),false);
        }
        if(t==410)check(inv.getAvailableStacks().get(key)==11,"overlap recovery");
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){
        var mc=Minecraft.getInstance();
        if(++age>1800){mc.stop();return;}
        if(mc.player==null||mc.level==null||mc.getSingleplayerServer()==null)return;
        int t=++ticks;
        var server=mc.getSingleplayerServer();var uid=mc.player.getUUID();
        server.execute(()->{var p=server.getPlayerList().getPlayer(uid);if(p!=null)try{test(p,t);}catch(Throwable x){FlyTech.LOGGER.error("[bus-test] error "+t,x);}});
        mc.options.hideGui=true;
        if(t==88||t==320)Screenshot.grab(mc.gameDirectory,"bus"+t+".png",mc.getMainRenderTarget(),s->{});
        if(t==420)try{
            var cls=Class.forName("com.flytech.client.GuideScreen");
            var constructor=cls.getDeclaredConstructor(ItemStack.class);constructor.setAccessible(true);
            var screen=(net.minecraft.client.gui.screens.Screen)constructor.newInstance(new ItemStack(FlyTech.MODULES.get(ID).get()));
            mc.setScreen(screen);
            var field=cls.getDeclaredField("time");field.setAccessible(true);field.setFloat(screen,2.07f);
        }catch(Exception ex){throw new AssertionError(ex);}
        if(t==432)Screenshot.grab(mc.gameDirectory,"guide.png",mc.getMainRenderTarget(),s->{});
        if(t==446)mc.stop();
    }
}
