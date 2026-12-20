package com.flytech.api.ship;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * A single machine in a same-level translation. Bounds are inclusive source coordinates.
 * Valid only for the duration of the callback on the server thread.
 */
public record ShipMove(ServerLevel level, ServerPlayer pilot, int fleet, BlockPos from, BlockPos to,
                       BlockPos min, BlockPos max, boolean preview) {
    public BlockPos delta() { return to.subtract(from); }

    /** True for any cell in the marked volume, including empty cells. */
    public boolean contains(BlockPos pos) {
        return pos.getX() >= min.getX() && pos.getX() <= max.getX()
                && pos.getY() >= min.getY() && pos.getY() <= max.getY()
                && pos.getZ() >= min.getZ() && pos.getZ() <= max.getZ();
    }

    /** Translate an onboard link. Leave links outside the source volume fixed. */
    public BlockPos remap(BlockPos pos) {
        return contains(pos) ? pos.offset(delta()) : pos;
    }
}
