package com.flytech.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import static com.flytech.client.TerminalScreen.*;

/** A small orthographic stage made from baked models. Never creates a Level or ticks a machine. */
abstract class GuideStage {
    private record Callout(float x,float y,String label,int color,ItemStack item,int size) {}
    private final Map<String,BlockState> states=new HashMap<>();
    private final Map<String,ItemStack> items=new HashMap<>();
    private final ArrayList<Callout> labels=new ArrayList<>();
    private final Minecraft mc=Minecraft.getInstance();
    private GuiGraphics g;
    private int offsetX,offsetY;
    protected float t;
    protected abstract void compose();

    final void draw(GuiGraphics graphics,int width,int top,int bottom,float time,float yaw,float pitch) {
        g=graphics;
        t=time;
        labels.clear();
        var pose=g.pose();
        offsetX=Math.round(pose.last().pose().m30());
        offsetY=Math.round(pose.last().pose().m31());
        float height=bottom-top;
        float scale=Math.min((width-42)/8.6f,height/(5.4f+pitch*.042f));
        g.flush();
        RenderSystem.enableDepthTest();
        pose.pushPose();
        try {
            pose.translate(width*.5f,top+height*.5f+scale*.95f,180);
            pose.scale(scale,-scale,scale);
            pose.mulPose(Axis.XP.rotationDegrees(pitch));
            pose.mulPose(Axis.YP.rotationDegrees(yaw));
            for(int x=-3;x<=3;x++) for(int z=-1;z<=1;z++){
                int color=((x+z)&1)==0?0xFF556079:0xFF4B556D;
                box(x,-.16f,z,.985f,.32f,.985f,color);
            }
            box(0,-.4f,0,6.92f,.16f,2.92f,0xFF212638);
            for(int x:new int[]{-3,3}) for(int z:new int[]{-1,1})
                box(x,-.19f,z*1.5f,.55f,.075f,.02f,FLUIX);
            compose();
            g.bufferSource().endBatch();
        } finally {
            pose.popPose();
        }
        pose.pushPose();
        pose.translate(0,0,370);
        for(Callout c:labels){
            int x=Math.round(c.x),y=Mth.clamp(Math.round(c.y),top+10,bottom-10);
            if (!c.item.isEmpty()) {
                GuideDiagram.icon(g,c.item,x,y,c.size);
            } else {
                int half=mc.font.width(c.label)/2+4;
                cut(g,x-half,y-7,half*2+1,14,0xF0070C19);
                rect(g,x-1,y+7,3,3,c.color);
                g.drawCenteredString(mc.font,c.label,x,y-4,c.color);
            }
        }
        pose.popPose();
        g=null;
    }
    static float ease(float n) {
        float x=Mth.clamp(n,0,1);
        return x*x*(3-2*x);
    }
    float at(float start,float length) { return ease((t-start)/length); }
    private static ResourceLocation key(String name) {
        return ResourceLocation.parse(name.contains(":")?name:"flytech:"+name);
    }

    void carrier(float x,float y,float length) {
        var pose=g.pose();
        pose.pushPose();
        pose.translate(x,y,0);
        pose.mulPose(Axis.YP.rotationDegrees(78));
        float scale=length/com.flytech.logic.Flagship.LENGTH;
        pose.scale(scale,scale,scale);
        FlagshipRenderer.preview(pose,g.bufferSource(),t*20);
        pose.popPose();
    }
    void block(String name,float x,float y,float z) { model(name,x,y,z,1); }
    void place(String name,float x,float y,float z,float start) {
        float k=at(start,.19f);
        if(k>0)model(name,x,y+.62f*(1-k),z,k);
    }
    void model(String name,float x,float y,float z,float size){
        if(size<.01f)return;
        var state=states.computeIfAbsent(name,n->BuiltInRegistries.BLOCK.get(key(n)).defaultBlockState());
        render(state,x,y,z,size);
    }
    void wheat(int x,int z,int age) {
        render(Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,age),x,.94f,z,1);
    }
    private void render(BlockState state,float x,float y,float z,float size) {
        var renderer=mc.getBlockRenderer();
        var pose=g.pose();
        pose.pushPose();
        pose.translate(x,y+size*.5f,z);
        pose.scale(size,size,size);
        pose.translate(-.5f,-.5f,-.5f);
        // Flying blocks are invisible to the normal world pass. Draw their baked geometry directly.
        renderer.getModelRenderer().renderModel(pose.last(),
                g.bufferSource().getBuffer(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().contains("starglass")
                        ?RenderType.entityTranslucent(TextureAtlas.LOCATION_BLOCKS):RenderType.entityCutout(TextureAtlas.LOCATION_BLOCKS)),
                state,renderer.getBlockModel(state),1,1,1,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY,ModelData.EMPTY,null);
        pose.popPose();
    }
    void drone(String name,float x,float y,float z,float start) {
        float k=at(start,.18f);
        if(k<=0)return;
        var pose=g.pose();
        pose.pushPose();
        pose.translate(x,y+.55f*(1-k)+.05f*Mth.sin(t*15+x),z);
        pose.scale(k,k,k);
        model(name,0,0,0,1);
        for(int i:new int[]{-1,1})for(int j:new int[]{-1,1}){
            pose.pushPose();
            pose.translate(i*.375f,.78f,j*.375f);
            pose.mulPose(Axis.YP.rotationDegrees(t*1900*i*j));
            box(0,0,0,.4f,.027f,.065f,0xFFCBCDE6);
            box(0,0,0,.065f,.027f,.4f,0xFFCBCDE6);
            pose.popPose();
        }
        pose.popPose();
    }
    private void callout(String label,ItemStack stack,int size,float x,float y,float z,int color){
        var pos=g.pose().last().pose().transformPosition(new Vector3f(x,y,z));
        labels.add(new Callout(pos.x-offsetX,pos.y-offsetY,label,color,stack,size));
    }
    void item(String name,float x,float y,float z,int size){
        callout("",items.computeIfAbsent(name,n->new ItemStack(BuiltInRegistries.ITEM.get(key(n)))),size,x,y,z,TEXT);
    }
    void label(String key,float x,float y,float z,int color){
        tag(GuideScreen.tr("mark."+key).getString(),x,y,z,color);
    }
    void tag(String label,float x,float y,float z,int color){
        callout(label,ItemStack.EMPTY,0,x,y,z,color);
    }
    void outline(float x,float y,float z,float w,float h,float d,int color){
        float weight=.045f;
        for(int i:new int[]{-1,1})for(int j:new int[]{-1,1}){
            box(x,y+h*(1+i)/2,z+d*j/2,w,weight,weight,color);
            box(x+w*i/2,y+h/2,z+d*j/2,weight,h,weight,color);
            box(x+w*i/2,y+h*(1+j)/2,z,weight,weight,d,color);
        }
    }
    void flow(float x1,float x2,float y,float z,float progress,int color) {
        float end=Mth.lerp(progress,x1,x2);
        box((x1+end)/2,y,z,Math.abs(end-x1),.04f,.04f,color);
        for(int j=0;j<3;j++){
            float u=(t*2+j/3f)%1;
            box(Mth.lerp(u,x1,end),y,z,.15f,.12f,.12f,TEXT);
        }
    }
    void box(float x,float y,float z,float w,float h,float d,int color){
        var m=g.pose().last().pose();
        var v=g.bufferSource().getBuffer(RenderType.gui());
        for(int[] face:QUADS)for(int i:face) {
            v.addVertex(m,x+((i&1)==0?-w:w)*.5f,y+((i&2)==0?-h:h)*.5f,
                z+((i&4)==0?-d:d)*.5f).setColor(face==TOP?color:face==FRONT?shade(color,80):shade(color,62));
        }
    }
    private static int shade(int rgb,int percent){
        return 0xFF000000|(((rgb>>16&255)*percent/100)<<16)|(((rgb>>8&255)*percent/100)<<8)|(rgb&255)*percent/100;
    }
    private static final int[] TOP={2,6,7,3}, FRONT={4,5,7,6};
    private static final int[][] QUADS={TOP,FRONT,{0,2,3,1},{0,1,5,4},{0,4,6,2},{1,3,7,5}};
}
