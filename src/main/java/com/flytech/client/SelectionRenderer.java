package com.flytech.client;

import com.flytech.FlyTech;
import com.flytech.item.FrameSelectorItem;
import com.flytech.net.FrameHeightDeltaPayload;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 世界里的线框：
 * <ul>
 *   <li>飞行框选器的橙色虚线框与四角立柱</li>
 *   <li>区块破坏器预览时的红色虚线框（由服务端发包驱动）</li>
 * </ul>
 * 另外处理 Shift + 滚轮调整搭建高度。
 */
@EventBusSubscriber(modid = FlyTech.MOD_ID, value = Dist.CLIENT)
public final class SelectionRenderer {

    private static final float A = 0.9f;

    private SelectionRenderer() {
    }

    @SubscribeEvent
    public static void onUnload(net.neoforged.neoforge.event.level.LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            FleetScreen.indoor=false;
            ClientSelection.clear();
            ClientDestroyerPreviews.clear();
        }
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        ClientDestroyerPreviews.prune();
        if (!ClientSelection.hasA() && !ClientDestroyerPreviews.boxes().iterator().hasNext()) {
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);

        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());

        if (ClientSelection.hasA()) {
            drawSelection(pose, lines);
        }
        for (ClientDestroyerPreviews.Box box : ClientDestroyerPreviews.boxes()) {
            drawBox(pose, lines, box);
        }

        buffers.endBatch(RenderType.lines());
        pose.popPose();
    }

    private static void drawSelection(PoseStack pose, VertexConsumer lines) {
        if (ClientSelection.hasComplete()) {
            BlockPos a = ClientSelection.a();
            BlockPos b = ClientSelection.b();
            double minX = Math.min(a.getX(), b.getX()) + 0.5;
            double maxX = Math.max(a.getX(), b.getX()) + 0.5;
            double minZ = Math.min(a.getZ(), b.getZ()) + 0.5;
            double maxZ = Math.max(a.getZ(), b.getZ()) + 0.5;
            double y = ClientSelection.buildY() + 0.04;

            dashed(pose, lines, minX, y, minZ, maxX, y, minZ, 0.35, 0.2, 1.0f, 0.36f, 0.18f, A);
            dashed(pose, lines, maxX, y, minZ, maxX, y, maxZ, 0.35, 0.2, 1.0f, 0.36f, 0.18f, A);
            dashed(pose, lines, maxX, y, maxZ, minX, y, maxZ, 0.35, 0.2, 1.0f, 0.36f, 0.18f, A);
            dashed(pose, lines, minX, y, maxZ, minX, y, minZ, 0.35, 0.2, 1.0f, 0.36f, 0.18f, A);
            dashed(pose, lines, minX, y, minZ, minX, y + 2.0, minZ, 0.35, 0.2, 1.0f, 0.36f, 0.18f, A);
            dashed(pose, lines, maxX, y, minZ, maxX, y + 2.0, minZ, 0.35, 0.2, 1.0f, 0.36f, 0.18f, A);
            dashed(pose, lines, maxX, y, maxZ, maxX, y + 2.0, maxZ, 0.35, 0.2, 1.0f, 0.36f, 0.18f, A);
            dashed(pose, lines, minX, y, maxZ, minX, y + 2.0, maxZ, 0.35, 0.2, 1.0f, 0.36f, 0.18f, A);
        } else {
            BlockPos a = ClientSelection.a();
            double x = a.getX() + 0.5;
            double z = a.getZ() + 0.5;
            double y = a.getY() + 1.02;
            dashed(pose, lines, x - 0.8, y, z, x + 0.8, y, z, 0.25, 0.2, 1.0f, 0.36f, 0.18f, A);
            dashed(pose, lines, x, y, z - 0.8, x, y, z + 0.8, 0.25, 0.2, 1.0f, 0.36f, 0.18f, A);
            dashed(pose, lines, x, y - 1.0, z, x, y + 1.0, z, 0.25, 0.2, 1.0f, 0.36f, 0.18f, A);
        }
    }

    /** 红色虚线框：破坏器预览的 12 条棱。 */
    private static void drawBox(PoseStack pose, VertexConsumer lines, ClientDestroyerPreviews.Box box) {
        float r = 1.0f;
        float g = 0.16f;
        float b = 0.12f;
        double x0 = box.minX(), x1 = box.maxX() + 1.0;
        double y0 = box.minY(), y1 = box.maxY() + 1.0;
        double z0 = box.minZ(), z1 = box.maxZ() + 1.0;
        dashed(pose, lines, x0, y0, z0, x1, y0, z0, 0.6, 0.35, r, g, b, 0.95f);
        dashed(pose, lines, x1, y0, z0, x1, y0, z1, 0.6, 0.35, r, g, b, 0.95f);
        dashed(pose, lines, x1, y0, z1, x0, y0, z1, 0.6, 0.35, r, g, b, 0.95f);
        dashed(pose, lines, x0, y0, z1, x0, y0, z0, 0.6, 0.35, r, g, b, 0.95f);
        dashed(pose, lines, x0, y1, z0, x1, y1, z0, 0.6, 0.35, r, g, b, 0.95f);
        dashed(pose, lines, x1, y1, z0, x1, y1, z1, 0.6, 0.35, r, g, b, 0.95f);
        dashed(pose, lines, x1, y1, z1, x0, y1, z1, 0.6, 0.35, r, g, b, 0.95f);
        dashed(pose, lines, x0, y1, z1, x0, y1, z0, 0.6, 0.35, r, g, b, 0.95f);
        dashed(pose, lines, x0, y0, z0, x0, y1, z0, 0.6, 0.35, r, g, b, 0.95f);
        dashed(pose, lines, x1, y0, z0, x1, y1, z0, 0.6, 0.35, r, g, b, 0.95f);
        dashed(pose, lines, x1, y0, z1, x1, y1, z1, 0.6, 0.35, r, g, b, 0.95f);
        dashed(pose, lines, x0, y0, z1, x0, y1, z1, 0.6, 0.35, r, g, b, 0.95f);
    }

    @SubscribeEvent
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null || !mc.player.isShiftKeyDown()) {
            return;
        }
        boolean holdingSelector = mc.player.getMainHandItem().getItem() instanceof FrameSelectorItem
                || mc.player.getOffhandItem().getItem() instanceof FrameSelectorItem;
        if (!holdingSelector || !ClientSelection.hasComplete()) {
            return;
        }
        double delta = event.getScrollDeltaY();
        if (delta == 0) {
            return;
        }
        event.setCanceled(true);
        PacketDistributor.sendToServer(new FrameHeightDeltaPayload(delta > 0 ? 1 : -1));
    }

    /** 在世界里画一条虚线（每段 dash 长，间隔 gap）。 */
    private static void dashed(PoseStack pose, VertexConsumer lines,
            double x1, double y1, double z1, double x2, double y2, double z2,
            double dash, double gap, float r, float g, float b, float a) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        double dz = z2 - z1;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < 1.0E-4) {
            return;
        }
        int segments = Math.min(1024, (int) Math.ceil(length / (dash + gap)));
        PoseStack.Pose last = pose.last();
        for (int i = 0; i < segments; i++) {
            double start = i * (dash + gap) / length;
            double end = Math.min(1.0, (i * (dash + gap) + dash) / length);
            if (start >= 1.0) {
                break;
            }
            double sx = x1 + dx * start;
            double sy = y1 + dy * start;
            double sz = z1 + dz * start;
            double ex = x1 + dx * end;
            double ey = y1 + dy * end;
            double ez = z1 + dz * end;
            lines.addVertex(last, (float) sx, (float) sy, (float) sz).setColor(r, g, b, a).setNormal(last, (float) (dx / length), (float) (dy / length), (float) (dz / length));
            lines.addVertex(last, (float) ex, (float) ey, (float) ez).setColor(r, g, b, a).setNormal(last, (float) (dx / length), (float) (dy / length), (float) (dz / length));
        }
    }
}
