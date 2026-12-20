package com.flytech.logic;

import com.flytech.FlyTech;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;

import java.util.*;

/** A sortie is a temporary deployment of one of the carrier's parked aircraft. */
public final class Interceptor extends Entity {
    public record Spot(double x,double z,float scale,float angle) {}
    public static List<Spot> spots(int extra){return spots(extra,false);}
    public static List<Spot> spots(int extra,boolean expanded) {
        var slots=new ArrayList<Spot>();
        slots.add(new Spot(11,111,1,0));
        for(int i=0;i<4;i++) slots.add(new Spot(-18+i*1.9,-16*i,.85f,44));
        for(int i=0;i<3;i++) slots.add(new Spot(-24+i*1.4,64+16*i,.92f,-35));
        for(int i=0;i<3;i++) slots.add(new Spot(-17,-146-extra-15*i,.86f,24));
        if(expanded)for(int i=0;i<6;i++)slots.add(new Spot(26,-108+22*i,.86f,-48));
        return slots;
    }
    private static final EntityDataAccessor<Integer> THROTTLE=SynchedEntityData.defineId(Interceptor.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> COAST=SynchedEntityData.defineId(Interceptor.class,EntityDataSerializers.BOOLEAN);
    private static final TicketType<ChunkPos> HOME=TicketType.create("flytech:hangar",Comparator.comparingLong(ChunkPos::toLong),60);
    private Flagship carrier;
    private int slot,keys,expires,nextRound,steps;
    private Vec3 velocity=Vec3.ZERO,networkPos=Vec3.ZERO;
    private float heading,pitch;
    private boolean transfer,trigger;
    public Interceptor(EntityType<? extends Interceptor> type,Level level) {
        super(type,level);
        setNoGravity(true);
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(THROTTLE,4); b.define(COAST,true); }
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override public boolean canUsePortal(boolean passengers) { return false; }
    @Override public Vec3 getPassengerRidingPosition(Entity p) { return position().add(0,1.6,0); }
    @Override public Vec3 getDismountLocationForPassenger(LivingEntity p) {
        if(!transfer && p instanceof ServerPlayer) p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING,400));
        return position().add(0,1,0);
    }
    @Override public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(14); }
    public int throttle() { return entityData.get(THROTTLE); }
    public boolean inertia() { return entityData.get(COAST); }
    public int speed() { return throttle()*8; }
    private static void message(ServerPlayer pilot,String text) {
        pilot.displayClientMessage(Component.literal(text),true);
    }
    static void launch(ServerPlayer pilot,Flagship ship) {
        if(ship.isRemoved() || !ship.allowed(pilot) || ship.getFirstPassenger()!=pilot || !pilot.isAlive()) return;
        var world=pilot.serverLevel();
        var options=pilot.getPersistentData();
        var spots=spots(ship.extra(),ship.expanded());
        for(int i=0;i<spots.size();i++) {
            if(ship.deployed(i)) continue;
            var spot=spots.get(i);
            var pos=ship.position().add(new Vec3(spot.x(),41.3,spot.z()+ship.extra()*.5).yRot(-ship.getYRot()*Mth.DEG_TO_RAD));
            var jet=new Interceptor(FlyTech.INTERCEPTOR.get(),world);
            jet.moveTo(pos.x,pos.y,pos.z,ship.getYRot(),0);
            if(!jet.free(world,jet.getBoundingBox().inflate(0,1.5,0),pilot)
                    || !world.getEntitiesOfClass(Interceptor.class,jet.getBoundingBox().inflate(4)).isEmpty()) continue;
            jet.carrier=ship; jet.slot=i;
            if(options.contains("flytechThrottle")) jet.entityData.set(THROTTLE,Math.clamp(options.getInt("flytechThrottle"),1,10));
            jet.entityData.set(COAST,!options.getBoolean("flytechNoInertia"));
            if(!world.addFreshEntity(jet)) break;
            ship.stop();
            ship.transfer=true;
            try {
                if(!pilot.startRiding(jet,true)) { jet.discard(); break; }
            } finally { ship.transfer=false; }
            ship.setDeployed(i,true);
            jet.keepHome(world);
            pilot.connection.teleport(pos.x,pos.y+1.6,pos.z,ship.getYRot(),0);
            pilot.fallDistance=0;
            return;
        }
        message(pilot,"没有空闲或可起飞的舰载机");
    }
    private void keepHome(ServerLevel world) {
        var chunk=carrier.chunkPosition();
        world.getChunkSource().addRegionTicket(HOME,chunk,2,chunk);
    }
    @Override public void onRemovedFromLevel() {
        if(carrier!=null && carrier.deployed(slot)) carrier.setDeployed(slot,false);
        super.onRemovedFromLevel();
    }
    private void recover(ServerPlayer p) {
        if(carrier==null || carrier.isRemoved() || carrier.level()!=level() || !carrier.allowed(p)) {
            message(p,"母舰不在当前维度或无权限"); return;
        }
        if(carrier.isVehicle()) { message(p,"母舰驾驶舱有人，请稍后返航"); return; }
        var seat=carrier.getPassengerRidingPosition(p);
        if(!Claims.allowed(p.serverLevel(),net.minecraft.core.BlockPos.containing(seat),p.getUUID())) {
            message(p,"无权进入母舰所在区域"); return;
        }
        transfer=true;
        try {
            if(p.startRiding(carrier,true)) { p.fallDistance=0; discard(); }
        } finally { transfer=false; }
    }
    void input(ServerPlayer p,String command,String arg) {
        if(getFirstPassenger()!=p || !p.isAlive()) return;
        switch(command) {
            case "jet" -> {
                try { keys=Integer.parseInt(arg)&255; expires=tickCount+5; trigger|=(keys&128)!=0; } catch(NumberFormatException ignored) {}
            }
            case "faster","slower" -> {
                int n=Math.clamp(throttle()+(command.equals("faster")?1:-1),1,10);
                entityData.set(THROTTLE,n); p.getPersistentData().putInt("flytechThrottle",n);
            }
            case "coast" -> {
                entityData.set(COAST,!inertia());
                p.getPersistentData().putBoolean("flytechNoInertia",!inertia());
            }
            case "recover" -> recover(p);
            case "exit" -> { p.stopRiding(); p.fallDistance=0; }
        }
    }
    @Override public void lerpTo(double x,double y,double z,float yaw,float xRot,int n) {
        networkPos=new Vec3(x,y,z); heading=yaw; pitch=xRot;
        steps=distanceToSqr(networkPos)>144 || !inertia()?1:2;
    }
    private boolean free(ServerLevel world,AABB box,ServerPlayer pilot) {
        if(box.minY<world.getMinBuildHeight() || box.maxY>world.getMaxBuildHeight()
                || !world.getWorldBorder().isWithinBounds(box)) return false;
        for(int x=Mth.floor(box.minX)>>4;x<=Mth.floor(box.maxX)>>4;x++)
            for(int z=Mth.floor(box.minZ)>>4;z<=Mth.floor(box.maxZ)>>4;z++) {
                var pos=new ChunkPos(x,z).getMiddleBlockPosition(Mth.floor(box.minY));
                if(!world.isLoaded(pos) || !Claims.allowed(world,pos,pilot.getUUID())) return false;
            }
        return world.noCollision(this,box);
    }
    @Override public void tick() {
        super.tick(); setDeltaMovement(Vec3.ZERO);
        if(!(level() instanceof ServerLevel world)) {
            if(steps>0) {
                setPos(position().lerp(networkPos,1d/steps));
                setYRot(getYRot()+Mth.wrapDegrees(heading-getYRot())/steps);
                setXRot(getXRot()+(pitch-getXRot())/steps--);
            }
            return;
        }
        if(!(getFirstPassenger() instanceof ServerPlayer pilot) || !pilot.isAlive() || carrier==null
                || !carrier.allowed(pilot)) { ejectPassengers(); discard(); return; }
        if(!carrier.isRemoved() && carrier.level()==world && tickCount%20==0) keepHome(world);
        if(tickCount>expires) keys=0;
        pilot.fallDistance=0;
        setYRot(pilot.getYRot()); setXRot(pilot.getXRot());
        int forward=(keys&1)-((keys>>1)&1),right=((keys>>3)&1)-((keys>>2)&1),up=((keys>>4)&1)-((keys>>5)&1);
        var wish=pilot.getLookAngle().scale(forward).add(new Vec3(-right,up,0).yRot(-getYRot()*Mth.DEG_TO_RAD))
                .normalize().scale(speed()/20d*((keys&64)==0?1:1.5));
        velocity=inertia()?velocity.lerp(wish,wish.lengthSqr()==0?.15:.28):wish;
        if(velocity.lengthSqr()<.0001) velocity=Vec3.ZERO;
        if(((keys&128)!=0 || trigger) && tickCount>=nextRound) {
            nextRound=tickCount+3; Cannon.fire(world,pilot,this);
        }
        trigger=false;
        if(velocity.lengthSqr()==0) return;
        // Follow the ski jump on departure without adding momentum when the
        // throttle is released. A jet below the hull must never snap onto it.
        if(!carrier.isRemoved() && carrier.level()==world) {
            var local=position().add(velocity).subtract(carrier.position()).yRot(carrier.getYRot()*Mth.DEG_TO_RAD);
            double z=local.z-carrier.extra()*.5;
            if(getY()>=carrier.getY()+40 && Math.abs(local.x)<(z>144?22:46) && z>=-192-carrier.extra() && z<=192) {
                double floor=carrier.getY()+Flagship.deckHeight(z)+1.3;
                if(getY()+velocity.y<floor) velocity=new Vec3(velocity.x,floor-getY(),velocity.z);
            }
        }
        // Sweep the fuselage and cockpit. Even at full boost a thin wall stops the jet.
        var box=getBoundingBox().expandTowards(0,1.5,0);
        if(free(world,box.expandTowards(velocity),pilot)) setPos(position().add(velocity));
        else velocity=Vec3.ZERO;
    }
}
