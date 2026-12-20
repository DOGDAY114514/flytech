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
        if (m.plant!=null)field(m,t,p,b,blocks);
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
    private static void field(FleetMachine m,float t,PoseStack p,MultiBufferSource b,BlockRenderDispatcher blocks){
        int radius=com.flytech.logic.Structure.radius(m.kind);
        boolean sun=m.kind.equals("artificial_sun")||m.kind.equals("dyson_sphere");
        int c=sun?0xffb845:m.kind.equals("void_rift")?0xe180ff:0x74edff;
        var lines=b.getBuffer(RenderType.lines());
        p.pushPose();
        float size=radius>0?radius:.56f;
        if(radius>0){
            for(int i=0;i<4;i++){
                p.mulPose(Axis.YP.rotationDegrees(90));
                Projection.beam(p,lines,-2,-.62f,-2,4,0,0,c,206);
                Projection.beam(p,lines,-2,-.62f,-2,0,2,0,c,206);
                Projection.beam(p,lines,-2,1.38f,-2,4,0,0,c,206);
                Projection.beam(p,lines,-2,1.38f,-2,2,size,2,c,118);
            }
        }
        if(m.kind.equals("space_elevator")){
            for(int j=0;j<6;j++){
                p.mulPose(Axis.YP.rotationDegrees(60));
                Projection.beam(p,lines,9,0,0,0,255,0,c,188);
                Projection.beam(p,lines,9,(t*.43f)%248,0,0,7,0,0xffffff,255);
            }
            for(int j=0;j<=16;j++)ring(p,lines,j*15.9f,10,0,t,c,155);
        }
        p.translate(0,size+.24,0);
        p.mulPose(Axis.YP.rotation(t*.009f));
        for(int j=0;j<(radius>0?7:2);j++){
            p.pushPose();p.mulPose(Axis.YP.rotationDegrees(j*50));
            p.mulPose(Axis.XP.rotationDegrees(21+j*24));
            ring(p,lines,0,size*(1-j*.034f),j,t,c,174);
            p.popPose();
        }
        if(sun){
            for(int j=-8;j<=8;j++){
                float y=j/9f;
                ring(p,lines,y*size*.64f,size*.64f*(float)Math.sqrt(1-y*y),j,t,j%2==0?0xff6a24:0xffed9e,230);
            }
            for(int i=0;i<48;i++){
                p.mulPose(Axis.YP.rotationDegrees(7.5f));
                Projection.beam(p,lines,size*.64f,0,0,size*(.14f+.08f*(float)Math.sin(i*5+t*.1)),0,0,0xff962b,175);
            }
        }
        p.mulPose(Axis.XP.rotationDegrees(35));p.mulPose(Axis.YP.rotation(t*.032f));
        float s=size*(sun?.67f:.46f);
        p.scale(s,s,s);p.translate(-.5,-.5,-.5);
        blocks.renderSingleBlock((sun?net.minecraft.world.level.block.Blocks.SHROOMLIGHT:com.flytech.block.StarGlass.GLASS.get()).defaultBlockState(),p,b,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY);
        p.popPose();
    }
    private static void ring(PoseStack p,com.mojang.blaze3d.vertex.VertexConsumer lines,float y,float r,int j,float t,int c,int alpha){
        int steps=r>2?80:24;
        for(int i=0;i<steps;i++){
            double a=i*2*Math.PI/steps,d=a+2*Math.PI/steps;
            boolean flash=Math.floorMod(i+j*7-(int)(t*.45),steps)<4;
            Projection.beam(p,lines,r*(float)Math.cos(a),y,r*(float)Math.sin(a),
                    r*(float)(Math.cos(d)-Math.cos(a)),0,r*(float)(Math.sin(d)-Math.sin(a)),
                    flash?0xffffff:c,flash?255:alpha);
        }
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
