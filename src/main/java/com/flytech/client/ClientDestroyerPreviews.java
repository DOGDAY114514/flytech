package com.flytech.client;

import java.util.HashMap;
import java.util.Map;

import com.flytech.net.DestroyerPreviewPayload;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/** 客户端记住正在预览的破坏器选区（收包刷新、超时自动消失）。 */
public final class ClientDestroyerPreviews {

    public record Box(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, long expiry) {
    }

    private static final Map<BlockPos, Box> BOXES = new HashMap<>();

    private ClientDestroyerPreviews() {
    }

    public static void show(DestroyerPreviewPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        long now = mc.level == null ? 0L : mc.level.getGameTime();
        BOXES.put(payload.pos(), new Box(payload.minX(), payload.minY(), payload.minZ(),
                payload.maxX(), payload.maxY(), payload.maxZ(), now + 420));
    }

    public static void hide(BlockPos pos) {
        BOXES.remove(pos);
    }

    public static void clear() {
        BOXES.clear();
    }

    public static void prune() {
        Minecraft mc = Minecraft.getInstance();
        long now = mc.level == null ? 0L : mc.level.getGameTime();
        BOXES.values().removeIf(box -> box.expiry() < now);
    }

    public static Iterable<Box> boxes() {
        return BOXES.values();
    }
}
