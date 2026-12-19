package com.flytech.client;

import com.flytech.FlyTech;
import com.flytech.blockentity.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;

final class FlightEffects {
    private static final ResourceLocation TRACE=ResourceLocation.parse("flytech:textures/block/light_cyan.png");
    static void connected(BlockEntity be,PoseStack p,MultiBufferSource b) {
        var l=be.getLevel();
        var at=be.getBlockPos();
        for (var side:Direction.values()) {
            if (!l.getBlockState(at.relative(side)).is(be.getBlockState().getBlock())) continue;
            p.pushPose();
            p.translate(.5,.5,.5);
            p.mulPose(side.getRotation());
            var v=b.getBuffer(RenderType.entityCutoutNoCull(TRACE));
            for (int turn=0;turn<4;turn++) {
                p.mulPose(Axis.YP.rotationDegrees(90));
                for(int i=0;i<4;i++){
                    float u=(i==0||i==3)?0:1, w=i<2?0:1;
                    v.addVertex(p.last(),(u-.5f)*.065f,.25f+.25f*w,.502f)
                            .setColor(210,225,255,255).setUv(u,w).setOverlay(OverlayTexture.NO_OVERLAY)
                            .setLight(LightTexture.FULL_BRIGHT).setNormal(p.last(),0,0,1);
                }
            }
            p.popPose();
        }
    }
    static void controller(BlockEntity be,float dt,PoseStack p,MultiBufferSource b,int light,int overlay) {
        connected(be,p,b);
        if (!(be.getLevel().getBlockEntity(be.getBlockPos().above()) instanceof MeFlyerBlockEntity f) || !f.isAnchored()) return;
        float load=f.load/15f;
        float t=be.getLevel().getGameTime()+dt;
        int rgb=load>.85f?0xff5064:load>.55f?0xffb849:0x5feaff;
        int alpha=125+(int)(105*Math.sin(t*(.08+.25*load)));
        var lines=b.getBuffer(RenderType.lines());
        p.pushPose(); p.translate(.5,.5,.5);
        for(int i=0;i<4;i++) {
            p.mulPose(Axis.YP.rotationDegrees(90));
            for(int j=0;j<=Math.ceil(load*6);j++)
                Projection.beam(p,lines,-.21f+j*.064f,-.162f,.504f,0,.324f,0,rgb,alpha);
        }
        p.popPose();
    }
    static void station(FleetMachine m,float t,PoseStack p,MultiBufferSource b,BlockRenderDispatcher blocks) {
        connected(m,p,b);
        if (m.kind.equals("hangar")) {
            var client=net.minecraft.client.Minecraft.getInstance();
            var drone=new net.minecraft.world.item.ItemStack(FlyTech.MODULES.get("logistics").get());
            for(int i=0;i<m.docked;i++) {
                p.pushPose();
                p.translate(.26+.48*(i%2),1.14,.26+.48*(i/2));
                p.scale(.36f,.36f,.36f);
                client.getItemRenderer().renderStatic(drone,net.minecraft.world.item.ItemDisplayContext.NONE,
                        LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY,p,b,m.getLevel(),i);
                p.popPose();
            }
            var lights=b.getBuffer(RenderType.lines());
            for(int i=0;i<m.chargeBars;i++)
                Projection.beam(p,lights,.15f+i*.18f,1.012f,.07f,.14f,0,0,0x47ffcd,235);
        }
        if (!m.active) return;
        p.pushPose();
        p.translate(.5,1.12,.5);
        if (m.kind.equals("portal")) {
            var lines=b.getBuffer(RenderType.lines());
            for (int j=0;j<3;j++) {
                float h=(t*.035f+j*.64f)%1.92f;
                for (int i=0;i<4;i++) {
                    p.mulPose(Axis.YP.rotationDegrees(90));
                    Projection.beam(p,lines,-.44f,h,.44f,.88f,0,0,0xb47cff,210);
                }
            }
        }
        if (m.kind.equals("projector") && m.hologram.length>0) {
            int w=1,h=1,d=1;
            for(int i=0;i<m.hologram.length;i+=2){
                int n=m.hologram[i]; w=Math.max(w,n%64+1); h=Math.max(h,n/4096+1); d=Math.max(d,n/64%64+1);
            }
            float s=1.35f/Math.max(w,Math.max(h,d));
            p.translate(0,.22+.045*Math.sin(t*.07),0);
            p.mulPose(Axis.YP.rotation(t*.022f));
            p.scale(s,s,s); p.translate(-w*.5,0,-d*.5);
            for(int i=0;i<m.hologram.length;i+=2) {
                int n=m.hologram[i];
                p.pushPose(); p.translate(n%64,n/4096,n/64%64); p.scale(.94f,.94f,.94f);
                blocks.renderSingleBlock(Block.stateById(m.hologram[i+1]),p,b,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY);
                p.popPose();
            }
        }
        p.popPose();
    }
    static void arms(FleetMachine m,float t,PoseStack p,MultiBufferSource b,BlockRenderDispatcher blocks,int light) {
        if (!(m.kind.equals("builder") || m.kind.equals("logistics") || m.kind.equals("harvester") || m.kind.equals("fabricator"))) return;
        float reach=m.active?.27f+.16f*(float)Math.sin(t*.2f):.035f;
        for(int side:new int[]{-1,1}) {
            p.pushPose();
            p.translate(.5+side*.15,.33,.5);
            p.mulPose(Axis.ZP.rotation(side*(m.active?.26f:1.17f)));
            for(int i=0;i<2;i++) {
                p.translate(0,-reach*.5-.04,0);
                p.pushPose();
                p.scale(.09f,reach+.08f,.09f); p.translate(-.5,-.5,-.5);
                blocks.renderSingleBlock(FlyTech.MODULES.get("graphite_cable").get().defaultBlockState(),p,b,light,OverlayTexture.NO_OVERLAY);
                p.popPose();
                p.mulPose(Axis.ZP.rotation(-side*.68f));
            }
            p.popPose();
        }
    }
}
