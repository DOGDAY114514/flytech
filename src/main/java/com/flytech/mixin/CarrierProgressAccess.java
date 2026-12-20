package com.flytech.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets="appeng.crafting.execution.ExecutingCraftingJob$TaskProgress",remap=false)
public interface CarrierProgressAccess {
    @Accessor("value") long flytech$count();
    @Accessor("value") void flytech$count(long amount);
}
