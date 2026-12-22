package com.flytech.logic;

import com.flytech.*;
import com.flytech.api.ship.*;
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
    private record Cell(BlockPos pos, BlockState state, BlockEntity source, ShipAdapter adapter, ShipMove move) {}
    private record Snapshot(Cell cell, CompoundTag original, CompoundTag destination) {}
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
    private static boolean builtIn(BlockState s,BlockEntity be) {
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
        int limit=FlyTechConfig.SHIP_MAX_BLOCKS.get();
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
            // These restrictions are independent of any addon capability.
            if (s.hasBlockEntity() && be==null || s.getBlock() instanceof PistonBaseBlock
                    || s.is(Blocks.PISTON_HEAD) || s.is(Blocks.MOVING_PISTON)
                    || be instanceof ChunkDestroyerBlockEntity destroyer && (destroyer.isRunning() || destroyer.isPreviewing())
                    || s.getDestroySpeed(l,from)<0 || !s.getFluidState().isEmpty()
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
            if (cells.size()>=limit) return "船体实体方块上限 "+limit;
            ShipAdapter adapter=null;
            ShipMove context=null;
            if (be!=null) {
                var blockId=BuiltInRegistries.BLOCK.getKey(s.getBlock());
                try {
                    adapter=ShipMovement.ADAPTER.getCapability(l,from,s,be,null);
                    if (adapter==null && !builtIn(s,be))
                        return "未适配 "+blockId+" "+from.toShortString();
                    if (adapter!=null) {
                        context=new ShipMove(l,p,core.fleet(),from,to,lo,hi,expected==null);
                        var reason=adapter.check(context,be);
                        if (reason.isPresent()) return from.toShortString()+" "+reason.get().getString(120);
                    }
                } catch (RuntimeException | LinkageError ex) {
                    FlyTech.LOGGER.error("Ship adapter check failed for {} at {}",blockId,from,ex);
                    return "适配器检查失败 "+blockId+" "+from.toShortString();
                }
            }
            cells.add(new Cell(from,s,be,adapter,context));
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
        int signature=Objects.hash(lo,hi,riders.stream().map(ServerPlayer::getUUID).sorted().toList());
        for (var cell:cells) signature=31*signature+Objects.hash(cell.pos,cell.state,
                cell.source==null ? null : cell.source.getType(),cell.adapter!=null);
        if (expected==null) {
            orders.put(p,new Order(core,d,l.getGameTime()+300,cost,signature));
            return d.toShortString()+" · "+cells.size()+" 块 · "+cost+" AE · 15秒内确认";
        }
        if (cost!=expected.cost || signature!=expected.signature) return "船体或乘客改变，请重新预检";
        if (!Fleet.pay(grid,cost)) return "能量不足 "+cost+" AE";
        // Snapshot after charging, including energy cells that paid for the jump.
        // No removal until every adapter has prepared its own private copy.
        var snapshots=new ArrayList<Snapshot>(cells.size());
        for (var c:cells) {
            try {
                if (c.source!=l.getBlockEntity(c.pos) || c.state!=l.getBlockState(c.pos))
                    return "船体已改变，请重新预检";
                var original=c.source==null ? null : c.source.saveWithFullMetadata(l.registryAccess());
                var destination=original;
                if (c.adapter!=null && c.adapter!=ShipAdapter.STANDARD) {
                    destination=original.copy();
                    c.adapter.prepare(c.move,destination);
                    destination.putString("id",original.getString("id"));
                }
                snapshots.add(new Snapshot(c,original,destination));
            } catch (RuntimeException | LinkageError ex) {
                FlyTech.LOGGER.error("Ship snapshot failed for {} at {}",c.state,c.pos,ex);
                return "机器数据准备失败，船体未拆除 "+c.pos.toShortString();
            }
        }
        for (var rider:riders) rider.closeContainer();
        try {
            clear(l,cells,BlockPos.ZERO);
            restore(l,snapshots,d,hull,false);
        } catch (RuntimeException | LinkageError ex) {
            FlyTech.LOGGER.error("Aborted translation, restoring source",ex);
            try {
                clear(l,cells,d); clear(l,cells,BlockPos.ZERO);
                boolean connected=restore(l,snapshots,BlockPos.ZERO,hull,true);
                Fleet.reset(l);
                return connected ? "迁移中止，已还原船体" : "已还原船体，部分机器重连失败，请检查日志";
            } catch (RuntimeException | LinkageError recovery) {
                FlyTech.LOGGER.error("Could not restore ship at {} after failed translation",at,recovery);
                return "船体还原异常，请停止操作并检查日志和备份";
            }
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
    static String transport(ServerPlayer p,FleetMachine m,long id){
        var l=p.serverLevel();
        var selection=FlyerSelection.get(p);
        if(!p.mayBuild()||!m.enabled()||!ShipSystems.docked(l,m)||!FleetData.owner(FleetData.profile(l,m.fleet()),p))return "需同组核心与所有者";
        if(selection==null||!selection.hasB())return "请框选待传送机器";
        var point=FlightLog.get(l).chart(m.fleet()).get(id);
        if(point==null)return "请输入航点编号";
        var out=point.level(l);if(out==null)return "目标维度不可用";
        var box=AABB.encapsulatingFullBlocks(selection.a(),selection.b());
        if(box.getXsize()*box.getYsize()*box.getZsize()>4096)return "最大体积 4096 格";
        var delta=point.pos().subtract(BlockPos.containing(box.minX,box.minY,box.minZ));
        if(out==l&&box.intersects(box.move(delta)))return "目标不能重叠";
        if(!out.getEntitiesOfClass(LivingEntity.class,box.move(delta)).isEmpty())return "目标有人或生物";
        var cells=new ArrayList<Cell>();var snapshots=new ArrayList<Snapshot>();
        for(var q:BlockPos.betweenClosed(selection.a(),selection.b())){
            var pos=q.immutable();var to=pos.offset(delta);
            if(!AreaWork.available(l,pos,m)||!AreaWork.available(out,to,m)||!Claims.allowed(l,pos,p.getUUID())
                    ||!Claims.allowed(out,to,p.getUUID())||!l.mayInteract(p,pos)||!out.mayInteract(p,to)
                    ||!out.isEmptyBlock(to))return "区块未加载、无权限或落点受阻";
            var s=l.getBlockState(pos);if(s.isAir())continue;
            var be=l.getBlockEntity(pos);
            if(pos.equals(m.getBlockPos())||s.getDestroySpeed(l,pos)<0||FlyTechConfig.protectedBlocks().contains(s.getBlock())
                    ||!(Automation.simple(l,pos,s)||be instanceof BarrelBlockEntity||be instanceof AbstractFurnaceBlockEntity
                        ||be instanceof FleetMachine f&&f.mayOperate(p)&&!f.deck.working()&&f.flights.isEmpty()
                        &&!f.kind.equals("mothership")&&!f.kind.equals("quantum_matrix")&&!f.options.contains("buildAt")&&!(f.kind.equals("terraformer")&&f.options.getBoolean("work"))))return "暂不支持 "+pos.toShortString();
            cells.add(new Cell(pos,s,be,null,null));
        }
        if(cells.isEmpty()||!m.plant.spend(4096+256*cells.size()))return "没有可移动方块或电力不足";
        for(var c:cells){
            var data=c.source==null?null:c.source.saveWithFullMetadata(l.registryAccess());
            snapshots.add(new Snapshot(c,data,data));
        }
        try{
            clear(l,cells,BlockPos.ZERO);restore(out,snapshots,delta,box,false);
        }catch(RuntimeException ex){
            clear(out,cells,delta);clear(l,cells,BlockPos.ZERO);restore(l,snapshots,BlockPos.ZERO,box,true);
            return "失败，已还原";
        }
        Defence.ripple(l,box.getCenter());Defence.ripple(out,box.getCenter().add(delta.getCenter()));
        return "已传送 "+cells.size()+" 格至 "+point.name();
    }
    private static void clear(ServerLevel l,List<Cell> cells,BlockPos delta) {
        for (var c:cells) {
            var pos=c.pos.offset(delta);
            l.removeBlockEntity(pos);
            l.setBlock(pos,Blocks.AIR.defaultBlockState(),FLAGS);
            if (!l.isEmptyBlock(pos)) throw new IllegalStateException("Cannot clear "+pos);
        }
    }
    private static boolean restore(ServerLevel l,List<Snapshot> snapshots,BlockPos delta,AABB hull,boolean rollback) {
        for (var snapshot:snapshots) {
            var c=snapshot.cell;
            var pos=c.pos.offset(delta);
            if (!l.setBlock(pos,c.state,FLAGS)) throw new IllegalStateException("Cannot place "+pos);
        }
        for (var snapshot:snapshots) {
            var c=snapshot.cell;
            if (snapshot.original==null) continue;
            var pos=c.pos.offset(delta);
            var be=Objects.requireNonNull(l.getBlockEntity(pos));
            if (be.getType()!=c.source.getType()) throw new IllegalStateException("Machine type changed at "+pos);
            var tag=(rollback ? snapshot.original : snapshot.destination).copy();
            tag.putInt("x",pos.getX()); tag.putInt("y",pos.getY()); tag.putInt("z",pos.getZ());
            be.loadWithComponents(tag,l.registryAccess());
            if (be instanceof MeFlyerBlockEntity f) {
                if (!rollback) { f.setLayerY(pos.getY()); f.setAirborne(true); }
                FlyerRegistry.register(f);
            }
            if (!rollback && be instanceof StatusControllerBlockEntity s) s.setLayerHint(s.getLayerY()+delta.getY());
            if (!rollback && be instanceof FleetMachine f && f.options.contains("target")) {
                var target=BlockPos.of(f.options.getLong("target"));
                if (hull.contains(target.getCenter())) f.options.putLong("target",target.offset(delta).asLong());
            }
            be.setChanged();
        }
        // A multiblock can now safely inspect any other machine in its structure.
        boolean connected=true;
        for (var snapshot:snapshots) {
            var c=snapshot.cell;
            if (c.adapter==null) continue;
            var pos=c.pos.offset(delta);
            try {
                var machine=Objects.requireNonNull(l.getBlockEntity(pos));
                c.adapter.restored(c.move,machine,rollback);
                machine.setChanged();
                l.invalidateCapabilities(pos);
                l.sendBlockUpdated(pos,c.state,c.state,Block.UPDATE_CLIENTS);
            } catch (RuntimeException | LinkageError ex) {
                FlyTech.LOGGER.error("Ship adapter restore failed at {} (rollback={})",pos,rollback,ex);
                if (!rollback) throw ex;
                connected=false;
            }
        }
        return connected;
    }
}
