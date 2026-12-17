package com.flytech.logic;

import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;

/**
 * 保护罩：成型层（四台飞行器连成一个方）的四条边向下衍生出四面"彩虹墙"，
 * 由客户端 {@code HoverFlyerRenderer} 渲染；这里负责<b>服务端禁刷怪</b>。
 *
 * <p>只在刷怪位置检查时介入：命中任何一层保护罩的水平矩形、且垂直落在
 * {@code [topY - FlyerRegistry.SHIELD_DEPTH, topY]} 内，就把这次刷怪判定为 FAIL
 * （怪物不会生成，但已存在的怪物不受影响）。</p>
 */
public final class ShieldProtection {

    private ShieldProtection() {
    }

    public static void onPositionCheck(MobSpawnEvent.PositionCheck event) {
        if (event.getResult() == MobSpawnEvent.PositionCheck.Result.FAIL) {
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (Fleet.deny(level, event.getEntity(), event.getX(), event.getY(), event.getZ())) {
            event.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
        }
    }
}
