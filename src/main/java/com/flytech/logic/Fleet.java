package com.flytech.logic;

import com.flytech.FlyTech;
import com.flytech.block.FleetBlock;
import com.flytech.blockentity.*;
import appeng.api.config.*;
import appeng.api.networking.*;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.world.chunk.TicketController;
import java.util.*;

public final class Fleet {
    public static final Set<OwnedMachine> devices = new LinkedHashSet<>();
    static final List<Layer> layers = new ArrayList<>();
    private static final ResourceLocation FLIGHT = ResourceLocation.parse("flytech:shield_flight");
    private record Link(IGridNode a, IGridNode b) {}
    private static final Map<Link,IGridConnection> links = new HashMap<>();
    private record Ticket(ServerLevel level, BlockPos owner, ChunkPos pos) {
        void apply(boolean force) { TICKETS.forceChunk(level,owner,pos.x,pos.z,force,true); }
    }
    public static final TicketController TICKETS = new TicketController(ResourceLocation.parse("flytech:loader"),
            (l,h) -> List.copyOf(h.getBlockTickets().keySet()).forEach(h::removeAllTickets));
    private static final Set<Ticket> tickets = new HashSet<>();

    static final class Layer {
        ServerLevel level;
        List<MeFlyerBlockEntity> flyers;
        List<BlockPos> nodes;
        IGridNode hub;
        CompoundTag profile;
        int id,y,x,z,w,d,used,max;
        boolean formed,paid,dry;
        double cost;
        IGrid grid() { return hub == null || flyers.getFirst().isRemoved() ? null : hub.getGrid(); }
        boolean inside(double px,double py,double pz) {
            return formed && px >= x && px < x+w && pz >= z && pz < z+d && py >= y-FlyerRegistry.SHIELD_DEPTH && py < y+1;
        }
        boolean active(String key) { return paid && profile.getBoolean(key); }
    }
    static void reset(ServerLevel l) { layers.removeIf(a -> a.level == l); }
    static void publish(ServerLevel l,List<MeFlyerBlockEntity> flyers,IGridNode hub,int used,int max,boolean formed,
                        int x,int z,int right,int bottom,List<BlockPos> nodes) {
        Layer a = new Layer();
        a.level=l; a.flyers=flyers; a.hub=hub; a.used=used; a.max=max; a.formed=formed; a.nodes=nodes;
        var first=flyers.getFirst();
        a.id=first.fleet(); a.y=first.getBlockPos().getY(); a.x=x; a.z=z; a.w=right-x+1; a.d=bottom-z+1;
        a.profile=FleetData.profile(l,a.id);
        layers.add(a);
        var g=a.profile;
        int rgb=g.contains("rgb") ? g.getInt("rgb") : -1;
        int alpha=g.getBoolean("hide") ? 0 : g.contains("alpha") ? g.getInt("alpha") : 120;
        int load=max>0 ? Math.min(15,(int)Math.ceil(15*Math.sqrt((double)used/max))) : Math.min(15,used);
        var sorted=flyers.stream().sorted(Comparator.comparing(f -> f.getBlockPos())).toList();
        for (var f:sorted) f.style(rgb, alpha, g.getBoolean("pulse"), load,
                f==sorted.getFirst() ? 0 : sorted.getFirst().getBlockPos().asLong());
    }
    static Layer nearest(OwnedMachine m) {
        Layer best=null;
        double radius=Math.min(256,(m.chip("range")?128:64)+4*(m.cards.speed()-1));
        double limit=radius*radius;
        for (var a:layers) {
            if (a.level!=m.getLevel() || a.id!=m.fleet() || a.hub==null || a.flyers.getFirst().isRemoved() || LayerMover.isMoving(a.level)) continue;
            for (var f:a.flyers) {
                double dist=f.getBlockPos().distSqr(m.getBlockPos());
                if (dist<=limit && f.enabled()) { limit=dist; best=a; }
            }
        }
        return best;
    }
    public static Map<IGrid,Integer> receivers(PowerFlyerBlockEntity m, Map<IGrid,BlockPos> targets, IGrid own) {
        Map<IGrid,Integer> priorities=new HashMap<>();
        if (m.fleet()==0) return priorities;
        targets.clear();
        for (var device:devices) {
            if (!(device instanceof PowerFlyerBlockEntity other) || other==m || other.fleet()!=m.fleet()
                    || !other.enabled() || other.gridNode()==null || other.isRemoved()) continue;
            boolean local=other.getLevel()==m.getLevel();
            if (!local && !m.chip("dimension") && !m.isCrossDimension()) continue;
            var grid=other.gridNode().getGrid();
            int priority=other.options.getInt("priority");
            if (grid==null || grid==own || priority<=m.options.getInt("priority")) continue;
            priorities.merge(grid,priority,Math::max);
            targets.put(grid,local ? other.getBlockPos() : null);
        }
        return priorities;
    }
    public static boolean pay(IGrid g,double amount) {
        if (g==null || !g.getEnergyService().isNetworkPowered()) return false;
        var es=g.getEnergyService();
        return es.extractAEPower(amount,Actionable.SIMULATE,PowerMultiplier.ONE)>=amount-0.001
                && es.extractAEPower(amount,Actionable.MODULATE,PowerMultiplier.ONE)>=amount-0.001;
    }
    static void tick(MinecraftServer server,int tick) {
        FleetCloud.get(server.overworld()).reconcile();
        Defence.tick(server,tick);
        Equipment.players(server,tick);
        if (tick%10!=0) return;
        var machines=List.copyOf(devices);
        Set<Link> wanted=new HashSet<>();
        Set<Ticket> keep=new HashSet<>();
        Map<String,FleetMachine> gates=new HashMap<>();
        Set<Layer> weather=new HashSet<>();
        for (var m:machines) {
            if (m.isRemoved() || !(m.getLevel() instanceof ServerLevel l) || LayerMover.isMoving(l)) continue;
            if (m instanceof StatusControllerBlockEntity sc) {
                var points=layers.stream().filter(a -> a.level==l && a.id==m.fleet() && a.y==sc.getLayerY())
                        .flatMap(a -> a.flyers.stream()).limit(64).mapToLong(f -> f.getBlockPos().asLong()).toArray();
                sc.project(points);
            }
            if (m instanceof FleetMachine visual) {
                visual.deck.updateScores();
                boolean on=m.enabled() && visual.isOnline() && m.options.getBoolean("work");
                if (visual.bus==null && visual.plant==null) visual.syncVisual(on, on && visual.kind.equals("projector") ?
                        Supply.projection(visual) : new int[0]);
                // A plan may be on a different corner from the ME uplink. AreaWork owns its cancellation.
                if (!on && !visual.kind.equals("area_builder")) visual.supply.cancel();
            }
            if (m instanceof FleetMachine pad && (pad.kind.equals("mothership")||pad.kind.equals("star_dock")) && pad.options.contains("buildAt"))
                Airframe.complete(l,pad);
            if (!m.enabled()) {
                if (m instanceof FleetMachine disabled) disabled.report="暂停";
                continue;
            }
            if (!(m instanceof AeFlyerBlockEntity) && !m.chip("loader")) continue;
            Layer a=nearest(m);
            IGridNode n=m instanceof AeFlyerBlockEntity ae ? ae.gridNode() : a==null ? null : a.hub;
            if (n==null) continue;
            if (m.chip("loader") && n.isOnline()) {
                var pos=new ChunkPos(m.getBlockPos());
                int dx=m.options.getInt("cx"), dz=m.options.getInt("cz");
                double charge=(dx==0 && dz==0 ? 80 : 160)*(m.chip("efficiency") ? .5 : 1);
                if (pay(n.getGrid(),charge)) {
                    keep.add(new Ticket(l,m.getBlockPos(),pos));
                    keep.add(new Ticket(l,m.getBlockPos(),new ChunkPos(pos.x+dx,pos.z+dz)));
                }
            }
            if (!(m instanceof AeFlyerBlockEntity)) continue;
            FleetMachine fm=m instanceof FleetMachine f ? f : null;
            if (a!=null && n!=a.hub && (fm==null || fm.bus==null || fm.fleet()!=0) && (m.chip("wireless") || fm!=null &&
                    (((FleetBlock)m.getBlockState().getBlock()).drone || fm.kind.equals("wireless"))))
                wanted.add(new Link(n,a.hub));
            if (fm==null) continue;
            if(fm.kind.equals("dimension_core")&&fm.fleet()>0&&fm.owner()!=null&&fm.options.getBoolean("mesh")&&Structure.formed(l,fm)){
                String k="industrial:"+fm.owner()+":"+fm.fleet();
                var peer=gates.putIfAbsent(k,fm);
                if(peer!=null)wanted.add(new Link(n,peer.gridNode()));
            }
            if (fm.fleet()>0 && (fm.kind.equals("spatial") || fm.kind.equals("quantum"))) {
                int band=fm.options.getInt("band");
                var profile=FleetData.profile(l,fm.fleet());
                String network=fm.kind.equals("quantum") && band!=0 && profile.hasUUID("owner")
                        ? profile.getUUID("owner").toString() : Integer.toString(fm.fleet());
                String k=fm.kind+":"+network+":"+band+
                        (fm.kind.equals("spatial") || fm.chip("dimension") ? "" : l.dimension().location());
                var peer=gates.putIfAbsent(k,fm);
                if (peer!=null) wanted.add(new Link(n,peer.gridNode()));
            }
            if (!n.isOnline()) { fm.report="离线"; continue; }
            if (fm.report.equals("离线") || fm.report.equals("暂停")) fm.report="在线";
            if (fm.kind.equals("weather") && a!=null) weather.add(a);
            if (tick%80==0 && ((FleetBlock)m.getBlockState().getBlock()).drone)
                l.playSound(null,m.getBlockPos(),SoundEvents.BEACON_AMBIENT,SoundSource.BLOCKS,.13f,.64f);
            Automation.run(l,fm,n.getGrid());
            Supply.tick(l,fm,n.getGrid());
            if (fm.kind.equals("hangar")) Scout.dispatch(l,fm);
        }
        links.entrySet().removeIf(e -> {
            boolean alive=e.getKey().a.getConnections().contains(e.getValue());
            if (alive && wanted.contains(e.getKey())) return false;
            if (alive) e.getValue().destroy();
            return true;
        });
        for (var pair:wanted) {
            if (links.containsKey(pair) || pair.a==pair.b || pair.a.getGrid()==pair.b.getGrid()) continue;
            try { links.put(pair,GridHelper.createConnection(pair.a,pair.b)); }
            catch (IllegalStateException ex) { FlyTech.LOGGER.debug("AE link unavailable",ex); }
        }
        for (var device:machines) if(device instanceof FleetMachine m && m.plant!=null && m.bus==null
                && !m.isRemoved() && m.getLevel() instanceof ServerLevel l && !LayerMover.isMoving(l)) m.plant.update(l);
        FlyingStorage.refresh(machines);
        for (var t:tickets) if (!keep.contains(t)) t.apply(false);
        for (var t:keep) if (!tickets.contains(t)) t.apply(true);
        tickets.clear(); tickets.addAll(keep);
        for (var a:layers) if (a.formed && !LayerMover.isMoving(a.level)) base(a,weather.contains(a));
        for (var p:server.getPlayerList().getPlayers()) {
            boolean grant=Equipment.wings(p),dry=false;
            for (var a:layers) if (a.level==p.level() && a.inside(p.getX(),p.getY(),p.getZ())) {
                grant |= a.active("flight") && (FleetData.owner(a.profile,p) || FleetData.listed(a.profile,"pilots",p));
                dry |= a.dry;
            }
            if (grant && !p.isSpectator() && !p.isCreative()) {
                var attribute=p.getAttribute(net.neoforged.neoforge.common.NeoForgeMod.CREATIVE_FLIGHT);
                if (attribute!=null && !attribute.hasModifier(FLIGHT)) {
                    attribute.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(
                            FLIGHT,1,net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
                }
            } else revoke(p);
            Console.rain(p,dry);
        }
    }
    private static void base(Layer a,boolean climate) {
        var g=a.profile;
        long area=(long)a.w*a.d;
        if (a.id==0 || area>66049 || a.flyers.stream().anyMatch(f -> !f.enabled())) return;
        a.cost=1+area/128.0;
        for (String key:List.of("floor","flight","pickup","dry","exclude","shield"))
            if (g.getBoolean(key)) a.cost+=2+area/256.0;
        if (a.flyers.stream().anyMatch(f -> f.chip("efficiency"))) a.cost*=.5;
        a.paid=pay(a.grid(),a.cost*10);
        if (!a.paid) return;
        a.dry=climate && a.active("dry");
        var l=a.level;
        if (a.active("floor")) {
            int count=(int)Math.min(256,area);
            for (int i=0;i<count;i++) {
                int j=(int)((l.getGameTime()/10*count+i)%area);
                var p=new BlockPos(a.x+j%a.w,a.y-4,a.z+j/a.w);
                if (l.isLoaded(p) && l.isInWorldBounds(p) && l.isEmptyBlock(p) && l.getWorldBorder().isWithinBounds(p)
                        && Claims.allowed(l,p,g.hasUUID("owner") ? g.getUUID("owner") : null))
                    l.setBlock(p,FlyTech.FIELD.get().defaultBlockState(),3);
            }
        }
        var box=new AABB(a.x,a.y-FlyerRegistry.SHIELD_DEPTH,a.z,a.x+a.w,a.y+1,a.z+a.d);
        if (a.active("pickup")) {
            var storage=a.grid().getStorageService().getInventory();
            for (var item:l.getEntitiesOfClass(ItemEntity.class,box).stream().limit(64).toList()) {
                if (item.hasPickUpDelay() || item.getItem().isEmpty()
                        || !Claims.allowed(l,item.blockPosition(),g.hasUUID("owner") ? g.getUUID("owner") : null)) continue;
                var stack=item.getItem().copy();
                long amount=storage.insert(AEItemKey.of(stack),stack.getCount(),Actionable.MODULATE,IActionSource.empty());
                stack.shrink((int)amount);
                if (stack.isEmpty()) item.discard();
                else if (amount>0) item.setItem(stack);
            }
        }
        if (a.active("exclude")) for (var mob:l.getEntitiesOfClass(Mob.class,box)) {
            if (!blocked(a,mob) || mob.isPassenger() || mob.isVehicle()
                    || !Claims.allowed(l,mob.blockPosition(),g.hasUUID("owner") ? g.getUUID("owner") : null)) continue;
            double dx=mob.getX()-a.x,dz=mob.getZ()-a.z;
            double min=Math.min(Math.min(dx,a.w-dx),Math.min(dz,a.d-dz));
            double tx=min==dx ? a.x-1.5 : min==a.w-dx ? a.x+a.w+1.5 : mob.getX();
            double tz=min==dz ? a.z-1.5 : min==a.d-dz ? a.z+a.d+1.5 : mob.getZ();
            if (l.isLoaded(BlockPos.containing(tx,mob.getY(),tz)) &&
                    l.noCollision(mob,mob.getBoundingBox().move(tx-mob.getX(),0,tz-mob.getZ()))) {
                mob.getNavigation().stop();
                mob.teleportTo(tx,mob.getY(),tz);
            }
        }
    }
    private static boolean blocked(Layer a,Mob mob) {
        return Arrays.asList(a.profile.getString("mobs").split(",")).contains(BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString());
    }
    static boolean deny(ServerLevel l,Mob mob,double x,double y,double z) {
        boolean monster=mob.getType().getCategory()==net.minecraft.world.entity.MobCategory.MONSTER;
        for (var a:layers) if (a.level==l && a.inside(x,y,z) && (a.id==0 || a.paid)) {
            if (monster || a.active("exclude") && blocked(a,mob)) return true;
        }
        return false;
    }
    public static boolean dry(ServerLevel l,BlockPos p) {
        for (var a:layers) if (a.level==l && a.dry && a.inside(p.getX(),p.getY(),p.getZ())) return true;
        return false;
    }
    public static boolean floorAt(ServerLevel l,BlockPos p) {
        for (var a:layers) if (a.level==l && a.active("floor") && p.getY()==a.y-4 && a.inside(p.getX(),p.getY(),p.getZ())) return true;
        return false;
    }
    private static void revoke(ServerPlayer p) {
        var attribute=p.getAttribute(net.neoforged.neoforge.common.NeoForgeMod.CREATIVE_FLIGHT);
        if (attribute==null || !attribute.hasModifier(FLIGHT)) return;
        attribute.removeModifier(FLIGHT);
        if (!p.mayFly() && !p.isCreative() && !p.isSpectator()) {
            p.getAbilities().flying=false; p.onUpdateAbilities();
            p.fallDistance=0;
            p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOW_FALLING,100));
        }
    }
    public static void resetPlayer(ServerPlayer p) {
        // The client clears its weather flag when a level is unloaded.
        Console.rain(p, false);
        logout(p);
    }
    public static void logout(ServerPlayer p) { revoke(p); Console.clear(p); }
    public static void stop(MinecraftServer s) {
        s.getPlayerList().getPlayers().forEach(Fleet::logout);
        tickets.forEach(t -> t.apply(false));
        FactoryCatalog.reset();
        tickets.clear(); devices.clear(); layers.clear(); links.clear();
    }
}
