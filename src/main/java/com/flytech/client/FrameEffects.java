package com.flytech.client;

import com.flytech.block.StarGlass;
import com.flytech.blockentity.FleetMachine;
import com.flytech.logic.IndustrialFrame;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import java.util.*;

final class FrameEffects {
    static int quality=2;
    private record Burst(long time,ListTag parts){}
    private static final Map<BlockPos,Burst> bursts=new LinkedHashMap<>();
    static void start(CompoundTag data){
        var world=Minecraft.getInstance().level;if(world==null||quality==0)return;
        if(bursts.size()>=32)bursts.remove(bursts.keySet().iterator().next());
        bursts.put(BlockPos.of(data.getLong("frameFx")),new Burst(world.getGameTime(),data.getList("sample",10)));
    }
    static void draw(FleetMachine m,PoseStack p,MultiBufferSource b,BlockRenderDispatcher blocks){
        var plan=IndustrialFrame.plan(m.kind);if(plan==null)return;
        var base=m.getBlockPos();var level=m.getLevel();var fx=bursts.get(base);
        if(fx!=null){
            long age=level.getGameTime()-fx.time();
            if(age<0||age>55)bursts.remove(base);
            else for(int i=0;i<fx.parts().size();i+=4-quality){
                var t=fx.parts().getCompound(i);var q=BlockPos.of(t.getLong("pos"));
                double a=(age-i%19)/36.0;if(a<=0||a>=1)continue;
                p.pushPose();p.translate(q.getX()*a+.25,q.getY()*a+3*Math.sin(a*Math.PI),q.getZ()*a+.25);p.scale(.52f,.52f,.52f);
                blocks.renderSingleBlock((t.getBoolean("glass")?StarGlass.GLASS.get():StarGlass.CASING.get()).defaultBlockState(),p,b,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY);p.popPose();
            }
        }
        var player=Minecraft.getInstance().player;
        if(m.active||player==null||!player.isShiftKeyDown()||player.distanceToSqr(base.getCenter())>2304)return;
        var missing=new ArrayList<IndustrialFrame.Part>();
        var face=b.getBuffer(RenderType.debugQuads());
        for(var q:plan.parts()){
            var at=base.offset(q.x(),q.y(),q.z());if(!level.isLoaded(at))continue;
            var state=level.getBlockState(at);if(state.is(q.glass()?StarGlass.GLASS.get():StarGlass.CASING.get()))continue;
            missing.add(q);
            if(state.isAir())for(int j=0;j<4;j++)face.addVertex(p.last().pose(),q.x()+(j==1||j==2?1:0),q.y()+.02f,q.z()+(j>=2?1:0)).setColor(62,209,255,48);
            if(missing.size()>=quality*150)break;
        }
        var lines=b.getBuffer(RenderType.lines());
        for(var q:missing){
            int color=level.isEmptyBlock(base.offset(q.x(),q.y(),q.z()))?(q.glass()?0x59efff:0xff647a):0xff2a29;
            for(int j=0;j<4;j++){
                float a=j%2,d=j/2;
                Projection.beam(p,lines,q.x(),q.y()+a,q.z()+d,1,0,0,color,158);
                Projection.beam(p,lines,q.x()+a,q.y(),q.z()+d,0,1,0,color,158);
                Projection.beam(p,lines,q.x()+a,q.y()+d,q.z(),0,0,1,color,158);
            }
        }
    }
}
