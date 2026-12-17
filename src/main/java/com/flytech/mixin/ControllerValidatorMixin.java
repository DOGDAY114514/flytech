package com.flytech.mixin;

import java.util.Collection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.flytech.logic.FlyerRegistry;

import appeng.api.networking.pathing.ControllerState;
import appeng.blockentity.networking.ControllerBlockEntity;
import appeng.me.pathfinding.ControllerValidator;

/**
 * AE2 默认要求同一张网格里的所有 ME 控制器必须连成一个不超过 7×7×7 的整体，
 * 多台彼此分离的控制器会被判成 CONTROLLER_CONFLICT，整个网络停机。
 *
 * <p>飞天科技把"连在飞行器上的飞行控制器"视为同一台控制器整体：只有当这批控制器
 * <b>全部是飞行控制器、且全部由飞行器托管</b>时，才直接返回 CONTROLLER_ONLINE；
 * 只要存在原版控制器或未托管的控制器，就原样交给 AE2 的官方校验，
 * 因此这次放宽不会影响原版控制器和其它附属。
 */
@Mixin(ControllerValidator.class)
public abstract class ControllerValidatorMixin {

    @Inject(method = "calculateState", at = @At("HEAD"), cancellable = true, remap = false)
    private static void flytech$calculateState(Collection<ControllerBlockEntity> controllers,
            CallbackInfoReturnable<ControllerState> cir) {
        if (FlyerRegistry.areAllManaged(controllers)) {
            cir.setReturnValue(ControllerState.CONTROLLER_ONLINE);
        }
    }
}
