package com.flytech.logic;

import appeng.api.AECapabilities;
import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.me.storage.ExternalStorageFacade;
import com.flytech.blockentity.FleetMachine;
import com.flytech.blockentity.OwnedMachine;
import com.flytech.mixin.ContainerLockAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.LockCode;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.neoforged.neoforge.capabilities.Capabilities;

import java.util.*;

/** The elected corner exposes a live view. No contents or capability references are saved. */
public final class FlyingStorage implements MEStorage {
    private static final int SPAN = 256;
    private static final Direction[] SIDES = {Direction.UP, Direction.DOWN, Direction.NORTH,
            Direction.SOUTH, Direction.WEST, Direction.EAST};
    private final FleetMachine port;
    private Region region;
    private static final class Seen {
        final Set<Object> items = Collections.newSetFromMap(new IdentityHashMap<>());
        final Set<Object> fluids = Collections.newSetFromMap(new IdentityHashMap<>());
    }

    private record Target(BlockPos pos, Direction items, Direction fluids) {}
    private List<Target> targets = List.of();
    private boolean busy;

    public FlyingStorage(FleetMachine port) { this.port = port; }

    private record Plane(ServerLevel level, UUID owner, int fleet, int y, String kind) {}
    private record Region(Plane plane, BlockPos min, BlockPos max, List<FleetMachine> corners) {
        int area() { return (max.getX()-min.getX()) * (max.getZ()-min.getZ()); }
        boolean inside(BlockPos p) {
            return p.getX()>min.getX() && p.getX()<max.getX() && p.getZ()>min.getZ() && p.getZ()<max.getZ()
                    && p.getY()<=plane.y && p.getY()>=plane.y-FlyerRegistry.SHIELD_DEPTH;
        }

        // This runs on every request too: a broken corner must not leave a writable ghost.
        String error() {
            if (LayerMover.isMoving(plane.level)) return "移动中";
            IGrid grid = null;
            for (var m : corners) {
                if (m.isRemoved() || m.getLevel()!=plane.level || !plane.level.isLoaded(m.getBlockPos())
                        || plane.level.getBlockEntity(m.getBlockPos())!=m || !plane.owner.equals(m.owner())
                        || m.fleet()!=plane.fleet || !m.enabled()) return "检查四角或暂停状态";
                if (!m.isOnline()) continue;
                var g = m.gridNode().getGrid();
                if (grid!=null && grid!=g) return "网络冲突 · 只接一个 ME 网络";
                grid = g;
            }
            return grid==null && !plane.kind.startsWith("area_") ? "四角已成组 · 请接入 ME 网络" : null;
        }

        private BlockEntity accessible(BlockPos pos) {
            var l = plane.level;
            if (!inside(pos) || !l.isLoaded(pos) || !Claims.allowed(l,pos,plane.owner)) return null;
            var be = l.getBlockEntity(pos);
            if (be==null || be.isRemoved() || be instanceof OwnedMachine
                    || be instanceof RandomizableContainer r && r.getLootTable()!=null
                    || be instanceof ContainerLockAccess lock && !LockCode.NO_LOCK.equals(lock.flytech$getLock())
                    || l.getCapability(AECapabilities.IN_WORLD_GRID_NODE_HOST,pos,null)!=null) return null;
            return be;
        }

        // NeoForge exposes both halves through either vanilla chest. Check both before
        // querying the wrapper, including on the tick a chest is extended past an edge.
        private boolean available(BlockPos p) {
            var be = accessible(p);
            if (be==null) return false;
            var state = be.getBlockState();
            if (state.getBlock() instanceof ChestBlock && state.hasProperty(ChestBlock.TYPE)
                    && state.getValue(ChestBlock.TYPE)!=ChestType.SINGLE) {
                var other = p.relative(ChestBlock.getConnectedDirection(state));
                return p.compareTo(other)<0 && accessible(other)!=null;
            }
            return true;
        }

        // Cache the exposed faces for ten ticks, never an inventory or its contents.
        private Target discover(BlockPos p, Seen seen) {
            if (!available(p)) return null;
            var l = plane.level;
            Direction items=null, fluids=null;
            net.neoforged.neoforge.items.IItemHandler itemHandler=null;
            net.neoforged.neoforge.fluids.capability.IFluidHandler fluidHandler=null;
            for (var side : SIDES) {
                if (l.getCapability(AECapabilities.ME_STORAGE,p,side)!=null) return null;
                if (items==null && (itemHandler=l.getCapability(Capabilities.ItemHandler.BLOCK,p,side))!=null) items=side;
                if (fluids==null && (fluidHandler=l.getCapability(Capabilities.FluidHandler.BLOCK,p,side))!=null) fluids=side;
            }
            if (items!=null && !seen.items.add(itemHandler)) items=null;
            if (fluids!=null && !seen.fluids.add(fluidHandler)) fluids=null;
            return items==null && fluids==null ? null : new Target(p,items,fluids);
        }

        private boolean visit(Target target, Seen seen, Visitor action) {
            var p=target.pos;
            if (!available(p)) return false;
            var l=plane.level;
            if (target.items!=null && l.getCapability(AECapabilities.ME_STORAGE,p,target.items)==null) {
                var h=l.getCapability(Capabilities.ItemHandler.BLOCK,p,target.items);
                if (h!=null && seen.items.add(h) && action.accept(ExternalStorageFacade.of(h))) return true;
            }
            if (target.fluids!=null && l.getCapability(AECapabilities.ME_STORAGE,p,target.fluids)==null) {
                var h=l.getCapability(Capabilities.FluidHandler.BLOCK,p,target.fluids);
                if (h!=null && seen.fluids.add(h) && action.accept(ExternalStorageFacade.of(h))) return true;
            }
            return false;
        }

        List<Target> scan(Set<BlockPos> used, Seen handlers) {
            List<Target> result = new ArrayList<>();
            var source = plane.level.getChunkSource();
            for (int x=(min.getX()+1)>>4; x<=(max.getX()-1)>>4; x++)
                for (int z=(min.getZ()+1)>>4; z<=(max.getZ()-1)>>4; z++) {
                    var chunk = source.getChunkNow(x,z);
                    if (chunk==null) continue;
                    for (var p : chunk.getBlockEntitiesPos()) {
                        if (!inside(p) || used.contains(p)) continue;
                        var target=discover(p,handlers);
                        if (target!=null) {
                            result.add(target);
                            used.add(p);
                        }
                    }
                }
            result.sort(Comparator.comparing(Target::pos));
            return result;
        }
    }

    static void refresh(List<OwnedMachine> machines) {
        Map<Plane,Map<BlockPos,FleetMachine>> planes = new HashMap<>();
        List<FleetMachine> buses = new ArrayList<>();
        for (var d : machines) {
            if (!(d instanceof FleetMachine m) || m.bus==null || m.isRemoved()
                    || !(m.getLevel() instanceof ServerLevel l) || LayerMover.isMoving(l)) continue;
            buses.add(m);
            m.bus.region=null;
            m.bus.targets=List.of();
            m.report=m.owner()==null ? "请由玩家重新放置" : "等待同高度、同编号的四角";
            if (m.owner()!=null) {
                var p=m.getBlockPos();
                planes.computeIfAbsent(new Plane(l,m.owner(),m.fleet(),p.getY(),m.kind),k->new HashMap<>()).put(p,m);
            }
        }
        List<Region> rectangles = new ArrayList<>();
        planes.forEach((plane,map) -> {
            for (var a : map.keySet()) for (var c : map.keySet()) {
                int w=c.getX()-a.getX(), d=c.getZ()-a.getZ();
                if (w<2 || d<2 || w>SPAN || d>SPAN) continue;
                var b=map.get(a.east(w));
                var e=map.get(a.south(d));
                if (b!=null && e!=null) rectangles.add(new Region(plane,a,c,List.of(map.get(a),b,map.get(c),e)));
            }
        });
        // Smaller complete frames win ties. An overlapping container has just one owner.
        rectangles.sort(Comparator.comparingInt(Region::area).thenComparing(Region::min).thenComparing(Region::max));
        Set<FleetMachine> assigned = new HashSet<>(), linked = new HashSet<>();
        Map<ServerLevel,Set<BlockPos>> used = new HashMap<>();
        var handlers = new Seen();
        for (var r : rectangles) {
            if (!Collections.disjoint(assigned,r.corners)) continue;
            assigned.addAll(r.corners);
            String error=r.error();
            if (error!=null) {
                for (var m : r.corners) m.report=error;
                continue;
            }
            linked.addAll(r.corners);
            if(r.plane.kind.startsWith("area_")){
                var primary=r.corners.stream().filter(FleetMachine::isOnline).findFirst()
                        .orElseGet(()->r.corners.stream().max(Comparator.comparingInt(a->a.plant.power)).orElseThrow());
                AreaWork.run(r.plane.level,primary,r.min,r.max,r.corners);
                for(int i=0;i<4;i++){
                    var corner=r.corners.get(i);
                    corner.report=primary.report;
                    var delta=r.corners.get((i+1)%4).getBlockPos().subtract(corner.getBlockPos());
                    corner.syncVisual(true,new int[]{delta.getX(),delta.getZ()});
                }
                continue;
            }
            var leader=r.corners.stream().filter(FleetMachine::isOnline).findFirst().orElseThrow();
            var bus=leader.bus;
            bus.targets=r.scan(used.computeIfAbsent(r.plane.level,k->new HashSet<>()),handlers);
            bus.region=r;
            leader.gridNode().getGrid().getStorageService().invalidateCache();
            for (int i=0;i<4;i++) {
                var m=r.corners.get(i);
                var delta=r.corners.get((i+1)%4).getBlockPos().subtract(m.getBlockPos());
                m.report=(m==leader ? "主端" : "联动")+" · 已接入 "+bus.targets.size()+" 个容器";
                m.syncVisual(true,new int[]{delta.getX(),delta.getZ()});
            }
        }
        for (var m : buses) if (!linked.contains(m)) {
            if(m.kind.equals("area_farm"))Resources.publish(m.plant,Set.of());
            if(m.kind.equals("area_pattern"))m.deck.factories(Set.of());
            if(m.kind.equals("area_builder")){
                m.supply.cancel();
                if(m.plant.survey!=null)m.plant.survey.disconnected(m);
            }
            m.syncVisual(false,new int[0]);
        }
    }

    private interface Visitor { boolean accept(ExternalStorageFacade storage); }

    private void visit(Visitor visitor) {
        if (busy || region==null || !port.isOnline() || region.error()!=null) return;
        busy=true;
        try {
            var seen=new Seen();
            for (var target : targets) if (region.visit(target,seen,visitor)) break;
        } finally { busy=false; }
    }

    @Override public void getAvailableStacks(KeyCounter out) {
        visit(storage -> { storage.getAvailableStacks(out); return false; });
    }
    private long transfer(AEKey key,long amount,Actionable mode,IActionSource source,boolean insert) {
        if (amount<=0) return 0;
        long[] remaining={amount};
        visit(s -> {
            if (s.getKeyType()==key.getType()) {
                remaining[0]-=insert ? s.insert(key,remaining[0],mode,source) : s.extract(key,remaining[0],mode,source);
            }
            return remaining[0]==0;
        });
        return amount-remaining[0];
    }
    @Override public long insert(AEKey key,long amount,Actionable mode,IActionSource source) {
        return transfer(key,amount,mode,source,true);
    }
    @Override public long extract(AEKey key,long amount,Actionable mode,IActionSource source) {
        return transfer(key,amount,mode,source,false);
    }
    @Override public Component getDescription() { return port.getBlockState().getBlock().getName(); }
}
