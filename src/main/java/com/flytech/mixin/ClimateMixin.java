package com.flytech.mixin;

import com.flytech.logic.Fleet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(Level.class)
public class ClimateMixin {
    @Inject(method="isRainingAt",at=@At("HEAD"),cancellable=true)
    private void flytech$shelter(BlockPos p,CallbackInfoReturnable<Boolean> cir) {
        if ((Object)this instanceof ServerLevel l && Fleet.dry(l,p)) cir.setReturnValue(false);
    }
}
