package com.flytech.logic;

import appeng.api.networking.IGrid;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.util.Mth;
import net.minecraft.world.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.*;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.*;
import java.util.UUID;

/** Server authoritative flight. Clients send six direction bits, never coordinates. */
public final class Flagship extends Entity {
    private static final EntityDataAccessor<Integer> POWER=SynchedEntityData.defineId(Flagship.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<CompoundTag> FACTORIES=SynchedEntityData.defineId(Flagship.class,EntityDataSerializers.COMPOUND_TAG);
    public static final int LENGTH=385, WIDTH=103, HEIGHT=93;
    public static final int BRIDGE_X=-34, BRIDGE_Z=-26;
    public static double deckHeight(double forward) {
        double u=Math.clamp((forward-144)/48,0,1);
        return 40+5*u*u;
    }
    public static int radius(int extra) { return (int)Math.ceil(Math.hypot(WIDTH*.5,(LENGTH+extra)*.5))+5; }
    @Override public boolean shouldRenderAtSqrDistance(double distance) {
        double range=640+extra();
        return distance<range*range;
    }
    private static final EntityDataAccessor<Integer> DEPLOYED=SynchedEntityData.defineId(Flagship.class,EntityDataSerializers.INT);
    boolean transfer;
    public boolean expanded(){return entityData.get(FACTORIES).getBoolean("extraHangar");}
    public boolean satellite(){return entityData.get(FACTORIES).getBoolean("satellite");}
    public boolean deployed(int index) { return (entityData.get(DEPLOYED)&(1<<index))!=0; }
    void setDeployed(int index,boolean flying) {
        int mask=entityData.get(DEPLOYED);
        entityData.set(DEPLOYED,flying?mask|(1<<index):mask&~(1<<index));
    }
    static final int CAPACITY=65536;
    int fleet;
    UUID owner;
    CompoundTag uplink=new CompoundTag();
    final Industry industry=new Industry();
    final Workshop workshop=new Workshop();
    private int buttons,until,steps;
    private double nx,ny,nz;
    private float heading;
    private Vec3 glide=Vec3.ZERO;
    long cooldown;

    public Flagship(EntityType<? extends Flagship> type, Level level) {
        super(type,level);
        setNoGravity(true);
    }
    void initialize(int id,UUID who,CompoundTag port) {
        fleet=id; updateLayout(); owner=who; uplink=port.copy(); charge(8192);
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(DEPLOYED,0); b.define(POWER,0); b.define(FACTORIES,new CompoundTag()); }
    private FactoryCatalog catalog;
    private java.util.List<Factory> layout;
    private void updateLayout() {
        var next=FactoryCatalog.get((ServerLevel)level());
        if(next==catalog) return;
        catalog=next;
        var data=entityData.get(FACTORIES).copy();
        var list=new ListTag();
        for(var f:next.factories) {
            var tag=new CompoundTag();
            tag.putString("item",f.id); tag.putString("type",f.title); list.add(tag);
        }
        data.put("layout",list);
        entityData.set(FACTORIES,data);
        layout=next.factories;
    }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if(key.equals(FACTORIES)) layout=null;
    }
    public java.util.List<Factory> layout() {
        if(layout==null) {
            var saved=entityData.get(FACTORIES).getList("layout",10);
            layout=new java.util.ArrayList<>(Factory.BASE);
            for(int i=layout.size();i<saved.size();i++) {
                var t=saved.getCompound(i); layout.add(Factory.at(i,t.getString("type"),t.getString("item")));
            }
        }
        return layout;
    }
    public int extra() { return Factory.extra(layout().size()); }
    public boolean installed(Factory factory) { return entityData.get(FACTORIES).getBoolean(factory.id); }
    boolean supports(String type) {
        for(var f:layout()) if(f.title.equals(type) && installed(f)) return true;
        return false;
    }
    CompoundTag cpuTag;
    private DeckProvider endpoint;
    boolean busy() { return endpoint!=null && endpoint.cpu(this)!=null && endpoint.cpu(this).isBusy(); }
    void disconnect() { if(endpoint!=null) endpoint.detach(this); endpoint=null; }
    @Override public void onRemovedFromLevel() { disconnect(); workshop.cancel(); industry.planner.cancel(); super.onRemovedFromLevel(); }
    void syncPort() {
        if(!(level() instanceof ServerLevel l)) return;
        updateLayout();
        var port=FlightLog.port(l,fleet,uplink,false);
        var next=port==null?null:port.deck;
        if(next!=endpoint) { disconnect(); endpoint=next; }
        if(endpoint!=null) {
            endpoint.attach(this);
            if(tickCount%20==1 && !isVehicle())
                l.getChunkSource().addRegionTicket(FLIGHT,chunkPosition(),2,chunkPosition());
        }
        if(port!=null) workshop.deliver(port.gridNode().getGrid());
    }
    String changeModule(ServerPlayer p,Factory f,boolean add) {
        if(!manage(p) || getFirstPassenger()!=p) return "仅所有者可管理工厂";
        if(!add && (busy() || workshop.hasOutput())) return "请先等待 CPU 和回存完成";
        if(installed(f)==add) return "工厂状态已变化";
        var g=network(false);
        if(g==null) return "请先连接 ME 网络";
        var key=appeng.api.stacks.AEItemKey.of(f.item());
        var inv=g.getStorageService().getInventory();
        var source=appeng.api.networking.security.IActionSource.ofPlayer(p);
        if(add) {
            if(inv.extract(key,1,appeng.api.config.Actionable.MODULATE,source)!=1) return "ME 中缺少 "+f.id;
        } else if(inv.insert(key,1,appeng.api.config.Actionable.MODULATE,source)!=1) return "ME 已满，未拆卸";
        var data=entityData.get(FACTORIES).copy();
        if(add) data.putBoolean(f.id,true); else data.remove(f.id);
        entityData.set(FACTORIES,data); syncPort();
        return f.title+(add?"工厂上线 · 样板已载入":"工厂已回存 ME");
    }
    public int energy() { return entityData.get(POWER); }
    void charge(int n) { entityData.set(POWER,Math.clamp(n,0,CAPACITY)); }
    @Override protected void addAdditionalSaveData(CompoundTag t) {
        t.put("factories",entityData.get(FACTORIES).copy());
        t.putInt("fleet",fleet); t.putInt("energy",energy()); t.put("uplink",uplink.copy());
        if(owner!=null)t.putUUID("captain",owner);
        t.putLong("cooldown",cooldown);
        industry.save(t,registryAccess());
        workshop.save(t,registryAccess());
        if(endpoint!=null && endpoint.cpu(this)!=null) {
            var cpu=new CompoundTag(); endpoint.cpu(this).writeToNBT(cpu,registryAccess()); t.put("cpu",cpu);
        } else if(cpuTag!=null) t.put("cpu",cpuTag.copy());
    }
    @Override protected void readAdditionalSaveData(CompoundTag t) {
        entityData.set(FACTORIES,t.getCompound("factories").copy());
        if(level() instanceof ServerLevel) updateLayout();
        fleet=t.getInt("fleet"); charge(t.getInt("energy")); uplink=t.getCompound("uplink").copy();
        if(t.hasUUID("captain"))owner=t.getUUID("captain");
        cooldown=t.getLong("cooldown");
        cpuTag=t.contains("cpu")?t.getCompound("cpu").copy():null;
        industry.read(t,registryAccess());
        workshop.read(t,registryAccess());
    }
    @Override public boolean isPickable() { return isAlive(); }
    @Override public boolean isPushable() { return false; }
    @Override public boolean canUsePortal(boolean passengers) { return false; }
    @Override protected boolean canAddPassenger(Entity passenger) { return passenger instanceof Player && !isVehicle(); }
    @Override public Vec3 getPassengerRidingPosition(Entity p) { return position().add(new Vec3(BRIDGE_X,59,BRIDGE_Z+4.1+extra()*.5).yRot(-getYRot()*Mth.DEG_TO_RAD)); }
    @Override public Vec3 getDismountLocationForPassenger(LivingEntity p) {
        if(!transfer && p instanceof ServerPlayer) p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING,400));
        return position().add(0,2,0);
    }
    boolean inLiftRange(ServerPlayer p) {
        var local=p.position().subtract(position()).yRot(getYRot()*Mth.DEG_TO_RAD);
        return Math.abs(local.x)<WIDTH*.5+3 && Math.abs(local.z)<(LENGTH+extra())*.5+3 && local.y>=-80 && local.y<HEIGHT
                && Claims.allowed(p.serverLevel(),p.blockPosition(),p.getUUID());
    }
    boolean allowed(ServerPlayer p) {
        var profile=FleetData.profile(p.serverLevel(),fleet);
        return !p.isSpectator() && fleet>0 && (FleetData.owner(profile,p)||FleetData.listed(profile,"pilots",p));
    }
    boolean manage(ServerPlayer p) { return fleet>0 && FleetData.owner(FleetData.profile(p.serverLevel(),fleet),p); }
    @Override public InteractionResult interact(Player p, InteractionHand hand) {
        if (p instanceof ServerPlayer sp) {
            if(!allowed(sp) || isVehicle() || !p.startRiding(this)) {
                p.displayClientMessage(Component.literal("驾驶舱已占用或未获飞行授权"),true);
                return InteractionResult.FAIL;
            }
            p.displayClientMessage(Component.literal("WASD 飞行 · 空格升 · 潜行降 · V 舰桥 · X 离舰"),true);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }
    void controls(int bits) { buttons=bits&127; until=tickCount+6; }
    void stop() { buttons=0; glide=Vec3.ZERO; }
    IGrid network(boolean keep) { return FlightLog.network((ServerLevel)level(),fleet,uplink,keep); }
    // The entity's interaction box is the boarding lift. The whole hull is checked separately
    // so vanilla fluid, fire and pickup scans never iterate a quarter million blocks per tick.
    private static final TicketType<ChunkPos> FLIGHT=TicketType.create("flytech:flight",java.util.Comparator.comparingLong(ChunkPos::toLong),60);
    static AABB bounds(BlockPos p,int extra) {
        int w=WIDTH/2,d=(LENGTH+extra)/2;
        return new AABB(p.getX()-w,p.getY(),p.getZ()-d,p.getX()+w+1,p.getY()+HEIGHT,p.getZ()+d+1);
    }
    AABB extent(float yaw) {
        double angle=Math.toRadians(yaw), c=Math.abs(Math.cos(angle)), s=Math.abs(Math.sin(angle));
        double half=(LENGTH+extra())*.5;
        double x=WIDTH*.5*c+half*s, z=WIDTH*.5*s+half*c;
        return new AABB(getX()-x,getY(),getZ()-z,getX()+x,getY()+HEIGHT-.5,getZ()+z);
    }
    @Override public AABB getBoundingBoxForCulling() { return extent(getYRot()).inflate(3); }
    static boolean occupied(ServerLevel l,AABB box,Flagship self) {
        return !l.getEntitiesOfClass(Flagship.class,box.inflate(radius(FactoryCatalog.get(l).extra()),HEIGHT,radius(FactoryCatalog.get(l).extra())),
                e->e!=self && e.extent(e.getYRot()).intersects(box)).isEmpty();
    }
    // Only request full (non-ticking) chunks along the actual footprint. A square
    // ticking ticket large enough to cover the bow would wake a thousand chunks.
    private static void requestArea(ServerLevel l,AABB box) {
        for(int x=Mth.floor(box.minX)>>4;x<=Mth.floor(box.maxX)>>4;x++)
            for(int z=Mth.floor(box.minZ)>>4;z<=Mth.floor(box.maxZ)>>4;z++) {
                var target=new ChunkPos(x,z);
                l.getChunkSource().addRegionTicket(FLIGHT,target,0,target);
            }
    }
    boolean clear(ServerLevel l,AABB box,boolean arrival) {
        if(!spaceFree(l,box,owner,arrival,null) || occupied(l,box,this)) return false;
        return !arrival || l.getEntitiesOfClass(LivingEntity.class,box,e->!e.isSpectator() && !hasPassenger(e)).isEmpty();
    }
    // During assembly, allow only the exact blocks of the original launch frame.
    static boolean spaceFree(ServerLevel l,AABB box,UUID owner,boolean arrival,BlockPos frame) {
        var a=BlockPos.containing(box.minX,box.minY,box.minZ);
        var b=BlockPos.containing(box.maxX-.001,box.maxY-.001,box.maxZ-.001);
        if(!l.isInWorldBounds(a)||!l.isInWorldBounds(b)||!l.getWorldBorder().isWithinBounds(a)
                || !l.getWorldBorder().isWithinBounds(b)) return false;
        if(arrival && frame==null) requestArea(l,box);
        for(int x=a.getX()>>4;x<=b.getX()>>4;x++)for(int z=a.getZ()>>4;z<=b.getZ()>>4;z++) {
            int x0=Math.max(x<<4,a.getX()),z0=Math.max(z<<4,a.getZ());
            var at=new BlockPos(x0,a.getY(),z0);
            if(!Claims.allowed(l,at,owner)) return false;
            if(!arrival && !l.isLoaded(at)) {
                requestArea(l,box.inflate(5,0,5));
                return false;
            }
            var chunk=l.getChunkAt(at);
            for(int y=a.getY()>>4;y<=b.getY()>>4;y++) {
                var section=chunk.getSection(l.getSectionIndexFromSectionY(y));
                if(section.hasOnlyAir()) continue;
                int top=Math.min(b.getY(),(y<<4)+15), east=Math.min(b.getX(),(x<<4)+15), south=Math.min(b.getZ(),(z<<4)+15);
                for(int yy=Math.max(a.getY(),y<<4);yy<=top;yy++) for(int zz=z0;zz<=south;zz++)
                    for(int xx=x0;xx<=east;xx++)
                        {
                            var state=section.getBlockState(xx&15,yy&15,zz&15);
                            if(state.isAir()) continue;
                            if(frame==null || Airframe.PARTS.get(new BlockPos(xx-frame.getX(),yy-frame.getY(),zz-frame.getZ()))!=state.getBlock())
                                return false;
                        }
            }
        }
        return true;
    }
    String jump(ServerPlayer p,FlightLog.Point point) {
        if(!allowed(p) || getFirstPassenger()!=p) return "请在驾驶舱操作";
        return travel(p,point,true);
    }
    String travel(ServerPlayer p,FlightLog.Point point,boolean piloted){
        if(!piloted&&(isVehicle()||!java.util.Objects.equals(p.getUUID(),owner)||!manage(p)||p.level()!=level()))return "只能调动本维度无人驾驶的自有舰船";
        if (level().getGameTime()<cooldown) return "跃迁引擎冷却中";
        if (energy()<4096) return "跃迁需要 4096 AE";
        if(busy() || workshop.hasOutput()) return "请先等待 CPU 和回存完成";
        var out=point.level(p.serverLevel());
        if (out==null) return "航点维度不可用";
        cooldown=level().getGameTime()+40;
        if(!clear(out,bounds(point.pos(),extra()),true)) return "航点被挡、越界或无权限";
        var destination=point.pos().getCenter().add(0,-.15,0);
        stop(); workshop.cancel();
        phase(p.serverLevel(),this);
        Defence.ripple(p.serverLevel(),position());
        var moved=changeDimension(new DimensionTransition(out,destination,Vec3.ZERO,180,0,DimensionTransition.DO_NOTHING));
        if (!(moved instanceof Flagship ship)) return "维度阻止传送";
        ship.charge(ship.energy()-4096);
        ship.cooldown=out.getGameTime()+100;
        ship.stop();
        if(piloted){
            if (p.level()==out && p.getVehicle()!=ship) p.startRiding(ship,true);
            if(p.getVehicle()==ship)ship.positionRider(p);
            p.fallDistance=0;
        }else ship.getPersistentData().remove("ftEscort");
        phase(out,ship);
        Defence.ripple(out,destination);
        return "已抵达 "+point.name();
    }
    private static void phase(ServerLevel level,Flagship ship){
        double size=(LENGTH+ship.extra())*.47;
        for(int i=0;i<=20;i++){
            var v=new Vec3(0,36,size*(i/10d-1)).yRot(-ship.getYRot()*Mth.DEG_TO_RAD).add(ship.position());
            level.sendParticles(ParticleTypes.REVERSE_PORTAL,v.x,v.y,v.z,36,13,8,13,.9);
            level.sendParticles(ParticleTypes.END_ROD,v.x,v.y,v.z,18,15,10,15,.22);
        }
    }
    @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int n) {
        nx=x; ny=y; nz=z; heading=yaw; steps=3;
        if(distanceToSqr(x,y,z)>64) steps=1;
    }
    @Override public void tick() {
        super.tick(); setDeltaMovement(Vec3.ZERO);
        if(!(level() instanceof ServerLevel l)) {
            if (steps>0) {
                setPos(getX()+(nx-getX())/steps,getY()+(ny-getY())/steps,getZ()+(nz-getZ())/steps);
                setYRot(getYRot()+Mth.wrapDegrees(heading-getYRot())/steps--);
            }
            if(position().distanceToSqr(xo,yo,zo)>.001)for(int side:new int[]{-1,1})for(int j=0;j<5;j++){
                var trail=new Vec3(18*side,5+j*.4,-161-extra()*.5-3*j).yRot(-getYRot()*Mth.DEG_TO_RAD).add(position());
                level().addParticle(j%2==0?ParticleTypes.SOUL_FIRE_FLAME:ParticleTypes.PORTAL,trail.x,trail.y,trail.z,
                    (xo-getX())*.85,-.15,(zo-getZ())*.85);
            }
            if(tickCount%4==0) {
                for(int s:new int[]{1,-1}) {
                    var v=new Vec3(s*21,19,-191-extra()*.5).yRot(-getYRot()*Mth.DEG_TO_RAD).add(position());
                    level().addParticle(ParticleTypes.END_ROD,v.x,v.y,v.z,0,-.09,0);
                }
            }
            return;
        }
        if(tickCount%20==1 || workshop.hasOutput()) syncPort();
        industry.tick(this,l);FleetOps.ship(this,l);
        if(tickCount%20==0){
            boolean hangar=(ShipSystems.linked(this,"ship_hangar")||ShipSystems.linked(this,"star_dock")),orbit=ShipSystems.linked(this,"ship_satellite");
            if(hangar!=expanded()||orbit!=satellite()){
                var info=entityData.get(FACTORIES).copy();
                info.putBoolean("extraHangar",hangar);info.putBoolean("satellite",orbit);
                entityData.set(FACTORIES,info);
            }
        }
        if (!(getFirstPassenger() instanceof ServerPlayer pilot) || !allowed(pilot)) {
            if (isVehicle()) ejectPassengers();
            stop(); workshop.cancel(); return;
        }
        if (tickCount%10==0 || workshop.pending()) {
            var g=network(tickCount%80==0 || tickCount==1);
            workshop.tick(this,pilot,g);
            if (tickCount%10==0 && energy()<CAPACITY) {
                int inc=Math.min(512,CAPACITY-energy());
                if(Fleet.pay(g,inc)) charge(energy()+inc);
            }
        }
        if(tickCount>until) buttons=0;
        pilot.fallDistance=0;
        if(tickCount%20==0) requestArea(l,extent(getYRot()).inflate(12,0,12));
        float nextYaw=getYRot()+Mth.clamp(Mth.wrapDegrees(pilot.getYRot()-getYRot()),-2.5f,2.5f);
        if(nextYaw!=getYRot() && clear(l,extent(getYRot()).minmax(extent(nextYaw)).inflate(.02,0,.02),false))
            setYRot(nextYaw);
        int forward=(buttons&1)-((buttons>>1)&1), right=((buttons>>3)&1)-((buttons>>2)&1);
        int vertical=((buttons>>4)&1)-((buttons>>5)&1);
        Vec3 intent=new Vec3(-right,vertical,forward).normalize().yRot(-pilot.getYRot()*Mth.DEG_TO_RAD);
        boolean boost=(buttons&64)!=0;
        glide=glide.lerp(intent.scale(boost?1.55:1.02),buttons==0?.48:.24);
        if(glide.lengthSqr()<.0004 || energy()<5) { glide=Vec3.ZERO; return; }
        var current=extent(getYRot());
        Vec3 actual=Vec3.ZERO;
        for(var offset:new Vec3[]{new Vec3(0,glide.y,0),new Vec3(glide.x,0,0),new Vec3(0,0,glide.z)}) {
            if(offset.lengthSqr()>.000001 && clear(l,current.move(actual).expandTowards(offset).deflate(.001),false))
                actual=actual.add(offset);
        }
        if(actual.lengthSqr()>0) {
            setPos(position().add(actual));
            charge(energy()-(boost?5:3));
        }
    }
}
