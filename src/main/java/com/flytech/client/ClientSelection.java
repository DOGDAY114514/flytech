package com.flytech.client;

import net.minecraft.core.BlockPos;

/** 客户端缓存：服务端同步过来的框选，用来画世界里的虚线框。 */
public final class ClientSelection {

    private static boolean hasA;
    private static BlockPos a = BlockPos.ZERO;
    private static boolean hasB;
    private static BlockPos b = BlockPos.ZERO;
    private static int buildY;

    private ClientSelection() {
    }

    public static void accept(boolean hasA, BlockPos a, boolean hasB, BlockPos b, int buildY) {
        ClientSelection.hasA = hasA;
        ClientSelection.a = a;
        ClientSelection.hasB = hasB;
        ClientSelection.b = b;
        ClientSelection.buildY = buildY;
    }

    public static void clear() {
        hasA = false;
        hasB = false;
    }

    public static boolean hasA() {
        return hasA;
    }

    public static boolean hasComplete() {
        return hasA && hasB;
    }

    public static BlockPos a() {
        return a;
    }

    public static BlockPos b() {
        return b;
    }

    public static int buildY() {
        return buildY;
    }
}
