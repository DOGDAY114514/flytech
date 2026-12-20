package com.flytech.mixin;

import appeng.api.crafting.IPatternDetails;
import appeng.crafting.execution.ExecutingCraftingJob;
import appeng.crafting.inv.ListCraftingInventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import java.util.Map;

@Mixin(value=ExecutingCraftingJob.class,remap=false)
public interface CarrierJobAccess {
    @Accessor("tasks") Map<IPatternDetails,?> flytech$tasks();
    @Accessor("waitingFor") ListCraftingInventory flytech$waitingFor();
}
