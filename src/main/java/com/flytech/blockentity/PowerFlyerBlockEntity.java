package com.flytech.blockentity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.flytech.FlyTech;
import com.flytech.FlyTechConfig;

import appeng.api.AECapabilities;
import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.networking.GridFlags;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IManagedGridNode;
import appeng.api.networking.IInWorldGridNodeHost;
import appeng.api.networking.energy.IEnergyService;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 电源飞行器：不发电，先从自己的 AE 电网抽电（不够时再从附近有储电的网络里拿），
 * 再无线注入附近其它 AE 网络。只访问已加载区块；可单独开跨维度；自身网络离线约 15 秒就掉落成物品。
 */
public class PowerFlyerBlockEntity extends AeFlyerBlockEntity {

    private static final int SCAN_TICKS = 100;
    private static final int STARVE_LIMIT = 3;

    private int cooldown = SCAN_TICKS;
    private int starve;
    private boolean crossDimension;

    public PowerFlyerBlockEntity(BlockPos pos, BlockState state) {
        super(FlyTech.POWER_FLYER_BE.get(), pos, state);
        this.crossDimension = FlyTechConfig.POWER_FLYER_CROSS_DIMENSION.get();
    }

    @Override
    protected double idlePower() {
        return 4.0;
    }

    @Override
    protected Item icon() {
        return FlyTech.POWER_FLYER_ITEM.get();
    }

    @Override
    protected void configure(IManagedGridNode node) {
        node.setFlags(GridFlags.CANNOT_CARRY);
    }

    public boolean isCrossDimension() {
        return crossDimension;
    }

    public void toggleCrossDimension() {
        crossDimension = !crossDimension;
        setChanged();
    }

    public void serverTick() {
        if (level == null || level.isClientSide) {
            return;
        }
        mainNode();
        if (--cooldown > 0) {
            return;
        }
        cooldown = SCAN_TICKS;
        if (!isOnline()) {
            if (FlyTechConfig.POWER_FLYER_DROP.get() && ++starve >= STARVE_LIMIT) {
                dropSelf();
            }
            return;
        }
        starve = 0;
        if (enabled()) relay();
    }

    private void dropSelf() {
        if (level instanceof ServerLevel serverLevel) {
            serverLevel.removeBlock(worldPosition, false);
            eject();
            Block.popResource(serverLevel, worldPosition, new ItemStack(FlyTech.POWER_FLYER_ITEM.get()));
        }
    }

    private double lastTransfer;
    private double lastDraw;
    private int lastTargets;
    private long lastTransferTick = -1;

    /** 最近一次无线送电送出去的量（AE）。 */
    public double getLastTransfer() {
        return lastTransfer;
    }

    /** 最近一次为了送电总共拿了多少电（自己网络 + 附近有储电的网络）。 */
    public double getLastDraw() {
        return lastDraw;
    }

    /** 最近一次送电覆盖了几个网络。 */
    public int getLastTargets() {
        return lastTargets;
    }

    public long getLastTransferTick() {
        return lastTransferTick;
    }

    public double getStoredPower() {
        IEnergyService es = energy();
        return es == null ? 0.0 : es.getStoredPower();
    }

    public double getMaxStoredPower() {
        IEnergyService es = energy();
        return es == null ? 0.0 : es.getMaxStoredPower();
    }

    private IEnergyService energy() {
        if (node == null) {
            return null;
        }
        IGrid grid = node.getGrid();
        return grid == null ? null : grid.getEnergyService();
    }

    private void relay() {
        IManagedGridNode n = node;
        if (n == null || !(level instanceof ServerLevel serverLevel)) {
            return;
        }
        IGrid own = n.getGrid();
        IEnergyService ownEnergy = own == null ? null : own.getEnergyService();

        lastTransfer = lastDraw = 0;
        lastTargets = 0;
        var targets = new java.util.LinkedHashMap<IGrid, BlockPos>();
        if (fleet()==0) collectTargets(serverLevel, getBlockPos(), own, targets, true);
        if (fleet()==0 && (crossDimension || chip("dimension"))) {
            for (ServerLevel other : serverLevel.getServer().getAllLevels()) {
                if (other != level) collectTargets(other, getBlockPos(), own, targets, false);
            }
        }
        double budget = FlyTechConfig.POWER_FLYER_TRANSFER.get()*cards.speed();
        if (options.getInt("limit") > 0) budget = Math.min(budget, options.getInt("limit"));
        var priority = com.flytech.logic.Fleet.receivers(this, targets, own);
        Set<IGrid> donors = new HashSet<>();
        Set<IGrid> receivers = new HashSet<>();
        List<BlockPos> beams = new ArrayList<>();
        // Fill the least charged grids first. Never draw from a recipient this pulse.
        var ordered = new ArrayList<>(targets.keySet());
        ordered.sort(java.util.Comparator.<IGrid>comparingInt(g -> -priority.getOrDefault(g, 0))
                .thenComparingDouble(g -> g.getEnergyService().getStoredPower()));
        for (IGrid target : ordered) {
            if (budget <= 0) break;
            if (donors.contains(target)) continue;
            IEnergyService sink = target.getEnergyService();
            double sent = transfer(ownEnergy, sink, budget);
            for (IGrid source : ordered.reversed()) {
                if (sent >= budget || sink.getEnergyDemand(budget - sent) <= 0) break;
                if (fleet() != 0 || source == target || receivers.contains(source)) continue;
                IEnergyService donor = source.getEnergyService();
                if (donor.getStoredPower() <= sink.getStoredPower()) continue;
                double extra = transfer(donor, sink, budget - sent);
                if (extra > 0) donors.add(source);
                sent += extra;
            }
            if (sent > 0) {
                receivers.add(target);
                budget -= sent;
                lastTransfer += sent;
                if (targets.get(target) != null) beams.add(targets.get(target));
            }
        }
        if (!receivers.isEmpty()) {
            lastTargets = receivers.size();
            lastTransferTick = level.getGameTime();
            beam(serverLevel, beams);
        }
    }

    private double transfer(IEnergyService source, IEnergyService sink, double limit) {
        if (source == null || source == sink || limit <= 0) return 0;
        // AE2 returns the rejected remainder, including in simulation mode.
        double requested = Math.min(limit, limit - sink.injectPower(limit, Actionable.SIMULATE));
        if (requested <= 0) return 0;
        double drawn = source.extractAEPower(requested, Actionable.MODULATE, PowerMultiplier.ONE);
        if (drawn <= 0) return 0;
        double remainder = sink.injectPower(drawn, Actionable.MODULATE);
        if (remainder > 0) source.injectPower(remainder, Actionable.MODULATE);
        lastDraw += drawn;
        return drawn - remainder;
    }

    /** 从自己到目标方块拉一串电火花，肉眼能看见"电送出去了"。 */
    private void beam(ServerLevel level, List<BlockPos> targets) {
        BlockPos from = getBlockPos();
        for (BlockPos to : targets) {
            for (double t = 0.12; t < 0.95; t += 0.12) {
                double x = from.getX() + 0.5 + (to.getX() - from.getX()) * t;
                double y = from.getY() + 0.5 + (to.getY() - from.getY()) * t;
                double z = from.getZ() + 0.5 + (to.getZ() - from.getZ()) * t;
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, x, y, z, 1, 0.02, 0.02, 0.02, 0.0);
            }
        }
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, from.getX() + 0.5, from.getY() + 0.9,
                from.getZ() + 0.5, 12, 0.35, 0.25, 0.35, 0.05);
    }

    /** Check loaded block entities only, even at the maximum configured radius. */
    private void collectTargets(ServerLevel scanLevel, BlockPos center, IGrid own,
            java.util.Map<IGrid, BlockPos> targets, boolean local) {
        int radius = FlyTechConfig.POWER_FLYER_RANGE.get() * (chip("range") ? 2 : 1);
        for (int cx = (center.getX() - radius) >> 4; cx <= (center.getX() + radius) >> 4; cx++) {
            for (int cz = (center.getZ() - radius) >> 4; cz <= (center.getZ() + radius) >> 4; cz++) {
                var chunk = scanLevel.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (var p : List.copyOf(chunk.getBlockEntities().keySet())) {
                    if (Math.abs(p.getX() - center.getX()) > radius || Math.abs(p.getY() - center.getY()) > radius
                            || Math.abs(p.getZ() - center.getZ()) > radius) continue;
                    IInWorldGridNodeHost host = scanLevel.getCapability(AECapabilities.IN_WORLD_GRID_NODE_HOST, p, null);
                    if (host == null) continue;
                    for (var side : net.minecraft.core.Direction.values()) {
                        IGridNode other = host.getGridNode(side);
                        if (other == null || other.getGrid() == null || other.getGrid() == own) continue;
                        targets.putIfAbsent(other.getGrid(), local ? p : null);
                    }
                }
            }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("crossDim", crossDimension);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("crossDim")) {
            crossDimension = tag.getBoolean("crossDim");
        }
    }
}
