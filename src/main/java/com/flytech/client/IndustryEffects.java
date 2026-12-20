package com.flytech.client;

import com.flytech.FlyTech;
import com.flytech.block.StarGlass;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.phys.AABB;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import java.util.ArrayDeque;

/** Each server pulse is two endpoints. Animate the rings, travelling packets and bloom locally. */
@EventBusSubscriber(modid=FlyTech.MOD_ID,value=Dist.CLIENT)
final class IndustryEffects {
    private static final int[] COLORS={0xff862c,0xff4268,0x904bff,0x28ffa1,0xffba47,0x32c6ff,0x58edff};
    private static final double TAU=Math.PI*2;
    private record Pulse(Vec3 end,Vec3 start,int mode,long time) {}
    private static final ArrayDeque<Pulse> pulses=new ArrayDeque<>();
    static void receive(CompoundTag tag) {
        var world=Minecraft.getInstance().level;
        int mode=tag.getInt("industryFx");
        if(world==null || mode<0 || mode>=COLORS.length || !world.dimension().location().toString().equals(tag.getString("dim"))) return;
        var end=BlockPos.of(tag.getLong("end")).getCenter();
        var start=BlockPos.of(tag.getLong("start")).getCenter();
        if(pulses.size()>=32) pulses.removeFirst();
        pulses.add(new Pulse(end,start,mode,world.getGameTime()));
        for(int i=0;i<12;i++) {
            double a=i*TAU/12;
            world.addParticle(switch(mode) {
                case 0,1 -> ParticleTypes.ELECTRIC_SPARK;
                case 2 -> ParticleTypes.REVERSE_PORTAL;
                case 3 -> ParticleTypes.HAPPY_VILLAGER;
                default -> ParticleTypes.END_ROD;
            },end.x+.52*Math.cos(a),end.y+.55,end.z+.52*Math.sin(a),.09*Math.cos(a),.14,.09*Math.sin(a));
        }
    }
    @SubscribeEvent public static void unload(net.neoforged.neoforge.event.level.LevelEvent.Unload event) {
        if(event.getLevel().isClientSide()) pulses.clear();
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES || pulses.isEmpty()) return;
        var mc=Minecraft.getInstance();
        if(mc.level==null) return;
        long now=mc.level.getGameTime();
        pulses.removeIf(p->now-p.time>24 || now<p.time);
        if(pulses.isEmpty()) return;
        var buffers=mc.renderBuffers().bufferSource();
        var vertex=buffers.getBuffer(RenderType.lightning());
        var camera=event.getCamera().getPosition();
        var pose=event.getPoseStack();
        for(var pulse:pulses) {
            Vec3 d=pulse.end.subtract(camera);
            if(d.lengthSqr()>512*512 && pulse.start.distanceToSqr(camera)>300*300) continue;
            float t=now-pulse.time+event.getPartialTick().getGameTimeDeltaPartialTick(false);
            double life=switch(pulse.mode) { case 4,5 -> 11; case 0,1 -> 16; default -> 24; };
            if(t>=life) continue;
            pose.pushPose();
            pose.translate(d.x,d.y,d.z);
            var effect=new IndustryEffects(vertex,pose.last().pose(),camera.subtract(pulse.end),
                    COLORS[pulse.mode],Math.min(1,(life-t)/6));
            effect.draw(pulse.mode,pulse.start.subtract(pulse.end),t,t/life);
            pose.popPose();
        }
        buffers.endBatch(RenderType.lightning());
    }
    private final VertexConsumer out;
    private final Matrix4f matrix;
    private final Vec3 eye;
    private final int tint;
    private final double fade;
    private IndustryEffects(VertexConsumer out,Matrix4f matrix,Vec3 eye,int tint,double fade) {
        this.out=out; this.matrix=matrix; this.eye=eye; this.tint=tint; this.fade=fade;
    }
    private void point(Vec3 p,int color,int alpha) {
        out.addVertex(matrix,(float)p.x,(float)p.y,(float)p.z)
                .setColor(color>>16&255,color>>8&255,color&255,(int)(alpha*fade));
    }
    private void ray(Vec3 a,Vec3 b,double width,int color,int alpha) {
        var side=eye.subtract(a).cross(b.subtract(a)).normalize().scale(width);
        point(a.add(side),color,alpha); point(a.subtract(side),color,alpha);
        point(b.subtract(side),color,alpha); point(b.add(side),color,alpha);
    }
    private Vec3 polar(Vec3 center,double r,double angle) {
        return center.add(r*Math.cos(angle),0,r*Math.sin(angle));
    }
    private void ring(Vec3 center,double r,double angle,boolean broken,double width) {
        for(int i=0;i<48;i++) {
            if(broken && i%8>=5) continue;
            double a=angle+i*TAU/48;
            var from=polar(center,r,a); var to=polar(center,r,a+TAU/48);
            ray(from,to,width,tint,220);
            ray(from,to,width*2.6,tint,36);
            if(broken && i%8==0) ray(from,polar(center,r*.78,a),width,0xefffff,230);
        }
    }
    private void cube(Vec3 center,double r,double angle) {
        Vec3[] v=new Vec3[8];
        for(int i=0;i<8;i++) {
            v[i]=center.add(new Vec3((i&1)==0?-r:r,(i&2)==0?-r:r,(i&4)==0?-r:r).yRot((float)angle));
            for(int k=1;k<=4;k*=2) if((i&k)!=0) ray(v[i],v[i^k],r*.045,tint,240);
        }
    }
    private void crystal(Vec3 center,double r,double time) {
        var top=center.add(0,r*1.6,0);
        var bottom=center.add(0,-r*1.6,0);
        for(int i=0;i<6;i++) {
            double angle=time*.13+TAU*i/6;
            var a=polar(center,r,angle);
            var b=polar(center,r,angle+TAU/6);
            ray(a,top,r*.032,0xf4ddff,245);
            ray(a,bottom,r*.028,tint,215);
            ray(a,b,r*.028,0xc294ff,234);
            point(a,tint,74); point(top,0xffdfff,153); point(b,tint,56); point(bottom,tint,112);
            point(bottom,tint,112); point(b,tint,56); point(top,0xffdfff,153); point(a,tint,74);
        }
    }
    /** A lone heart has a small halo. Three glass blocks focus the light into a sky lens. */
    static final class StarLens implements BlockEntityRenderer<StarGlass.Lens> {
        @Override public int getViewDistance() { return 128; }
        @Override public AABB getRenderBoundingBox(StarGlass.Lens lens) {
            return new AABB(lens.getBlockPos()).inflate(4,0,4).expandTowards(0,20,0);
        }
        @Override public void render(StarGlass.Lens lens,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay) {
            var level=lens.getLevel();
            if(level==null) return;
            var pos=lens.getBlockPos();
            var eye=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(pos.getCenter());
            double time=(level.getGameTime()%24000+partial)*TAU/240;
            boolean focus=level.canSeeSky(pos.above());
            for(int i=1;focus && i<=3;i++) focus=level.getBlockState(pos.below(i)).is(StarGlass.GLASS.get());
            pose.pushPose();
            pose.translate(.5,.5,.5);
            var v=buffers.getBuffer(RenderType.lightning());
            var a=new IndustryEffects(v,pose.last().pose(),eye,0x45edff,.83);
            var b=new IndustryEffects(v,pose.last().pose(),eye,0x9e64ff,.85);
            var center=new Vec3(0,.14*Math.sin(3*time),0);
            a.ring(center,.92,time,true,.018);
            b.ring(center.scale(-1),.76,-time*2,true,.014);
            if(focus) {
                var top=new Vec3(0,16+Math.sin(time*2),0);
                a.ray(Vec3.ZERO,top,.035,0xf0ffff,239);
                a.ray(Vec3.ZERO,top,.105,a.tint,140);
                b.ray(Vec3.ZERO,top,.31,b.tint,62);
                b.ray(Vec3.ZERO,top,.64,b.tint,22);
                var gem=new Vec3(0,8.5+.42*Math.sin(2*time),0);
                b.crystal(gem,1.44,time*5);
                a.ring(gem,2.44,time,true,.052);
                b.ring(gem,2.84,-time*.5,true,.064);
                for(int strand=0;strand<3;strand++) {
                    Vec3 prev=Vec3.ZERO;
                    for(int j=1;j<=44;j++) {
                        double t=j/44.;
                        var point=a.polar(top.scale(t),Math.sin(t*Math.PI)*1.77,TAU*strand/3+time*2+t*TAU*1.45);
                        a.ray(prev,point,.026,strand==0?0xf5c2ff:a.tint,130);
                        prev=point;
                    }
                }
            }
            pose.popPose();
        }
    }
    private void draw(int mode,Vec3 emitter,double time,double u) {
        boolean mining=mode<2, small=emitter.length()<6;
        double size=small?1:3;
        Vec3 base=Vec3.ZERO;
        if(mining) {
            ring(emitter,4.2,-time*.15,true,.14);
            ring(emitter,2.6,time*.31,false,.08);
            for(int i=0;i<6;i++) ray(polar(emitter,2.6,i*TAU/6+time*.12),emitter.scale(.93),.08,tint,165);
            ring(base,1+5*u,time*.13,true,.085);
        } else if(mode==4) {
            cube(base,.515,0);
            ring(base.add(0,u-.5,0),.81,-time*.2,true,.035);
        } else if(mode==3) {
            for(int i=0;i<2;i++) {
                Vec3 prev=base;
                for(int j=0;j<=24;j++) {
                    double f=j/24.;
                    var v=polar(emitter.scale(f),size*.52,time*.23+f*TAU+i*Math.PI);
                    if(j>0) ray(prev,v,.035*size,tint,210);
                    if(j%4==0) ray(v,emitter.scale(f),.017*size,0xdbfffe,150);
                    prev=v;
                }
            }
        } else {
            if(mode==2) {
                crystal(emitter.scale(.5),size*.47,time);
                ring(emitter.scale(.5),size*.86,-time*.08,true,.085);
            } else {
                cube(emitter.scale(.5),size*.34,time*.14);
                if(mode==6) {
                    cube(emitter.scale(.5),size*.5,-time*.06);
                    ring(emitter.scale(u),size*.65,time*.12,true,.06);
                }
            }
        }
        ring(base.add(0,.08,0),size,time*.13,true,size*.038);
        ring(base.add(0,.15,0),size*.69,-time*.18,false,size*.017);
        double w=mining?.17+.14*Math.sin(u*Math.PI):size*.035;
        ray(base,emitter,w*.58,0xfffaff,242);
        ray(base,emitter,w*1.4,tint,160);
        ray(base,emitter,w*2.4,tint,64);
        ray(base,emitter,w*4,tint,26);
        for(int i=0;i<5;i++) {
            double f=(u+i*.2)%1;
            var packet=emitter.scale(mode==4 || mining?1-f:f);
            double angle=i*TAU/5+time*.14;
            ray(polar(packet,size*.48,angle),polar(packet.add(emitter.scale(.08)),size*.48,angle),w*.32,0xeaffff,200);
        }
    }
}
