package com.flytech.mixin;

import com.flytech.logic.Cannon;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Optional Draconic Evolution 3.1 integration. Keep Mob.hurt, player attribution,
 * death events and the guardian's own tickDeath/fight manager sequence intact. */
@Pseudo
@Mixin(targets="com.brandon3055.draconicevolution.entity.guardian.DraconicGuardianEntity",remap=false)
abstract class GuardianCannonMixin {
    @Shadow protected abstract boolean attackDragonFrom(DamageSource source,float amount);
    @Shadow public abstract void setShieldPower(float value);

    @Inject(method="hurt",at=@At("HEAD"),cancellable=true,require=0)
    private void flytech$cannon(DamageSource source,float amount,CallbackInfoReturnable<Boolean> ci) {
        if(!source.is(Cannon.ROUND)) return;
        boolean dealt=attackDragonFrom(source,amount);
        if(dealt) setShieldPower(0);
        ci.setReturnValue(dealt);
    }
}
