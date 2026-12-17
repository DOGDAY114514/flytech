package com.flytech.logic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.flytech.blockentity.MeFlyerBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * "带飞动作"：把一层的飞行器 + 锚点控制器 + 挂载柱整组逐格搬动。
 *
 * <p>每 2 tick 挪 1 格：上升从最高的方块开始搬、下降从最低的开始，
 * 这样目标格永远先空出来。搬的过程中每格都撒 END_ROD 粒子，搬完再做一次拓扑重整。</p>
 */
public final class LayerMover {

    private LayerMover() {
    }

    /** 第一次成型时自动"起飞"抬升的格数。 */
    public static final int HOVER_LIFT = 3;

    private static final int TICKS_PER_STEP = 2;
    public static void clear() {
        JOBS.clear();
    }
    private static final List<Job> JOBS = new ArrayList<>();

    private static final class Job {
        final ServerLevel level;
        final int sign;
        int remaining;
        int timer;
        java.util.function.IntConsumer follow;
        final List<BlockPos> blocks = new ArrayList<>();
        final java.util.Map<BlockPos, BlockEntity> expected = new java.util.HashMap<>();
        final List<BlockPos> flyerPositions = new ArrayList<>();

        Job(ServerLevel level, int delta) {
            this.level = level;
            this.sign = Integer.signum(delta);
            this.remaining = Math.abs(delta);
        }
    }

    public static boolean isMoving(ServerLevel level) {
        for (Job job : JOBS) {
            if (job.level == level) {
                return true;
            }
        }
        return false;
    }

    /** 把这一组飞行器（连同锚点控制器与挂载柱）整组搬 delta 格；被挡住时返回 false。 */
    public static boolean start(ServerLevel level, List<MeFlyerBlockEntity> flyers, int delta) {
        if (flyers.isEmpty() || delta == 0 || isMoving(level)) {
            return false;
        }
        Job job = new Job(level, delta);
        Set<BlockPos> sweep = new HashSet<>();
        for (MeFlyerBlockEntity f : flyers) {
            if (f.isRemoved() || f.getLevel() != level) {
                return false;
            }
            BlockPos fp = f.getBlockPos();
            if (!level.isLoaded(fp) || !Claims.allowed(level,fp,f)) {
                return false;
            }
            job.flyerPositions.add(fp);
            sweep.add(fp);
            BlockPos anchor = fp.below();
            if (FlyerRegistry.isController(level, anchor)) {
                sweep.add(anchor);
                var column = FlyerRegistry.holdColumn(level, f, f.getTier());
                sweep.addAll(column);
                var power = FlyerRegistry.mountedPower(level, f, column);
                if (power != null) sweep.add(power);
            }
        }
        // 扫过的整条走廊：要么本来就被本组占着（会一起挪走），要么可以放方块
        for (BlockPos p : sweep) {
            for (int k = 1; k <= job.remaining; k++) {
                BlockPos target = p.offset(0, job.sign * k, 0);
                if (target.getY() < level.getMinBuildHeight() || target.getY() >= level.getMaxBuildHeight()) {
                    return false;
                }
                if (sweep.contains(target)) {
                    continue;
                }
                if (level.getBlockState(target).hasBlockEntity() || (!level.getBlockState(target).is(com.flytech.FlyTech.FIELD.get()) && !level.getBlockState(target).canBeReplaced())) {
                    return false;
                }
            }
        }
        for (var p : sweep) {
            BlockEntity be = level.getBlockEntity(p);
            if (be == null) return false;
            job.expected.put(p, be);
        }
        job.blocks.addAll(sweep);
        job.follow = FlyerRegistry.followLayer(level, job.flyerPositions.getFirst().getY(), flyers.getFirst().fleet());
        JOBS.add(job);
        BlockPos first = job.flyerPositions.get(0);
        level.playSound(null, first, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.6F, 0.7F);
        if (job.sign > 0) {
            // 起飞：贴着地面吹起一整圈气流（直升机起降的洗流）
            spawnRotorWash(level, job.flyerPositions, 1.0);
            level.playSound(null, first, SoundEvents.PHANTOM_FLAP, SoundSource.BLOCKS, 0.7F, 0.6F);
        }
        return true;
    }

    public static void tick(MinecraftServer server) {
        if (JOBS.isEmpty()) {
            return;
        }
        boolean finished = false;
        for (var it = JOBS.iterator(); it.hasNext();) {
            Job job = it.next();
            if (++job.timer < TICKS_PER_STEP) {
                continue;
            }
            job.timer = 0;
            if (step(job)) {
                it.remove();
                finished = true;
            }
        }
        if (finished) FlyerRegistry.forceReconcile(server);
    }

    /** @return 是否已经搬完 */
    private static boolean step(Job job) {
        ServerLevel level = job.level;
        // Validate every column before writing any block. Chunks may unload or players
        // may build into the pre-checked path during a multi-second flight.
        for (var p : job.blocks) {
            var to = p.offset(0, job.sign, 0);
            if (!level.isLoaded(p) || level.getBlockEntity(p) != job.expected.get(p)
                    || (job.expected.get(p) instanceof MeFlyerBlockEntity flyer && !Claims.allowed(level,p,flyer))
                    || (!job.expected.containsKey(to) && (level.getBlockState(to).hasBlockEntity()
                    || (!level.getBlockState(to).is(com.flytech.FlyTech.FIELD.get()) && !level.getBlockState(to).canBeReplaced())))) return true;
        }
        int oldY = job.flyerPositions.getFirst().getY();
        job.blocks.sort(job.sign > 0
                ? Comparator.comparingInt((BlockPos p) -> -p.getY())
                : Comparator.comparingInt(BlockPos::getY));
        for (int i = 0; i < job.blocks.size(); i++) {
            BlockPos from = job.blocks.get(i);
            BlockPos to = from.offset(0, job.sign, 0);
            FlyerRegistry.moveBlock(level, from, to);
            job.expected.remove(from);
            job.expected.put(to, level.getBlockEntity(to));
            job.blocks.set(i, to);
        }
        for (int i = 0; i < job.flyerPositions.size(); i++) {
            job.flyerPositions.set(i, job.flyerPositions.get(i).offset(0, job.sign, 0));
        }
        job.follow.accept(oldY + job.sign);
        job.remaining--;
        if (job.sign > 0) {
            // 上升过程中持续吹地：越接近地面越明显
            spawnRotorWash(level, job.flyerPositions, 0.45);
        }
        if (job.remaining > 0) {
            return false;
        }
        for (BlockPos p : job.flyerPositions) {
            BlockEntity be = level.getBlockEntity(p);
            if (be instanceof MeFlyerBlockEntity flyer) {
                flyer.setAirborne(true);
                flyer.setLayerY(p.getY());
            }
        }
        if (job.sign < 0) {
            // 落地：砸出一圈更浓的尘土
            spawnRotorWash(level, job.flyerPositions, 1.2);
            level.playSound(null, job.flyerPositions.get(0), SoundEvents.PHANTOM_FLAP,
                    SoundSource.BLOCKS, 0.6F, 0.5F);
        }
        return true;
    }

    // ------------------------------------------------------------------ 地面气流

    /** 向下找多深以内算"贴地"；找不到（悬在深坑/空中）就没有洗流。 */
    private static final int WASH_DEPTH = 16;

    /**
     * 在每台飞行器正下方贴地的地方吹一圈向外扩散的气流：中心下压的尘土 + 一圈向外跑的
     * 白色气团，外加 breeze 的小阵风粒子。{@code intensity} 越大，覆盖半径与粒子越多。
     */
    private static void spawnRotorWash(ServerLevel level, List<BlockPos> flyerPositions, double intensity) {
        for (BlockPos p : flyerPositions) {
            int groundY = groundBelow(level, p);
            if (groundY == Integer.MIN_VALUE) {
                continue;
            }
            double cx = p.getX() + 0.5;
            double cz = p.getZ() + 0.5;
            double cy = groundY + 1.05;
            double radius = 0.8 + 2.0 * intensity;
            int points = 14 + (int) (8 * intensity);
            for (int i = 0; i < points; i++) {
                double angle = (Math.PI * 2.0 / points) * i + level.random.nextDouble() * 0.35;
                double r = radius * (0.55 + level.random.nextDouble() * 0.65);
                double x = cx + Math.cos(angle) * r;
                double z = cz + Math.sin(angle) * r;
                // CLOUD 自带一点上升，配合水平扩散就像被旋翼压出去的气
                level.sendParticles(ParticleTypes.CLOUD, x, cy, z, 1, 0.02, 0.05, 0.02, 0.06);
                if (level.random.nextFloat() < 0.35F) {
                    level.sendParticles(ParticleTypes.SMOKE, x, cy + 0.05, z, 1, 0.04, 0.02, 0.04, 0.02);
                }
            }
            level.sendParticles(ParticleTypes.CLOUD, cx, cy + 0.15, cz,
                    (int) (10 * intensity) + 4, 0.45, 0.08, 0.45, 0.07);
            level.sendParticles(ParticleTypes.POOF, cx, cy + 0.1, cz,
                    (int) (6 * intensity) + 2, 0.4, 0.04, 0.4, 0.03);
            if (intensity >= 0.4) {
                level.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, cx, cy + 0.05, cz, 1, 0.0, 0.0, 0.0, 0.0);
            }
        }
    }

    /** @return 飞行器下方最近的实心地面 Y；超过 {@link #WASH_DEPTH} 或区块没加载返回 {@link Integer#MIN_VALUE}。 */
    private static int groundBelow(ServerLevel level, BlockPos p) {
        for (int d = 2; d <= WASH_DEPTH; d++) {
            BlockPos q = p.below(d);
            if (!level.isLoaded(q)) {
                return Integer.MIN_VALUE;
            }
            BlockState state = level.getBlockState(q);
            if (!state.isAir() && state.isSolidRender(level, q)) {
                return q.getY();
            }
        }
        return Integer.MIN_VALUE;
    }
}
