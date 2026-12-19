package com.flytech.logic;

import com.flytech.*;
import com.flytech.blockentity.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import java.util.*;

final class Ship {
    private record Cell(BlockPos pos,BlockState state,CompoundTag tag) {}
    private record Order(FleetMachine core,BlockPos delta,long expires,int cost,int signature) {}
    private static final Map<ServerPlayer,Order> orders=new WeakHashMap<>();
    private static final int FLAGS=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE|Block.UPDATE_SUPPRESS_DROPS;

    static String mark(ServerPlayer p,FleetMachine core) {
        var sel=FlyerSelection.get(p);
        if (sel==null || !sel.hasB()) return "请框选包含核心的两个对角";
        var a=sel.a(); var b=sel.b();
        var lo=new BlockPos(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()));
        var hi=new BlockPos(Math.max(a.getX(),b.getX()),Math.max(a.getY(),b.getY()),Math.max(a.getZ(),b.getZ()));
        var bounds=AABB.encapsulatingFullBlocks(lo,hi);
        if (!bounds.contains(core.getBlockPos().getCenter()) || bounds.getXsize()>64 || bounds.getYsize()>64 ||
                bounds.getZsize()>64 || bounds.getXsize()*bounds.getYsize()*bounds.getZsize()>32768)
            return "核心须在船内，单边 ≤64，体积 ≤32768";
        core.options.putLong("lo",lo.subtract(core.getBlockPos()).asLong());
        core.options.putLong("hi",hi.subtract(core.getBlockPos()).asLong());
        core.setChanged(); orders.remove(p);
        return "已标记 "+lo.toShortString()+" → "+hi.toShortString();
    }
    static String command(ServerPlayer p,int id,String arg,boolean confirm) {
        var l=p.serverLevel();
        if (id==0 || !FleetData.owner(FleetData.profile(l,id),p)) return "仅编号集群所有者可驾驶";
        FleetMachine core=null;
        for (var d:Fleet.devices) if (d instanceof FleetMachine f && f.getLevel()==l && f.fleet()==id && f.kind.equals("mothership")) {
            if (core!=null) return "每个集群限一台已加载的核心";
            core=f;
        }
        if (core==null || !core.options.contains("lo") || !core.enabled() || !core.isOnline()) return "需在线核心并标记船体";
        var last=orders.remove(p);
        BlockPos delta;
        if (confirm) {
            if (last==null || last.expires<l.getGameTime() || last.core!=core) return "请重新预检";
            delta=last.delta;
        } else {
            var v=arg.split(",");
            if (v.length!=3) return "输入相对位移，例如 8,1,0";
            delta=new BlockPos(Integer.parseInt(v[0].trim()),Integer.parseInt(v[1].trim()),Integer.parseInt(v[2].trim()));
            if (delta.equals(BlockPos.ZERO) || !delta.closerThan(BlockPos.ZERO,32.01)) return "位移距离须为 1–32 格";
        }
        return move(p,core,delta,confirm?last:null);
    }
    private static boolean supported(BlockState s,BlockEntity be) {
        if (be==null) return !s.hasBlockEntity() && !(s.getBlock() instanceof PistonBaseBlock)
                && !s.is(Blocks.PISTON_HEAD) && !s.is(Blocks.MOVING_PISTON);
        if (be instanceof ChunkDestroyerBlockEntity d && (d.isRunning() || d.isPreviewing())) return false;
        if (be instanceof OwnedMachine || s.is(FlyTech.FLY_CONTROLLER.get())) return true;
        String name=BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
        return name.startsWith("minecraft:") && (be instanceof ChestBlockEntity || be instanceof BarrelBlockEntity
                || be instanceof AbstractFurnaceBlockEntity || be instanceof HopperBlockEntity || be instanceof SignBlockEntity)
                || Set.of("ae2:energy_cell","ae2:dense_energy_cell","ae2:creative_energy_cell","ae2:controller").contains(name);
    }
    private static String move(ServerPlayer p,FleetMachine core,BlockPos d,Order expected) {
        var l=p.serverLevel();
        if (LayerMover.isMoving(l)) return "等待升降完成";
        var at=core.getBlockPos();
        var lo=at.offset(BlockPos.of(core.options.getLong("lo")));
        var hi=at.offset(BlockPos.of(core.options.getLong("hi")));
        var hull=AABB.encapsulatingFullBlocks(lo,hi);
        var dest=hull.move(d);
        var grid=core.gridNode().getGrid();
        boolean hangar=false,engine=false;
        var cells=new ArrayList<Cell>();
        for (var cursor:BlockPos.betweenClosed(lo,hi)) {
            var from=cursor.immutable(); var to=from.offset(d);
            if (!l.isLoaded(from) || !l.isLoaded(to) || !l.isInWorldBounds(to) || !l.getWorldBorder().isWithinBounds(to)
                    || !Claims.allowed(l,from,p.getUUID()) || !Claims.allowed(l,to,p.getUUID())
                    || l.getServer().isUnderSpawnProtection(l,from,p) || l.getServer().isUnderSpawnProtection(l,to,p))
                return "未加载、越界或无权移动 "+to.toShortString();
            if (!hull.contains(to.getCenter()) && !l.isEmptyBlock(to) && !l.getBlockState(to).is(FlyTech.FIELD.get()))
                return "落点被挡 "+to.toShortString();
            var s=l.getBlockState(from);
            if (s.isAir() || s.is(FlyTech.FIELD.get())) continue;
            var be=l.getBlockEntity(from);
            if (!supported(s,be) || s.getDestroySpeed(l,from)<0 || !s.getFluidState().isEmpty()
                    || FlyTechConfig.protectedBlocks().contains(s.getBlock())) return "不可移动 "+from.toShortString()+" "+s.getBlock().getName().getString();
            if (s.getBlock() instanceof ChestBlock && s.getValue(ChestBlock.TYPE)!=net.minecraft.world.level.block.state.properties.ChestType.SINGLE
                    && !hull.contains(from.relative(ChestBlock.getConnectedDirection(s)).getCenter())) return "请完整框选双箱";
            if (s.getBlock() instanceof BedBlock && !hull.contains(from.relative(BedBlock.getConnectedDirection(s)).getCenter()))
                return "请完整框选床";
            if (s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF)
                    && !hull.contains((s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF)
                    ==net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER?from.above():from.below()).getCenter()))
                return "请完整框选双层方块";
            if (be instanceof OwnedMachine m && (!m.mayOperate(p) || m.fleet()!=0 && m.fleet()!=core.fleet()
                    || m.owner()!=null && !m.owner().equals(p.getUUID()) && !p.hasPermissions(2))) return "船上有其他玩家或集群设备";
            if (be instanceof FleetMachine f && f.kind.equals("hangar") && f.fleet()==core.fleet()
                    && f.isOnline() && f.gridNode().getGrid()==grid) {
                if (f.flights.stream().anyMatch(e->!e.isRemoved())) return "请先召回无人机";
                hangar=true;
            }
            if (be instanceof MeFlyerBlockEntity flyer && flyer.fleet()==core.fleet() && flyer.isAnchored()
                    && hull.contains(from.below().getCenter()) && FlyerRegistry.nodeAt(l,from.below())!=null
                    && FlyerRegistry.nodeAt(l,from.below()).getGrid()==grid) engine=true;
            if (cells.size()>=4096) return "船体实体方块上限 4096";
            cells.add(new Cell(from,s,null));
        }
        if (!hangar || !engine) return "船内需同组联网停机坪、ME 飞行器及锚点";
        var riders=new ArrayList<ServerPlayer>();
        for (var e:l.getEntitiesOfClass(LivingEntity.class,hull.minmax(dest))) {
            if (e.isSpectator()) continue;
            if (hull.intersects(e.getBoundingBox())) {
                if (!(e instanceof ServerPlayer rider) || !FleetData.allowed(l,core.fleet(),rider) || e.isPassenger()
                        || e.isVehicle() || rider.isSleeping() || !hull.contains(e.getBoundingBox().getMinPosition())
                        || !hull.contains(e.getBoundingBox().getMaxPosition())) return "乘客须获授权并完整位于船内";
                riders.add(rider);
            } else if (dest.intersects(e.getBoundingBox())) return "落点有生物";
        }
        int cost=256+cells.size()*(4+d.distManhattan(BlockPos.ZERO));
        int signature=Objects.hash(lo,hi,cells,riders.stream().map(ServerPlayer::getUUID).sorted().toList());
        if (expected==null) {
            orders.put(p,new Order(core,d,l.getGameTime()+300,cost,signature));
            return d.toShortString()+" · "+cells.size()+" 块 · "+cost+" AE · 15秒内确认";
        }
        if (cost!=expected.cost || signature!=expected.signature) return "船体或乘客改变，请重新预检";
        if (!Fleet.pay(grid,cost)) return "能量不足 "+cost+" AE";
        // Take snapshots AFTER charging the grid, including cells that paid for this jump.
        for (int i=0;i<cells.size();i++) {
            var c=cells.get(i);
            var be=l.getBlockEntity(c.pos);
            if (be!=null) cells.set(i,new Cell(c.pos,c.state,be.saveWithFullMetadata(l.registryAccess())));
        }
        for (var rider:riders) rider.closeContainer();
        try {
            clear(l,cells,BlockPos.ZERO);
            restore(l,cells,d,hull);
        } catch (RuntimeException ex) {
            FlyTech.LOGGER.error("Aborted translation, restoring source",ex);
            clear(l,cells,d); clear(l,cells,BlockPos.ZERO);
            restore(l,cells,BlockPos.ZERO,hull);
            return "迁移中止，已还原船体";
        }
        for (var rider:riders) {
            rider.teleportTo(l,rider.getX()+d.getX(),rider.getY()+d.getY(),rider.getZ()+d.getZ(),rider.getYRot(),rider.getXRot());
            rider.fallDistance=0;
        }
        Milestones.award(p,"voyage");
        Fleet.reset(l);
        Defence.ripple(l,at.offset(d).getCenter());
        return "已移动 "+cells.size()+" 块 · "+riders.size()+" 名乘客";
    }
    private static void clear(ServerLevel l,List<Cell> cells,BlockPos delta) {
        for (var c:cells) {
            var pos=c.pos.offset(delta);
            l.removeBlockEntity(pos);
            l.setBlock(pos,Blocks.AIR.defaultBlockState(),FLAGS);
            if (!l.isEmptyBlock(pos)) throw new IllegalStateException("Cannot clear "+pos);
        }
    }
    private static void restore(ServerLevel l,List<Cell> cells,BlockPos delta,AABB hull) {
        for (var c:cells) {
            var pos=c.pos.offset(delta);
            if (!l.setBlock(pos,c.state,FLAGS)) throw new IllegalStateException("Cannot place "+pos);
            if (c.tag==null) continue;
            var be=Objects.requireNonNull(l.getBlockEntity(pos));
            var tag=c.tag.copy();
            tag.putInt("x",pos.getX()); tag.putInt("y",pos.getY()); tag.putInt("z",pos.getZ());
            be.loadWithComponents(tag,l.registryAccess());
            if (be instanceof MeFlyerBlockEntity f) { f.setLayerY(pos.getY()); f.setAirborne(true); FlyerRegistry.register(f); }
            if (be instanceof StatusControllerBlockEntity s) s.setLayerHint(s.getLayerY()+delta.getY());
            if (be instanceof FleetMachine f && f.options.contains("target")) {
                var target=BlockPos.of(f.options.getLong("target"));
                if (hull.contains(target.getCenter())) f.options.putLong("target",target.offset(delta).asLong());
            }
            be.setChanged();
        }
    }
}
