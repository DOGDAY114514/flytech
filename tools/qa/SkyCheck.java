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
public class SkyCheck {
    static final BlockPos P=new BlockPos(8,159,8);
    static final int ID=937;
    static int tick,age;
    static volatile boolean waiting;
    static int since;
    static FleetMachine pad,store;
    static FlightLog.Point dest,other;
    static Flagship ship;
    static void log(String msg){FlyTech.LOGGER.info("[sky-test] "+msg);}
    static Object field(Bridge bridge,String name) throws ReflectiveOperationException {
        var f=Bridge.class.getDeclaredField(name); f.setAccessible(true); return f.get(bridge);
    }
    static void routing(ServerPlayer p,int t) throws ReflectiveOperationException {
        var l=p.serverLevel();
        var g=ship.network(false);
        var svc=g.getCraftingService();
        var key=AEItemKey.of(BuiltInRegistries.ITEM.get(ResourceLocation.parse("ae2:charged_certus_quartz_crystal")));
        var water=AEFluidKey.of(net.minecraft.world.level.material.Fluids.WATER);
        var rules=RecipeRouting.get(l,ID);
        if(t==301) {
            rules.change(l,ID,"YIELD",null);
            log("routing dry yield="+svc.getCraftingFor(key).iterator().next().getPrimaryOutput().amount());
            store.vault.insertInternal(water,64000);
        }
        if(t==325) {
            for(String mode:List.of("YIELD","SAVE","STOCK","YIELD")) {
                rules.change(l,ID,mode,null);
                log("routing "+mode+" water="+g.getStorageService().getCachedInventory().get(water)+" first="+svc.getCraftingFor(key).iterator().next().getPrimaryOutput().amount());
            }
        }
        if(t<332 || t>361) return;
        if(t==332) { Bridge.command(p,"tab 6"); Bridge.command(p,"show 1"); return; }
        var session=(Bridge)((Map<?,?>)field(null,"sessions")).get(p.getUUID());
        var rows=(List<?>)field(session,"rows");
        int version=(int)field(session,"version");
        if(t==334) {
            int idx=rows.indexOf(key);
            log("routing products="+rows.size()+" target="+idx);
            if(idx<0) throw new AssertionError("No conflicting crystal patterns");
            var page=Bridge.class.getDeclaredField("page"); page.setAccessible(true); page.setInt(session,idx/4);
            Bridge.command(p,"routes "+field(session,"version")+" "+idx%4);
            return;
        }
        if(t<335 || !key.equals(field(session,"product"))) return;
        var pattern=(Workshop.Process)rows.getFirst();
        int i=pattern.outputs().get(key)==1?0:1;
        if(t==336) {
            Bridge.command(p,"ban "+version+" "+i);
            Bridge.command(p,"allow "+version+" "+i);
            var r=(Workshop.Process)rows.get(i);
            log("routing ban persisted="+RecipeRouting.load(l,rules.save(l)).disabled(r)+" direct="+ship.workshop.run(p,g,r,false));
        }
        if(t==340 || t==347 || t==357)
            log("routing t="+t+" patterns="+svc.getCraftingFor(key).stream().map(a->a.getPrimaryOutput().amount()).toList()+" lock="+RecipeRouting.load(l,rules.save(l)).lock(key));
        if(t==341) Bridge.command(p,"allow "+version+" "+i);
        if(t==344) Bridge.command(p,"pin "+version+" "+i);
        if(t==348) Bridge.command(p,"ban "+version+" "+i);
        if(t==350) Bridge.command(p,"unpin "+version+" "+i);
    }
    static void server(ServerPlayer p,int t) throws ReflectiveOperationException {
        if(ship!=null && ship.extra()>0 && (t==301 || t==325 || t>=332 && t<=361)) routing(p,t);
        var l=p.serverLevel();
        if(t==10) {
            p.setGameMode(GameType.CREATIVE);
            p.getAbilities().flying=true;p.onUpdateAbilities();
            p.teleportTo(l,15,165,16,138,27);
            l.setDayTime(1000);l.setWeatherParameters(8000,0,false,false);
            FleetData.select(l,ID,p);
            l.setBlockAndUpdate(P,FlyTech.MODULES.get("mothership").get().defaultBlockState());
            l.setBlockAndUpdate(P.below(),BuiltInRegistries.BLOCK.get(ResourceLocation.parse("ae2:creative_energy_cell")).defaultBlockState());
            l.setBlockAndUpdate(P.east(),FlyTech.MODULES.get("graphite_storage").get().defaultBlockState());
            pad=(FleetMachine)l.getBlockEntity(P);pad.placedBy(p);pad.bind(ID);
            store=(FleetMachine)l.getBlockEntity(P.east());store.bind(ID);

            var chart=FlightLog.get(l);
            dest=chart.add(ID,"星环基地",l,P.east(88).above(8));
            other=chart.add(ID,"下界平台",l.getServer().getLevel(Level.NETHER),new BlockPos(10,145,10));
            for(int i=0;i<64;i++) chart.add(ID,"前哨站 "+i,l,P.west(16+i));
            chart.update(ID,3,"新名字");chart.update(ID,4,null);
            var saved=FlightLog.load(chart.save(new CompoundTag(),l.registryAccess()));
            log("points="+saved.chart(ID).size()+" renamed="+saved.chart(ID).get(3L).name()+" isolated="+saved.chart(1).isEmpty());
        }
        if(t==45) {
            for(var ty:BuiltInRegistries.RECIPE_TYPE.keySet()) if(ty.toString().contains("reaction")) log("type="+ty);
            for(var h:l.getRecipeManager().getRecipes()) if(h.value().getClass().getSimpleName().contains("Reaction")) {
                log("actualType="+BuiltInRegistries.RECIPE_TYPE.getKey(h.value().getType())+" ser="+BuiltInRegistries.RECIPE_SERIALIZER.getKey(h.value().getSerializer())+" json="+net.minecraft.world.item.crafting.Recipe.CODEC.encodeStart(l.registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE),h.value()));
                break;
            }
            log("network="+pad.isOnline()+" permission="+pad.mayOperate(p));
            pad.options.put("uplink",FlightLog.link(pad));
            p.teleportTo(l,15,161,13,138,13);
            Bridge.openCore(p,pad);
        }
        if(t==65) {
            l.setBlockAndUpdate(P.above(27),Blocks.OBSIDIAN.defaultBlockState());
            log("obstructed="+Airframe.assemble(p,pad));
            l.setBlockAndUpdate(P.above(27),Blocks.AIR.defaultBlockState());
            l.setBlockAndUpdate(p.blockPosition().below(),Blocks.STONE.defaultBlockState());
            p.setGameMode(GameType.SURVIVAL);
            var edge=P.above(24+Flagship.HEIGHT-1).east(Flagship.WIDTH/2).north((Flagship.LENGTH+FactoryCatalog.get(l).extra())/2);
            l.setBlockAndUpdate(edge,Blocks.OBSIDIAN.defaultBlockState());
            log("expanded bow blocked="+Airframe.assemble(p,pad));
            l.setBlockAndUpdate(edge,Blocks.AIR.defaultBlockState());
            log("missing="+Airframe.assemble(p,pad));
            var needed=Airframe.needed(l,pad);
            log("materials="+needed);
            needed.forEach((b,n)->store.vault.insertInternal(AEItemKey.of(b.asItem()),n));
            log("assemble="+Airframe.assemble(p,pad)+" stock="+store.vault.view().size());
            p.setGameMode(GameType.CREATIVE);p.getAbilities().flying=true;p.onUpdateAbilities();
        }
        if(t==131) {
            log("launch="+pad.report+" parts="+Airframe.PARTS.size());
            if(!pad.options.hasUUID("lastShip")) return;
            ship=(Flagship)l.getEntity(pad.options.getUUID("lastShip"));
            p.teleportTo(l,15,161,13,180,22);
            Bridge.openCore(p,pad); Bridge.command(p,"board");
        }
        if(ship==null) return;
        if(t==148) {

            log("board="+(p.getVehicle()==ship));
            var g=ship.network(true);
            log("length="+(Flagship.LENGTH+ship.extra())+" modules="+ship.layout().size());
            for(var f:ship.layout()) {
                store.vault.insertInternal(AEItemKey.of(f.item()),1);
                log("install="+ship.changeModule(p,f,true));
            }
            var totals=new TreeMap<String,Integer>();
            var successes=new TreeMap<String,Integer>();
            for(var holder:l.getRecipeManager().getRecipes()) {
                var proc=Workshop.describe(l,holder);
                if(proc==null) continue;
                totals.merge(proc.type(),1,Integer::sum);
                proc.inputs().forEach(i->store.vault.insertInternal(i.choices().getFirst(),i.count()));
                String result=ship.workshop.run(p,g,proc,false);
                if(!result.contains("已回存 ME 网络")) log("FAILED "+holder.id()+" "+result);
                else successes.merge(proc.type(),1,Integer::sum);
            }
            log("process "+successes+" of "+totals);
            var nbt=ship.saveWithoutId(new CompoundTag());
            var copy=new Flagship(FlyTech.FLAGSHIP.get(),l); copy.load(nbt);
            log("reload="+(copy.energy()==ship.energy() && copy.network(false)==g && copy.fleet==ID));
            var recipe=l.getRecipeManager().getRecipes().stream().map(h->Workshop.describe(l,h)).filter(Objects::nonNull)
                    .filter(r->r.type().equals("充能") && r.outputs().keySet().stream().anyMatch(k->k.getId().getPath().equals("charged_certus_quartz_crystal"))).findFirst().orElseThrow();
            store.vault.insertInternal(recipe.inputs().getFirst().choices().getFirst(),2147483657L);
            log("bulk="+ship.workshop.run(p,g,recipe,true));
            log("charged="+store.vault.view().getLong(recipe.outputs().keySet().iterator().next()));
            store.vault.view().clear();
            store.vault.insertInternal(recipe.inputs().getFirst().choices().getFirst(),2000100);
        }
        if(t==154) {
            var g=ship.network(false);
            var recipe=l.getRecipeManager().getRecipes().stream().map(h->Workshop.describe(l,h)).filter(Objects::nonNull)
                    .filter(r->r.type().equals("充能") && r.outputs().keySet().stream().anyMatch(k->k.getId().getPath().equals("charged_certus_quartz_crystal"))).findFirst().orElseThrow();
            store.vault.insertInternal(recipe.inputs().getFirst().choices().getFirst(),2147483647L);
            log("int limit="+ship.workshop.run(p,g,recipe,true)+" count="+store.vault.view().getLong(recipe.outputs().keySet().iterator().next()));
            store.vault.view().clear();
            store.vault.insertInternal(recipe.inputs().getFirst().choices().getFirst(),2000100);
        }
        if(t==160) {
            var g=ship.network(false);
            var svc=g.getCraftingService();
            var key=AEItemKey.of(BuiltInRegistries.ITEM.get(ResourceLocation.parse("ae2:charged_certus_quartz_crystal")));
            log("native patterns="+svc.getCraftables(k->true).size()+" CPUs="+svc.getCpus().size()+" craftable="+svc.isCraftable(key));
            for(var cpu:svc.getCpus()) log("cpu="+cpu.getName()+" size="+cpu.getAvailableStorage()+" parallel="+cpu.getCoProcessors());
            ship.workshop.order(p,g,key);
        }
        if(t==190) {
            var svc=ship.network(false).getCraftingService();
            var key=AEItemKey.of(BuiltInRegistries.ITEM.get(ResourceLocation.parse("ae2:charged_certus_quartz_crystal")));
            log("CPU finished="+!ship.busy()+" output="+store.vault.view().getLong(key)+" status="+ship.workshop.status);
            for(var f:ship.layout()) if(f.title.equals("充能")) log("uninstall="+ship.changeModule(p,f,false));
        }
        if(t==208) {
            var svc=ship.network(false).getCraftingService();
            var key=AEItemKey.of(BuiltInRegistries.ITEM.get(ResourceLocation.parse("ae2:charged_certus_quartz_crystal")));
            log("charger pattern removed="+svc.getCraftingFor(key).stream().noneMatch(pattern->pattern.getPrimaryOutput().amount()==1)+" other patterns="+svc.getCraftingFor(key).size());
            ship.changeModule(p,Factory.CHARGER,true);
        }
        if(t==323) log("after travel CPUs="+ship.network(false).getCraftingService().getCpus().size());
        if(t==215 && ship.extra()>0) {
            var proc=FactoryCatalog.get(l).machines.values().stream().filter(r->r.outputs().keySet().iterator().next().getId().toString().equals("advanced_ae:quantum_alloy")).findFirst().orElseThrow();
            for(var input:proc.inputs()) store.vault.insertInternal(input.choices().getFirst(),input.count());
            ship.workshop.order(p,ship.network(false),proc.outputs().keySet().iterator().next());
        }
        if(t==234 && ship.extra()>0) {
            var alloy=AEItemKey.of(BuiltInRegistries.ITEM.get(ResourceLocation.parse("advanced_ae:quantum_alloy")));
            log("reaction order="+store.vault.view().getLong(alloy)+" status="+ship.workshop.status);
        }
        if(t==184) log("moved="+ship.position()+" riding="+(p.getVehicle()==ship)+" order="+ship.workshop.status);
        if(t==240) {
            var bad=FlightLog.get(l).add(ID,"堵塞",l,P);
            int power=ship.energy();
            log("blocked="+ship.jump(p,bad)+" unchanged="+(ship.energy()==power));
        }
        if(t==253) log("descent="+ship.getY()+" riding="+(p.getVehicle()==ship));
        if(t==272) {
            var menu=p.containerMenu;
            log("crafting="+menu.getClass()+" valid="+menu.stillValid(p));
            if(menu instanceof net.minecraft.world.inventory.CraftingMenu) {
                menu.getSlot(1).set(new ItemStack(Items.OAK_LOG));
                log("craftResult="+menu.getSlot(0).getItem());
            }
        }
        if(t==280) {
            var g=ship.network(false);
            var key=g.getCraftingService().getCraftables(k->k.getId().getPath().equals("quantum_entangled_singularity")).stream().findFirst().orElseThrow();
            var pattern=g.getCraftingService().getCraftingFor(key).iterator().next();
            for(var in:pattern.getInputs()) {
                var stack=in.getPossibleInputs()[0]; store.vault.insertInternal(stack.what(),stack.amount()*in.getMultiplier());
            }
            ship.workshop.order(p,g,key);
        }
        if(t==291) log("entangled="+store.vault.view().keySet().stream().filter(k->k.getId().getPath().equals("quantum_entangled_singularity")).mapToLong(k->store.vault.view().getLong(k)).sum()+" "+ship.workshop.status);
        if(t==292) log("local="+ship.jump(p,dest));
        if(t==324) log("local rider="+(p.getVehicle()==ship)+" pos="+ship.position()+" player="+p.position());
        if(t==365) {
            p.stopRiding(); p.teleportTo(l,10,160,11,156,12);
            appeng.api.parts.PartHelper.setPart(l,P.south(),null,p,appeng.core.definitions.AEParts.GLASS_CABLE.item(appeng.api.util.AEColor.TRANSPARENT));
            appeng.api.parts.PartHelper.setPart(l,P.south(),Direction.SOUTH,p,appeng.core.definitions.AEParts.TERMINAL.get());
        }
        if(t==382 || t==401) {
            var part=appeng.api.parts.PartHelper.getPart(appeng.core.definitions.AEParts.TERMINAL.get(),l,P.south(),Direction.SOUTH);
            var locator=appeng.menu.locator.MenuLocators.forPart(part);
            if(t==382) log("ME terminal="+appeng.menu.MenuOpener.open(appeng.menu.me.common.MEStorageMenu.TYPE,p,locator));
            else appeng.menu.me.crafting.CraftAmountMenu.open(p,locator,AEItemKey.of(BuiltInRegistries.ITEM.get(ResourceLocation.parse("ae2:charged_certus_quartz_crystal"))),(ship.extra()==0?1000000:4096));
        }
        if(t==410 && p.containerMenu instanceof appeng.menu.me.crafting.CraftAmountMenu m) m.confirm((ship.extra()==0?1000000:4096),false,false);
        if(t==422 && p.containerMenu instanceof appeng.menu.me.crafting.CraftConfirmMenu m) m.cycleSelectedCPU(false);
        if(t==438 && p.containerMenu instanceof appeng.menu.me.crafting.CraftConfirmMenu m) {
            if(m.getPlan()==null) { waiting=true; return; }
            waiting=false;
            log("confirm ready parallel="+m.getCpuCoProcessors()+" storage="+m.getCpuAvailableBytes());
            m.startJob();
        }
        if(t==455) {
            var key=AEItemKey.of(BuiltInRegistries.ITEM.get(ResourceLocation.parse("ae2:charged_certus_quartz_crystal")));
            log("remaining water="+store.vault.view().getLong(AEFluidKey.of(net.minecraft.world.level.material.Fluids.WATER)));
            log("ME confirm output="+store.vault.view().getLong(key)+" CPU busy="+ship.busy());
            p.closeContainer(); p.teleportTo(l,92,164,9,180,0);
        }
        if(t==466 && ship.extra()>0) {
            var key=AEItemKey.of(BuiltInRegistries.ITEM.get(ResourceLocation.parse("ae2:charged_certus_quartz_crystal")));
            log("routing after water consumed="+ship.network(false).getCraftingService().getCraftingFor(key).iterator().next().getPrimaryOutput().amount());
        }
        if(t==467) Bridge.command(p,"lift");
        if(t==485) log("nether="+ship.jump(p,other));
        if(t==596) log("dimension="+p.level().dimension().location()+" mounted="+(p.getVehicle() instanceof Flagship)+" pos="+p.position());
        if(t==624) log("exit="+!p.isPassenger()+" slowFall="+p.hasEffect(net.minecraft.world.effect.MobEffects.SLOW_FALLING));
    }
    @SubscribeEvent public static void post(ClientTickEvent.Post e) {
        var mc=Minecraft.getInstance();
        if(++age>1600) { mc.stop();return; }
        if(mc.player==null||mc.level==null||mc.getSingleplayerServer()==null) return;
        if(waiting && tick>=438 && tick<450 && since++<480) tick=437;
        int t=++tick;
        var server=mc.getSingleplayerServer(); var uid=mc.player.getUUID();
        server.execute(()->{ var p=server.getPlayerList().getPlayer(uid); if(p!=null) try{server(p,t);}catch(Throwable x){FlyTech.LOGGER.error("[sky-test] error t="+t,x);} });
        if(t==238 || t==255 || t==172 || t==146 || t==154 || t==62 || t==398 || t==358 || t==432 || t==352 || t==396 || t==141 || t==182 || t==204 || t==226 || t==329 || t==592)
            Screenshot.grab(mc.gameDirectory,"sky"+t+".png",mc.getMainRenderTarget(),s->{});
        if(t==102) mc.setScreen(null);
        if(t==126) mc.options.hideGui=true;
        if(t==133) mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        if(t==147) mc.options.setCameraType(CameraType.FIRST_PERSON);
        if(t==177) mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        if(t==186) mc.options.hideGui=false;
        if(t==155) { mc.options.setCameraType(CameraType.THIRD_PERSON_BACK); mc.options.keyUp.setDown(true); mc.options.keyJump.setDown(true); }
        if(t==176) { mc.options.keyUp.setDown(false); mc.options.keyJump.setDown(false); }
        if(t==187) send("panel");
        if(t==192) send("tab 3");
        if(t==210) send("tab 1");
        if(t==230) {
            mc.setScreen(null); mc.player.setXRot(10); mc.options.hideGui=true;
        }
        if(t==248) mc.player.setXRot(35);
        if(t==258) mc.options.hideGui=false;
        if(t==300) { mc.options.hideGui=true; mc.player.setXRot(18); }
        if(t==234) mc.options.keyShift.setDown(true);
        if(t==245) mc.options.keyShift.setDown(false);
        if(t==260) send("panel");
        if(t==265) send("craft");
        if(t==278) mc.player.closeContainer();
        if(t==330) send("panel");
        if(t==331) mc.options.hideGui=false;
        if(t==353 && mc.screen!=null && ship.extra()>0) {
            var window=mc.getWindow();
            org.lwjgl.glfw.GLFW.glfwSetCursorPos(window.getWindow(),window.getScreenWidth()*0.83,window.getScreenHeight()*0.81);
        }
        if(t==340 && ship.extra()==0) send("panel");
        if(t==345 && ship.extra()==0) send("tab 5");
        if(t==354 && ship.extra()==0) send("page 1");
        if(t==362) { mc.setScreen(null); mc.options.setCameraType(CameraType.FIRST_PERSON); }
        if(t==325 || t==591) log("client riding t="+t+" "+(mc.player.getVehicle() instanceof Flagship)+" pos="+mc.player.position());
        if(t==606) send("exit");
        if(t==626 && ship.extra()==0) try {
            var screenClass=Class.forName("com.flytech.client.GuideScreen");
            var constructor=screenClass.getDeclaredConstructor(ItemStack.class);
            constructor.setAccessible(true);
            var demo=(net.minecraft.client.gui.screens.Screen)constructor.newInstance(new ItemStack(FlyTech.NAV_MARKER.get()));
            mc.setScreen(demo);
            var time=screenClass.getDeclaredField("time");
            time.setAccessible(true); time.setFloat(demo,1.65f);
        } catch(ReflectiveOperationException ex) { throw new AssertionError(ex); }
        if(t==635 && ship.extra()==0) Screenshot.grab(mc.gameDirectory,"guide.png",mc.getMainRenderTarget(),s->{});
        if(t==640) mc.stop();
    }
    static void send(String cmd) { PacketDistributor.sendToServer(new FleetPacket.Request("air "+cmd)); }
}
