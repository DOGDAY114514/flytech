package com.flytech.client;

import com.flytech.blockentity.MeFlyerBlockEntity;
import com.flytech.logic.FlyerRegistry;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * 悬浮飞行器渲染：机体不再画方块模型，而是在方块位置上方画一台悬浮机体
 * （黑色装甲 + 能量核心），带上下漂浮、轻微俯仰和四组反向旋翼。
 *
 * <p>ME 飞行器所在层凑够 4 台（{@link MeFlyerBlockEntity#getGroupSize()} ≥ 4）且围出面积时，
 * 每台脚下渲染一圈缓慢旋转的青色光环；坐标最小的那台（leader）额外渲染<b>四条边向下的彩虹保护罩</b>
 * （四面半透明发光墙，从层高向下 {@link FlyerRegistry#SHIELD_DEPTH} 格）。</p>
 */
public class HoverFlyerRenderer<T extends BlockEntity> implements BlockEntityRenderer<T> {

    private static final ResourceLocation RING = ResourceLocation.fromNamespaceAndPath("flytech",
            "textures/block/hover_ring.png");
    private static final ResourceLocation PROPELLER = ResourceLocation.fromNamespaceAndPath("flytech",
            "textures/block/me_flyer_propeller.png");
    private static final ResourceLocation SHIELD = ResourceLocation.fromNamespaceAndPath("flytech",
            "textures/block/shield_wall.png");

    private final net.minecraft.client.renderer.block.BlockRenderDispatcher blocks;
    private final int propellerTint;
    private final boolean formationRing;

    public HoverFlyerRenderer(BlockEntityRendererProvider.Context context,
            int propellerTint, boolean formationRing) {
        this.blocks = context.getBlockRenderDispatcher();
        this.propellerTint = propellerTint;
        this.formationRing = formationRing;
    }

    @Override
    public boolean shouldRenderOffScreen(T entity) {
        return entity instanceof MeFlyerBlockEntity flyer && flyer.isShieldLeader()
                || entity instanceof com.flytech.blockentity.FleetMachine m && (m.bus!=null||m.plant!=null) && m.active;
    }

    @Override
    public int getViewDistance() {
        return 384;
    }

    @Override
    public void render(T blockEntity, float partialTick, PoseStack poseStack, MultiBufferSource buffer,
            int packedLight, int packedOverlay) {
        Level level = blockEntity.getLevel();
        if (level == null) {
            return;
        }
        if (blockEntity.getBlockState().getBlock() instanceof com.flytech.block.FleetBlock mod && !mod.drone) {
            FlightEffects.station((com.flytech.blockentity.FleetMachine)blockEntity,level.getGameTime()+partialTick,poseStack,buffer,blocks);
            return;
        }
        float time = level.getGameTime() + partialTick;
        var origin=blockEntity.getBlockPos();
        if (level.random.nextInt(14)==0) level.addParticle(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK,
                origin.getX()+.5,origin.getY()+.22,origin.getZ()+.5,0,-.045,0);
        if (blockEntity instanceof com.flytech.blockentity.FleetMachine m && m.bus!=null
                && m.active && m.hologram.length==2) {
            var lines=buffer.getBuffer(RenderType.lines());
            float dx=m.hologram[0], dz=m.hologram[1], u=(time*.014f)%1;
            Projection.beam(poseStack,lines,.5f,.54f,.5f,dx,0,dz,0x26e8d4,178);
            Projection.beam(poseStack,lines,.5f+u*.92f*dx,.54f,.5f+u*.92f*dz,
                    dx*.08f,0,dz*.08f,0xcaffff,255);
        }
        if (blockEntity instanceof MeFlyerBlockEntity f) {
            var lines=buffer.getBuffer(RenderType.lines());
            if (f.link!=0) {
                var d=net.minecraft.core.BlockPos.of(f.link).subtract(origin);
                int color=f.tint<0 ? 0xa679ff : f.tint;
                float u=time*.018f%1;
                Projection.beam(poseStack,lines,.5f,.57f,.5f,d.getX(),0,d.getZ(),color,132);
                Projection.beam(poseStack,lines,.5f+u*d.getX(),.57f,.5f+u*d.getZ(),
                        d.getX()*.04f,0,d.getZ()*.04f,0xc8ffff,255);
            }
            if (f.isAnchored()) {
                poseStack.pushPose();
                poseStack.translate(.5,0,.5);
                for(int i=0;i<4;i++) {
                    poseStack.mulPose(Axis.YP.rotationDegrees(90));
                    for (int j=0;j<3;j++) Projection.beam(poseStack,lines,-.3f,-.42f-.04f*j,-.501f,
                            .6f,0,0,0xb77cff,55+f.load*13);
                }
                poseStack.popPose();
            }
        }
        int hash = blockEntity.getBlockPos().hashCode();
        float phase = (hash & 1023) / 1023.0f * Mth.TWO_PI;
        float bob = Mth.sin(time * 0.08f + phase) * 0.055f;

        boolean formed = formationRing && blockEntity instanceof MeFlyerBlockEntity flyer
                && flyer.hasShield();
        if (formed) {
            renderRing(poseStack, buffer, time, phase);
        }
        if (formationRing && blockEntity instanceof MeFlyerBlockEntity flyer
                && flyer.hasShield() && flyer.opacity>0 && flyer.isShieldLeader()) {
            renderShield(poseStack, buffer, flyer, time);
        }

        poseStack.pushPose();
        poseStack.translate(0.5, 0.55 + bob, 0.5);
        poseStack.mulPose(Axis.YP.rotationDegrees(Mth.sin(time * 0.02f + phase) * 8.0f));
        poseStack.mulPose(Axis.XP.rotationDegrees(Mth.sin(time * 0.06f + phase) * 3.0f));
        poseStack.mulPose(Axis.ZP.rotationDegrees(Mth.cos(time * 0.05f + phase) * 3.0f));

        // Use the same baked armor and lens modules as the inventory model.
        poseStack.translate(-0.5, -0.5, -0.5);
        var state = blockEntity.getBlockState();
        var atlas = net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS;
        blocks.getModelRenderer().renderModel(poseStack.last(), buffer.getBuffer(RenderType.entityCutout(atlas)),
                state, blocks.getBlockModel(state), 1, 1, 1, packedLight, packedOverlay,
                net.neoforged.neoforge.client.model.data.ModelData.EMPTY, null);

        if (blockEntity instanceof com.flytech.blockentity.FleetMachine machine)
            FlightEffects.arms(machine,time,poseStack,buffer,blocks,packedLight);
        // The four motors rotate in opposing pairs around their individual shafts.
        VertexConsumer prop = buffer.getBuffer(RenderType.entityCutoutNoCull(PROPELLER));
        for (int x = 2; x <= 14; x += 12) {
            for (int z = 2; z <= 14; z += 12) {
                poseStack.pushPose();
                poseStack.translate(x / 16.0, 12.35 / 16.0, z / 16.0);
                float angle = (time * (formationRing ? 16 : 12) + phase * 57.3f) % 360;
                poseStack.mulPose(Axis.XP.rotationDegrees(z == 2 ? 6.0f : -6.0f));
                poseStack.mulPose(Axis.YP.rotationDegrees(x == z ? angle : -angle));
                propeller(poseStack, prop, packedLight);
                poseStack.popPose();
            }
        }
        poseStack.popPose();
    }

    private void renderRing(PoseStack poseStack, MultiBufferSource buffer, float time, float phase) {
        poseStack.pushPose();
        poseStack.translate(0.5, 0.06, 0.5);
        poseStack.mulPose(Axis.YP.rotationDegrees(time * 1.5f + phase * 20.0f));
        VertexConsumer ring = buffer.getBuffer(RenderType.entityTranslucentEmissive(RING));
        PoseStack.Pose pose = poseStack.last();
        float s = 0.97f;
        int[] rgb = { 255, 255, 255 };
        // 双层，正反都能看见
        ringVertices(pose, ring, -s, 0.0f, -s, -s, 0.0f, s, s, 0.0f, s, s, 0.0f, -s, rgb, 210);
        ringVertices(pose, ring, -s, 0.0f, -s, s, 0.0f, -s, s, 0.0f, s, -s, 0.0f, s, rgb, 210);
        poseStack.popPose();
    }

    private static void ringVertices(PoseStack.Pose pose, VertexConsumer consumer, float x1, float y1, float z1,
            float x2, float y2, float z2, float x3, float y3, float z3, float x4, float y4, float z4, int[] rgb,
            int alpha) {
        consumer.addVertex(pose, x1, y1, z1).setColor(rgb[0], rgb[1], rgb[2], alpha).setUv(0.0f, 0.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
        consumer.addVertex(pose, x2, y2, z2).setColor(rgb[0], rgb[1], rgb[2], alpha).setUv(0.0f, 1.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
        consumer.addVertex(pose, x3, y3, z3).setColor(rgb[0], rgb[1], rgb[2], alpha).setUv(1.0f, 1.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
        consumer.addVertex(pose, x4, y4, z4).setColor(rgb[0], rgb[1], rgb[2], alpha).setUv(1.0f, 0.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
    }

    /**
     * 彩虹保护罩：四堵墙，从层高（0.02）向下到 -SHIELD_DEPTH。颜色按时钟缓慢循环，
     * 四面相位错开 90°，形成"沿边流动"的彩虹。
     */
    private void renderShield(PoseStack poseStack, MultiBufferSource buffer, MeFlyerBlockEntity flyer, float time) {
        poseStack.pushPose();
        poseStack.translate(flyer.getShieldMinX() - flyer.getBlockPos().getX(), 0,
                flyer.getShieldMinZ() - flyer.getBlockPos().getZ());
        int w = flyer.getShieldMaxX() - flyer.getShieldMinX() + 1;
        int d = flyer.getShieldMaxZ() - flyer.getShieldMinZ() + 1;
        float top = 0.02f;
        float bottom = -FlyerRegistry.SHIELD_DEPTH;
        VertexConsumer c = buffer.getBuffer(RenderType.entityTranslucentEmissive(SHIELD, true));
        PoseStack.Pose pose = poseStack.last();

        // 北 / 南 / 西 / 东 四面（顶点顺序统一：上边两角 → 下边两角）
        shieldQuad(flyer, pose, c, 0, top, 0, w, top, 0, w, bottom, 0, 0, bottom, 0, time, 0.00f);
        shieldQuad(flyer, pose, c, 0, top, d, w, top, d, w, bottom, d, 0, bottom, d, time, 0.25f);
        shieldQuad(flyer, pose, c, 0, top, 0, 0, top, d, 0, bottom, d, 0, bottom, 0, time, 0.50f);
        shieldQuad(flyer, pose, c, w, top, 0, w, top, d, w, bottom, d, w, bottom, 0, time, 0.75f);
        poseStack.popPose();
    }

    private static void shieldQuad(MeFlyerBlockEntity flyer, PoseStack.Pose pose, VertexConsumer consumer,
            float x1, float y1, float z1, float x2, float y2, float z2,
            float x3, float y3, float z3, float x4, float y4, float z4,
            float time, float hueOffset) {
        float hue = (time * 0.004f + hueOffset) % 1.0f;
        int rgb = flyer.tint>=0 ? flyer.tint : Mth.hsvToRgb(hue, 0.75f, 1.0f);
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        int alpha = (int)(flyer.opacity*(flyer.pulse ? .7f+.3f*Mth.sin(time*.09f) : 1f));
        float u = Math.max(1f, Math.max(Math.abs(x2 - x1), Math.abs(z2 - z1)) / 3);
        float v = FlyerRegistry.SHIELD_DEPTH / 3f;
        // 正面
        shieldVertex(pose, consumer, x1, y1, z1, r, g, b, alpha, 0, 0);
        shieldVertex(pose, consumer, x2, y2, z2, r, g, b, alpha, u, 0);
        shieldVertex(pose, consumer, x3, y3, z3, r, g, b, alpha, u, v);
        shieldVertex(pose, consumer, x4, y4, z4, r, g, b, alpha, 0, v);
        // 背面（反序），保证从里外都能看见
        shieldVertex(pose, consumer, x4, y4, z4, r, g, b, alpha, 0, v);
        shieldVertex(pose, consumer, x3, y3, z3, r, g, b, alpha, u, v);
        shieldVertex(pose, consumer, x2, y2, z2, r, g, b, alpha, u, 0);
        shieldVertex(pose, consumer, x1, y1, z1, r, g, b, alpha, 0, 0);
    }

    private static void shieldVertex(PoseStack.Pose pose, VertexConsumer consumer, float x, float y, float z,
            int r, int g, int b, int a, float u, float v) {
        consumer.addVertex(pose, x, y, z).setColor(r, g, b, a).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
    }

    private void propeller(PoseStack poseStack, VertexConsumer consumer, int light) {
        PoseStack.Pose pose = poseStack.last();
        float half = 0.27f;
        int r = (propellerTint >> 16) & 0xFF;
        int g = (propellerTint >> 8) & 0xFF;
        int b = propellerTint & 0xFF;
        consumer.addVertex(pose, -half, 0, -half).setColor(r, g, b, 255).setUv(0, 0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 1, 0);
        consumer.addVertex(pose, -half, 0, half).setColor(r, g, b, 255).setUv(0, 1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 1, 0);
        consumer.addVertex(pose, half, 0, half).setColor(r, g, b, 255).setUv(1, 1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 1, 0);
        consumer.addVertex(pose, half, 0, -half).setColor(r, g, b, 255).setUv(1, 0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 1, 0);
    }

}
