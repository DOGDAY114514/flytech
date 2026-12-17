package com.flytech.client;

import com.flytech.blockentity.StatusControllerBlockEntity;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;

public final class Projection implements BlockEntityRenderer<StatusControllerBlockEntity> {
    static void beam(PoseStack stack,VertexConsumer lines,float x,float y,float z,float dx,float dy,float dz,int rgb,int alpha) {
        float len=(float)Math.sqrt(dx*dx+dy*dy+dz*dz);
        if (len<.0001) return;
        var pose=stack.last();
        for (int j=0;j<2;j++) lines.addVertex(pose,x+dx*j,y+dy*j,z+dz*j)
                .setColor(rgb>>16&255,rgb>>8&255,rgb&255,alpha).setNormal(pose,dx/len,dy/len,dz/len);
    }
    @Override public void render(StatusControllerBlockEntity sc,float dt,PoseStack s,MultiBufferSource buffers,int light,int overlay) {
        if (sc.hologram.length==0) return;
        int x=Integer.MAX_VALUE,z=x,right=Integer.MIN_VALUE,bottom=right;
        for (long node:sc.hologram) {
            var p=BlockPos.of(node);
            x=Math.min(x,p.getX()); z=Math.min(z,p.getZ()); right=Math.max(right,p.getX()); bottom=Math.max(bottom,p.getZ());
        }
        float scale=.79f/Math.max(1,Math.max(right-x,bottom-z));
        float time=sc.getLevel().getGameTime()+dt;
        s.pushPose();
        s.translate(.5,1.37+.035*Math.sin(time*.065),.5);
        s.mulPose(Axis.YP.rotation(time*.015f));
        s.mulPose(Axis.XP.rotation(.25f));
        var v=buffers.getBuffer(RenderType.lines());
        for (int i=-3;i<=3;i++) {
            beam(s,v,-.43f,0,i*.14f,.86f,0,0,0x47cffa,96);
            beam(s,v,i*.14f,0,-.43f,0,0,.86f,0x47cffa,96);
        }
        for (long node:sc.hologram) {
            var p=BlockPos.of(node);
            float a=(p.getX()-(x+right)*.5f)*scale,b=(p.getZ()-(z+bottom)*.5f)*scale;
            beam(s,v,0,.11f,0,a,0,b,0xb97cff,228);
            LevelRenderer.renderLineBox(s,v,a-.035,.02,b-.035,a+.035,.14,b+.035,.32f,.96f,1f,.96f);
            beam(s,v,a,0,b,-a,-.31f,-b,0x64ddff,84);
        }
        s.popPose();
    }
}
