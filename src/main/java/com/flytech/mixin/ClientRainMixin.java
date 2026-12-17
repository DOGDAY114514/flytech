package com.flytech.mixin;

import com.flytech.client.FleetScreen;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public class ClientRainMixin {
    @Inject(method={"renderSnowAndRain","tickRain"},at=@At("HEAD"),cancellable=true)
    private void flytech$clear(CallbackInfo ci) {
        if (FleetScreen.indoor) ci.cancel();
    }
}
