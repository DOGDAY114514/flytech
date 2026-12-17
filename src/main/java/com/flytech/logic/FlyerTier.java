package com.flytech.logic;

import com.flytech.item.FlightCardItem;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * 飞行器等级。每级对应一张升级卡（I 级无卡，是出厂默认），
 * 每级决定了"单台飞行器能带几台控制器"= perRow，四台飞行器成面后即 4×perRow。
 */
public enum FlyerTier {

    I(1, 8, 0x8C8C8C),
    II(2, 16, 0x22C3D6),
    III(3, 24, 0x1E5B3F),
    IV(4, 32, 0xB44CFF),
    V(5, 48, 0xFF8C2A),
    VI(6, 64, 0xE03A3A);

    public final int level;
    /** 单台飞行器可带控制器数，也是"每行上限"。 */
    public final int perRow;
    /** 端子颜色，用于 GUI / 提示。 */
    public final int color;

    FlyerTier(int level, int perRow, int color) {
        this.level = level;
        this.perRow = perRow;
        this.color = color;
    }

    public Component displayName() {
        return Component.translatable("flytech.tier." + name().toLowerCase());
    }

    public static FlyerTier of(int level) {
        for (FlyerTier t : values()) {
            if (t.level == level) {
                return t;
            }
        }
        return I;
    }

    /** 取一张卡对应的等级；非卡返回 null。 */
    public static FlyerTier ofCard(ItemStack stack) {
        if (stack != null && stack.getItem() instanceof FlightCardItem card) {
            return card.tier;
        }
        return null;
    }
}
