package com.flytech.logic;

import appeng.api.stacks.*;
import com.flytech.FlyTech;
import com.flytech.blockentity.FleetMachine;
import com.flytech.net.FleetPacket;
import net.minecraft.client.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

// Disposable client fixture, intentionally outside the release source set.
@EventBusSubscriber(modid="flytech",value=Dist.CLIENT)
public class IndustryCheck {
    static final BlockPos P=new BlockPos(8,159,8);
    static final int ID=937;
    static int tick,age;

    static FleetMachine pad,store;
    static FlightLog.Point dest,other;
    static Flagship ship;
    static void log(String msg){FlyTech.LOGGER.info("[industry-test] "+msg);}
    static FleetMachine remote;
    static final BlockPos Q=new BlockPos(8,154,8), SITE=P.east(6);
    static final AEItemKey diamond=AEItemKey.of(Items.DIAMOND), ore=AEItemKey.of(Items.DIAMOND_ORE);
    static final AEItemKey plank=AEItemKey.of(Items.OAK_PLANKS), table=AEItemKey.of(Items.CRAFTING_TABLE);
    static boolean veto;
    @SubscribeEvent public static void place(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent e) {
        if(veto && e.getPos().equals(SITE.above())) e.setCanceled(true);
    }
    static void run(ServerPlayer p,String cmd) { log(cmd+" "+ship.industry.action(ship,p,cmd)); }
    static void server(ServerPlayer p,int t) throws Exception {
        var l=p.serverLevel();
        var nether=l.getServer().getLevel(Level.NETHER);
        var cloud=FleetCloud.get(l);
        if(t==10) {
            p.setGameMode(GameType.CREATIVE);
            p.getAbilities().flying=true;p.onUpdateAbilities();
            p.teleportTo(l,15,165,16,138,27);
            l.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,l.getServer());l.setDayTime(14500);l.setWeatherParameters(8000,0,false,false);
            FleetData.select(l,ID,p);
            nether.setChunkForced(0,0,true);
            nether.getChunkSource().addRegionTicket(TicketType.PORTAL,new ChunkPos(Q),2,Q);
            for(var world:List.of(l,nether)) {
                var at=world==l?P:Q;
                world.setBlockAndUpdate(at,FlyTech.MODULES.get("mothership").get().defaultBlockState());
                world.setBlockAndUpdate(at.below(),BuiltInRegistries.BLOCK.get(ResourceLocation.parse("ae2:creative_energy_cell")).defaultBlockState());
                var m=(FleetMachine)world.getBlockEntity(at);m.placedBy(p);m.bind(ID);
                if(world==l)pad=m; else remote=m;
            }
            l.setBlockAndUpdate(P.east(),FlyTech.MODULES.get("graphite_storage").get().defaultBlockState());
            store=(FleetMachine)l.getBlockEntity(P.east());store.placedBy(p);store.bind(ID);
            dest=FlightLog.get(l).add(ID,"生产基地",l,SITE.above());
            other=FlightLog.get(l).add(ID,"下界平台",nether,Q.east(3).above());
            p.getInventory().setItem(0,new ItemStack(Items.DIAMOND_ORE));
            p.getInventory().setItem(1,new ItemStack(Items.OAK_PLANKS));
            p.getInventory().setItem(2,new ItemStack(Items.CRAFTING_TABLE));
            l.setBlockAndUpdate(SITE,Blocks.CHEST.defaultBlockState());
            ((net.minecraft.world.Container)l.getBlockEntity(SITE)).setItem(0,new ItemStack(Items.APPLE,7));
            var cow=net.minecraft.world.entity.EntityType.COW.create(l);
            cow.setPos(SITE.above().east(3).getCenter());cow.setNoGravity(true);cow.setNoAi(true);l.addFreshEntity(cow);
            l.setBlockAndUpdate(P.west(4),Blocks.STONE.defaultBlockState());
            FlyerSelection.clear(p); FlyerSelection.select(p,P.west(4));FlyerSelection.select(p,P.west(4));
            nether.setBlockAndUpdate(Q.east(3),Blocks.NETHER_QUARTZ_ORE.defaultBlockState());
            l.setBlockAndUpdate(P.above(4),Blocks.DIAMOND_ORE.defaultBlockState());
        }
        if(t<45)return;
        if(t==45) {
            log("ports="+pad.isOnline()+","+remote.isOnline());
            ship=new Flagship(FlyTech.FLAGSHIP.get(),l);ship.setPos(P.above(25).getCenter());
            ship.initialize(ID,p.getUUID(),FlightLog.link(pad));l.addFreshEntity(ship);
            log("ride="+p.startRiding(ship,true));ship.syncPort();
            Bridge.openPilot(p); Bridge.command(p,"tab 2");
            cloud.toggle(ID,FlightLog.link(pad));cloud.toggle(ID,FlightLog.link(store));cloud.toggle(ID,FlightLog.link(remote));
            store.vault.insertInternal(AEItemKey.of(Items.STONE),10);
            store.vault.insertInternal(AEItemKey.of(Items.OAK_LOG),20);
            store.vault.insertInternal(plank,16);
            var f=Factory.BASE.getLast();
            store.vault.insertInternal(AEItemKey.of(f.item()),1);
            log("factory="+ship.changeModule(p,f,true));
        }
        var g=ship.network(false);
        var work=ship.industry;
        if(t==126) {
            log("remote online="+remote.isOnline()+" node="+remote.gridNode().getGrid().size()+" power="+remote.gridNode().getGrid().getEnergyService().isNetworkPowered());
            var water=AEFluidKey.of(net.minecraft.world.level.material.Fluids.WATER);
            var r=remote.gridNode().getGrid().getStorageService().getInventory();
            var a=appeng.api.config.Actionable.MODULATE;
            long inserted=r.insert(water,5000,a,Automation.SOURCE);
            long shown=g.getStorageService().getInventory().getAvailableStacks().get(water);
            long taken=g.getStorageService().getInventory().extract(water,3000,a,Automation.SOURCE);
            var copy=FleetCloud.load(cloud.save(new CompoundTag(),l.registryAccess()),l.registryAccess());
            log("cloud="+inserted+"/"+shown+"/"+taken+"/"+copy.store(ID).view().getLong(water)+" isolated="+copy.store(ID+1).view().isEmpty());
            cloud.toggle(ID,FlightLog.link(remote));
            log("revoked="+r.extract(water,1000,a,Automation.SOURCE));
        }
        if(t==54) {
            work.bind(dest);run(p,"scan");run(p,"bio");
            run(p,"pick 0");run(p,"void");run(p,"laser");run(p,"pick 1");run(p,"cargo");
            run(p,"import");veto=true;run(p,"build");
            Bridge.command(p,"tab 7");
        }
        if(t==86) {
            log("rollback="+l.isEmptyBlock(SITE.above())+" stone="+Supply.count(g,AEItemKey.of(Items.STONE))+" state="+work.snapshot(ship,0));
            veto=false;run(p,"cargo");run(p,"laser");
        }
        if(t==103) {
            log("built="+l.getBlockState(SITE.above())+" stone="+Supply.count(g,AEItemKey.of(Items.STONE))+" planks="+((net.minecraft.world.Container)l.getBlockEntity(SITE)).countItem(Items.OAK_PLANKS));
            work.bind(other);run(p,"remote");
            run(p,"pick 2");run(p,"plan 6");
        }
        if(t==135) {
            log("report="+work.planner.report+" craftable="+g.getCraftingService().isCraftable(table));
            run(p,"keep 6");run(p,"remote");
            var copy=new Flagship(FlyTech.FLAGSHIP.get(),l);copy.load(ship.saveWithoutId(new CompoundTag()));
            log("persist="+copy.industry.snapshot(copy,0));
        }
        if(t==218 || t==320) {
            log("stats diamond="+Supply.count(g,diamond)+" void="+Supply.count(g,ore)+" quartz="+Supply.count(g,AEItemKey.of(Items.QUARTZ))
                 +" beef="+Supply.count(g,AEItemKey.of(Items.BEEF))+" apple="+Supply.count(g,AEItemKey.of(Items.APPLE))
                 +" table="+Supply.count(g,table)+" planner="+work.planner.status+" logs="+Supply.count(g,AEItemKey.of(Items.OAK_LOG)));
        }
        if(t==222) { Bridge.command(p,"close");p.stopRiding();p.removeAllEffects();p.teleportTo(l,9,173,46,179,7); }
        if(t>=230 && t<=320 && t%20==10) {
            for(int k=0;k<4;k++) {
                var at=new BlockPos(-3+k*7,166,27).getCenter();
                Industry.effect(l,at,at.add(0,k==0?16:7,0),new int[]{0,2,3,6}[k]);
            }
        }
        if(t==235) { run(p,"plan 100"); }
        if(t==265) log("missing="+work.planner.report);
        if(t==281)run(p,"halt");
        if(t==325) {
            // Simulate AE2 handing over two sets of ingredients to ships sharing one provider.
            var state=ship.saveWithoutId(new CompoundTag());
            state.remove("cpu"); state.remove("UUID");
            var peer=new Flagship(FlyTech.FLAGSHIP.get(),l);
            peer.load(state); peer.setUUID(UUID.randomUUID()); peer.syncPort();
            var pattern=pad.deck.getAvailablePatterns().stream().filter(q->q.getPrimaryOutput().what().equals(table)).findFirst().orElseThrow();
            var inputs=new KeyCounter(); inputs.add(plank,4);
            boolean first=pad.deck.pushPattern(pattern,new KeyCounter[]{inputs});
            boolean second=pad.deck.pushPattern(pattern,new KeyCounter[]{inputs});
            log("distribution="+first+"/"+second+" buffers="+ship.workshop.hasOutput()+"/"+peer.workshop.hasOutput());
            ship.workshop.deliver(g); peer.workshop.deliver(g); peer.disconnect();
            var staging=new Workshop();
            staging.collect(new ItemStack(Items.CLAY_BALL,17));
            var full=remote.gridNode().getGrid();
            staging.deliver(full);
            var tag=new CompoundTag(); staging.save(tag,l.registryAccess());
            var restored=new Workshop(); restored.read(tag,l.registryAccess());
            log("buffered="+restored.hasOutput());
            cloud.toggle(ID,FlightLog.link(remote));
            restored.deliver(full); restored.deliver(full);
            log("retried="+Supply.count(g,AEItemKey.of(Items.CLAY_BALL))+" pending="+restored.hasOutput());
            cloud.toggle(ID,FlightLog.link(remote));
        }
    }
    @SubscribeEvent public static void post(ClientTickEvent.Post e) {
        var mc=Minecraft.getInstance();
        if(++age>1600) { mc.stop();return; }
        if(mc.player==null||mc.level==null||mc.getSingleplayerServer()==null) return;
        int t=++tick;
        var server=mc.getSingleplayerServer(); var uid=mc.player.getUUID();
        server.execute(()->{var p=server.getPlayerList().getPlayer(uid);if(p!=null)try{server(p,t);}catch(Throwable x){FlyTech.LOGGER.error("[industry-test] error t="+t,x);}});
        if(t==143 || t==180) try {
            var f=mc.screen.getClass().getDeclaredField("section");f.setAccessible(true);f.setInt(mc.screen,t==143?1:2);
        } catch(Exception ex){log("UI error "+ex);}
        if(t==222){mc.setScreen(null);mc.options.hideGui=true;}
        if(t==81 || t==168 || t==205 || t==258 || t==298)
            Screenshot.grab(mc.gameDirectory,"industry"+t+".png",mc.getMainRenderTarget(),s->{});
        if(t==340)mc.stop();
    }
}
