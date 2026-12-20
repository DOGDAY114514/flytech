package com.flytech.api.ship;

import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Stateless adapter for one family of block entities. All callbacks run synchronously
 * on the server thread. Never retain a world, pilot or old machine in an adapter.
 */
public interface ShipAdapter {
    /** Use only for machines that safely round-trip through ordinary block entity NBT. */
    ShipAdapter STANDARD = new ShipAdapter() {};

    /**
     * Called on preview and again on confirmation. Do not change the world or machine.
     * Return a short reason to veto the whole move before charging the grid.
     */
    default Optional<Component> check(ShipMove move, BlockEntity source) {
        return Optional.empty();
    }

    /**
     * Edit only this detached copy of the destination NBT, before removal.
     * FlyTech owns id and x/y/z. The original snapshot is reserved for rollback.
     */
    default void prepare(ShipMove move, CompoundTag destination) {}

    /**
     * Called on a new instance once the entire ship has been loaded from NBT.
     * On rollback the instance is at move.from(), with the original NBT.
     * Rebuild local caches or connections idempotently. Do not transfer inventory
     * or perform irreversible actions here. A landing exception triggers rollback.
     */
    default void restored(ShipMove move, BlockEntity machine, boolean rollback) {}
}
