package com.flytech.mixin;

import appeng.blockentity.crafting.CraftingBlockEntity;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.*;

@Mixin(value=CraftingCPUCluster.class,remap=false)
public interface CarrierCpuAccess {
    @Invoker("addBlockEntity") void flytech$attach(CraftingBlockEntity core);
    @Accessor("accelerator") void flytech$parallel(int count);
}
