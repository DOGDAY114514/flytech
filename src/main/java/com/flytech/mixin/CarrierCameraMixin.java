package com.flytech.mixin;

import com.flytech.logic.Flagship;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class CarrierCameraMixin {
    @Shadow protected abstract void setRotation(float yaw,float pitch);
    @Shadow protected abstract void setPosition(Vec3 pos);

    // Recenter before vanilla camera collision handling. The pilot is high up
    // on the starboard wing, far from the optical centre of the deck.
    @Inject(method="setup",at=@At(value="INVOKE",target="Lnet/minecraft/client/Camera;getMaxZoom(F)F"))
    private void flytech$carrierView(BlockGetter level,Entity viewer,boolean detached,boolean flipped,
                                     float partial,CallbackInfo ci) {
        if(detached && viewer.getVehicle() instanceof com.flytech.logic.Interceptor jet && !flipped)
            setPosition(jet.getPosition(partial).add(0,6,0));
        if(!detached || !(viewer.getVehicle() instanceof Flagship ship)) return;
        float yaw=ship.getViewYRot(partial);
        double length=Flagship.LENGTH+ship.extra();
        Vec3 target=new Vec3(0,36,-length*(flipped?.153:.18)).yRot((float)-Math.toRadians(yaw));
        setPosition(ship.getPosition(partial).add(target));
        if(flipped) setRotation(yaw-58,Math.clamp(viewer.getViewXRot(partial),-10,88));
    }
}
