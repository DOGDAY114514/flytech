package com.flytech.mixin;

import com.flytech.logic.Fleet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
public class SnowMixin {
    @Inject(method="tickPrecipitation",at=@At("HEAD"),cancellable=true)
    private void flytech$roof(BlockPos p,CallbackInfo ci) {
        var l=(ServerLevel)(Object)this;
        if (Fleet.dry(l,l.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING,p))) ci.cancel();
    }
}
