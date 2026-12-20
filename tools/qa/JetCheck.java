package com.flytech.logic;

import com.flytech.FlyTech;
import com.flytech.net.FleetPacket;
import net.minecraft.client.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid="flytech",value=Dist.CLIENT)
public class JetCheck {
    static int tick,age,loot,shots;
    static Flagship ship;
    static Interceptor jet;
    static LivingEntity dragon,cow;
    static Vec3 stopped;
    static BlockPos wall,origin;
    static void log(String s) { FlyTech.LOGGER.info("[jet-test] "+s); }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void loot(net.neoforged.neoforge.event.enchanting.EnchantedEntityLootEvent e) {
        if(e.getEnchantment().is(Enchantments.LOOTING) && e.getDamageSource().is(Cannon.ROUND)) {
            loot=e.getEnchantmentLevel(); log("loot="+loot+" attacker="+e.getAttacker().getName().getString());
        }
    }
    @SubscribeEvent public static void death(net.neoforged.neoforge.event.entity.living.LivingDeathEvent e) {
        if(e.getSource().is(Cannon.ROUND)) { shots++; log("kill="+e.getEntity().getType()+" count="+shots); }
    }
    static void server(ServerPlayer p,int t) throws Exception {
        var l=p.serverLevel();
        if(t==12) {
            l.getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL,true);
            p.setGameMode(GameType.CREATIVE); p.getAbilities().flying=true; p.onUpdateAbilities();
            p.teleportTo(l,8,160,8,180,0);
            l.setDayTime(5000); l.setWeatherParameters(2000,0,false,false);
            FleetData.select(l,579,p);
            ship=new Flagship(FlyTech.FLAGSHIP.get(),l);
            ship.initialize(579,p.getUUID(),new CompoundTag());ship.moveTo(8,170,8,180,0);
            l.addFreshEntity(ship);
        }
        if(t==31) log("board="+p.startRiding(ship,true));
        if(t==55) {
            log("launch="+p.getVehicle()+" deployed="+ship.deployed(0));
            if(p.getVehicle() instanceof Interceptor f) jet=f;
        }
        if(jet==null) return;
        if(t==71) log("speed="+jet.speed()+" inertia="+jet.inertia()+" pos="+jet.position());
        if(t==87) stopped=jet.position();
        if(t==95) log("stop="+jet.position().distanceTo(stopped)+" pos="+jet.position());
        if(t==100) {
            var at=p.getEyePosition().add(p.getLookAngle().scale(23));
            cow=EntityType.COW.create(l); cow.setNoGravity(true); ((Mob)cow).setNoAi(true);
            cow.moveTo(at.x,at.y-.6,at.z,0,0); l.addFreshEntity(cow);
            wall=BlockPos.containing(p.getEyePosition().add(p.getLookAngle().scale(9)));
            l.setBlockAndUpdate(wall,Blocks.OBSIDIAN.defaultBlockState());
            Cannon.fire(l,p,jet); log("covered="+cow.isAlive());
        }
        if(t==105) l.setBlockAndUpdate(wall,Blocks.AIR.defaultBlockState());
        if(t==114) log("shot="+cow.isDeadOrDying()+" looting="+loot);
        if(t==125 && net.neoforged.fml.ModList.get().isLoaded("draconicevolution")) {
            var type=BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse("draconicevolution:draconic_guardian"));
            if(type!=null) {
                var at=p.getEyePosition().add(p.getLookAngle().scale(43));
                origin=BlockPos.containing(at).below(82);
                l.setBlockAndUpdate(origin,BuiltInRegistries.BLOCK.get(ResourceLocation.parse("draconicevolution:chaos_crystal")).defaultBlockState());
                var tile=l.getBlockEntity(origin);
                tile.getClass().getMethod("onValidPlacement").invoke(tile);
                var fight=Class.forName("com.brandon3055.draconicevolution.entity.guardian.GuardianFightManager");
                var manager=fight.getConstructor(BlockPos.class).newInstance(origin);
                fight.getMethod("setLevel",Level.class).invoke(manager,l);
                var create=fight.getDeclaredMethod("createNewGuardian");
                create.setAccessible(true);
                dragon=(LivingEntity)create.invoke(manager);
                dragon.setHealth(dragon.getMaxHealth());
                dragon.getClass().getMethod("setShieldPower",float.class).invoke(dragon,100000f);
                log("boss="+dragon.getClass()+" health="+dragon.getHealth()+" shield="+dragon.getClass().getMethod("getShieldPower").invoke(dragon));
            }
        }
        if(t==134 && dragon!=null) {
                log("one round hp="+dragon.getHealth()+" shield="+dragon.getClass().getMethod("getShieldPower").invoke(dragon)+" dying="+dragon.isDeadOrDying());
        }
        if(t==163) log("returned="+(p.getVehicle()==ship)+" slotClear="+!ship.deployed(0));
        if(t==184 && p.getVehicle() instanceof Interceptor f) log("relaunch="+f.speed()+" inertia="+f.inertia());
        if(t==185 && p.getVehicle() instanceof Interceptor f) {
            for(int i=0;i<14;i++) f.input(p,"slower","");
            log("low="+f.speed());
            for(int i=0;i<14;i++) f.input(p,"faster","");
            log("high="+f.speed());
        }
        if(t==202) log("ejected="+!p.isPassenger()+" slotClear="+!ship.deployed(0));
        if(t==215) Bridge.command(p,"lift");
        if(t==249 && p.getVehicle() instanceof Interceptor f) log("ramp="+f.position()+" rise="+(f.getY()-ship.getY()-41.3));
        if(t==256 && p.getVehicle() instanceof Interceptor f) stopped=f.position();
        if(t==264 && p.getVehicle() instanceof Interceptor f) log("coasting="+stopped.distanceTo(f.position()));
        if(t==292) log("second recovery="+(p.getVehicle()==ship));
        if(t==350 && dragon!=null) {
            var tile=l.getBlockEntity(origin);
            var flag=tile.getClass().getField("guardianDefeated").get(tile);
            var drops=l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,new net.minecraft.world.phys.AABB(origin).inflate(30),
                    i->i.getPersistentData().getBoolean("guardian_heart"));
            log("boss death complete="+dragon.isRemoved()+" unlocked="+flag.getClass().getMethod("get").invoke(flag)+" hearts="+drops.size());
        }
    }
    static void send(String s) { PacketDistributor.sendToServer(new FleetPacket.Request("air "+s)); }
    @SubscribeEvent public static void post(ClientTickEvent.Post e) {
        var mc=Minecraft.getInstance();
        if(++age>1350) {mc.stop();return;}
        if(mc.player==null || mc.getSingleplayerServer()==null) return;
        // The QA client may run in the background alongside the server test.
        // Simulate the game's focus flag for the scripted key presses only.
        if(tick>=55 && tick<273) mc.setWindowActive(true);
        int t=++tick; var server=mc.getSingleplayerServer(); var uid=mc.player.getUUID();
        server.execute(()->{var p=server.getPlayerList().getPlayer(uid);if(p!=null) try{server(p,t);}catch(Throwable x){FlyTech.LOGGER.error("[jet-test] error "+t,x);}});
        if(t==43 || t==172) send("launch");
        if(t==57) {send("coast"); send("faster"); send("faster"); mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);}
        if(t==71 || t==163 || t==184) log("client vehicle="+mc.player.getVehicle()+" active="+mc.isWindowActive());
        if(t==72) mc.options.keyUp.setDown(true);
        if(t==82) mc.options.keyUp.setDown(false);
        if(t==97) mc.options.setCameraType(CameraType.FIRST_PERSON);
        if(t==107 || t==128) mc.options.keyAttack.setDown(true);
        if(t==109 || t==129) mc.options.keyAttack.setDown(false);
        if(t==151) send("recover");
        if(t==191) send("exit");
        if(t==222) { send("launch"); mc.options.setCameraType(CameraType.THIRD_PERSON_BACK); }
        if(t==229) mc.options.keyUp.setDown(true);
        if(t==251) send("coast");
        if(t==255) mc.options.keyUp.setDown(false);
        if(t==270) send("recover");
        if(t==246 || t==79 || t==110 || t==131 || t==143)
            Screenshot.grab(mc.gameDirectory,"jet"+t+".png",mc.getMainRenderTarget(),s->{});
        if(t==365) mc.stop();
    }
}