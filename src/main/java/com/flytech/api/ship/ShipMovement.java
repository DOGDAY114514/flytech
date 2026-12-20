package com.flytech.api.ship;

import java.util.Objects;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/** FlyTech mothership integration, API v1. No AE2 or client types are required. */
public final class ShipMovement {
    public static final int API_VERSION = 1;
    public static final BlockCapability<ShipAdapter, Void> ADAPTER =
            BlockCapability.createVoid(ResourceLocation.parse("flytech:ship_movement"), ShipAdapter.class);

    private ShipMovement() {}

    /** Register during the addon's mod-bus RegisterCapabilitiesEvent. */
    public static <T extends BlockEntity> void register(RegisterCapabilitiesEvent event, BlockEntityType<T> type) {
        register(event, type, ShipAdapter.STANDARD);
    }

    /** Register a shared, stateless adapter. Normal NeoForge capability precedence applies. */
    public static <T extends BlockEntity> void register(RegisterCapabilitiesEvent event, BlockEntityType<T> type,
                                                         ShipAdapter adapter) {
        Objects.requireNonNull(adapter, "adapter");
        event.registerBlockEntity(ADAPTER, type, (machine, unused) -> adapter);
    }
}
