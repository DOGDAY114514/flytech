package com.flytech.mixin;

import appeng.crafting.execution.*;
import appeng.crafting.inv.ListCraftingInventory;
import appeng.me.service.CraftingService;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.config.Actionable;
import com.flytech.logic.DeckProvider;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(value=CraftingCpuLogic.class,remap=false)
abstract class CarrierParallelMixin {
    @Shadow @Final private CraftingCPUCluster cluster;
    @Shadow @Final private ListCraftingInventory inventory;
    @Shadow private ExecutingCraftingJob job;

    // AE2 normally calls pushPattern once per operation. Aggregate identical, exact processing
    // patterns on our own CPU only. Other CPUs, providers, single runs and substitutions stay native.
    @Inject(method="executeCrafting",at=@At("HEAD"),cancellable=true)
    private void flytech$bulk(int budget,CraftingService service,IEnergyService energy,Level level,
                              CallbackInfoReturnable<Integer> result) {
        if(job==null || budget<2 || cluster.getCoProcessors()!=Integer.MAX_VALUE) return;
        var running=(CarrierJobAccess)(Object)job;
        var tasks=running.flytech$tasks().entrySet().iterator();
        while(tasks.hasNext()) {
            var task=tasks.next();
            var progress=(CarrierProgressAccess)task.getValue();
            long requested=Math.min(progress.flytech$count(),budget);
            if(requested<2) continue;
            var pattern=task.getKey();
            for(var provider:service.getProviders(pattern)) {
                if(!(provider instanceof DeckProvider deck)) continue;
                int count=deck.batch(pattern,inventory,energy,(int)requested);
                if(count==0) continue;
                for(var product:pattern.getOutputs())
                    running.flytech$waitingFor().insert(product.what(),product.amount()*count,Actionable.MODULATE);
                progress.flytech$count(progress.flytech$count()-count);
                if(progress.flytech$count()==0) tasks.remove();
                cluster.markDirty();
                result.setReturnValue(count);
                return;
            }
        }
    }

    // AE2 adds the main thread after this call. Saturate that addition instead of wrapping negative.
    @Redirect(method="tickCraftingLogic",at=@At(value="INVOKE",target="Lappeng/me/cluster/implementations/CraftingCPUCluster;getCoProcessors()I"))
    private int flytech$saturate(CraftingCPUCluster cpu) {
        return Math.min(Integer.MAX_VALUE-1,cpu.getCoProcessors());
    }
}
