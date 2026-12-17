package com.flytech.logic;

import com.flytech.FlyTech;
import com.flytech.blockentity.MeFlyerBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 把玩家的两点框选变成一座"天空平面"：四角各放一台飞行控制器 + 上方一台 ME 飞行器。
 *
 * <p>框选只决定水平范围（X/Z）；<b>搭建高度</b>单独给，所以可以在地面点两个点、
 * 再把平面盖到半空中。</p>
 */
public final class FrameBuilder {

    /** 两点重合 / 宽或深为 0，围不出面。 */
    public static final int RESULT_DEGENERATE = -4;
    /** 四角有方块挡着，放不下。 */
    public static final int RESULT_BLOCKED = -3;
    /** 超过 256 格跨度。 */
    public static final int RESULT_TOO_BIG = -2;
    /** 搭建高度超出世界范围。 */
    public static final int RESULT_BAD_HEIGHT = -1;

    private static final int MAX_SPAN = 256;

    private FrameBuilder() {
    }

    /**
     * @return 放下的飞行器数量（成功 4），或上面的负错误码
     */
    public static int build(ServerLevel level, BlockPos a, BlockPos b, int buildY) {
        return build(level, a, b, buildY, null);
    }

    public static int build(ServerLevel level, BlockPos a, BlockPos b, int buildY, ServerPlayer player) {
        return build(level, a, b, buildY, player, 0);
    }

    public static int build(ServerLevel level, BlockPos a, BlockPos b, int buildY, ServerPlayer player, int fleet) {
        if (!level.isLoaded(a) || !level.isLoaded(b)) {
            return RESULT_BLOCKED;
        }
        int minX = Math.min(a.getX(), b.getX());
        int maxX = Math.max(a.getX(), b.getX());
        int minZ = Math.min(a.getZ(), b.getZ());
        int maxZ = Math.max(a.getZ(), b.getZ());
        if (maxX - minX < 1 || maxZ - minZ < 1) {
            return RESULT_DEGENERATE;
        }
        if (maxX - minX > MAX_SPAN || maxZ - minZ > MAX_SPAN) {
            return RESULT_TOO_BIG;
        }
        if (buildY <= level.getMinBuildHeight() || buildY >= level.getMaxBuildHeight() - 1) {
            return RESULT_BAD_HEIGHT;
        }

        BlockPos[] corners = {
                new BlockPos(minX, buildY, minZ),
                new BlockPos(maxX, buildY, minZ),
                new BlockPos(maxX, buildY, maxZ),
                new BlockPos(minX, buildY, maxZ)
        };
        for (BlockPos corner : corners) {
            if (!level.isLoaded(corner) || !level.getWorldBorder().isWithinBounds(corner)
                    || (player != null && (!player.mayBuild() || !Claims.allowed(level,corner,player.getUUID()) || !level.mayInteract(player, corner)
                    || !level.mayInteract(player, corner.above())))) return RESULT_BLOCKED;
            BlockState at = level.getBlockState(corner);
            BlockState above = level.getBlockState(corner.above());
            if (at.hasBlockEntity() || above.hasBlockEntity() || !at.canBeReplaced() || !above.canBeReplaced()) {
                return RESULT_BLOCKED;
            }
        }

        for (BlockPos corner : corners) {
            level.setBlock(corner, FlyTech.FLY_CONTROLLER.get().defaultBlockState(), 3);
            level.setBlock(corner.above(), FlyTech.ME_FLYER.get().defaultBlockState(), 3);
            if (level.getBlockEntity(corner.above()) instanceof MeFlyerBlockEntity flyer) {
                // 刚 setBlock 的 BE 可能还没走 onLoad，不等下一 tick，直接登记
                if (player != null) flyer.placedBy(player);
                flyer.bind(fleet);
                FlyerRegistry.register(flyer);
            }
        }
        FlyerRegistry.forceReconcile(level.getServer());
        return 4;
    }
}
