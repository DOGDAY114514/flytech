package com.flytech.mixin;

import appeng.api.networking.IGrid;
import appeng.crafting.CraftingLink;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.me.service.CraftingService;
import com.flytech.blockentity.FleetMachine;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.*;
import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEKey;
import com.flytech.logic.DeckProvider;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=CraftingService.class,remap=false)
abstract class CarrierCpuMixin {
    @Shadow @Final private IGrid grid;
    @Shadow @Final private Set<CraftingCPUCluster> craftingCPUClusters;
    @Shadow public abstract void addLink(CraftingLink link);

    @Unique private volatile List<DeckProvider> flytech$decks=List.of();

    @Inject(method="getCraftingFor",at=@At("RETURN"),cancellable=true)
    private void flytech$prioritize(AEKey key,CallbackInfoReturnable<Collection<IPatternDetails>> result) {
        var original=result.getReturnValue();
        var ordered=DeckProvider.order(flytech$decks,key,original);
        if(ordered!=original) result.setReturnValue(ordered);
    }

    @Inject(method="updateCPUClusters",at=@At("TAIL"))
    private void flytech$discover(CallbackInfo ci) {
        var decks=new ArrayList<DeckProvider>();
        for(var port:grid.getMachines(FleetMachine.class)) {
            if(!port.deck.cpus().isEmpty()) decks.add(port.deck);
            for(var cpu:port.deck.cpus()) {
                if(craftingCPUClusters.add(cpu) && cpu.craftingLogic.getLastLink() instanceof CraftingLink link)
                    addLink(link);
            }
        }
        flytech$decks=List.copyOf(decks);
    }
}
