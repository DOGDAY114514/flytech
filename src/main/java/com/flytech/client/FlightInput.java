package com.flytech.client;

import com.flytech.logic.Flagship;
import com.flytech.logic.Interceptor;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import com.flytech.net.FleetPacket;
import net.minecraft.client.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid="flytech",value=Dist.CLIENT)
public final class FlightInput {
    static final KeyMapping PANEL=new KeyMapping("key.flytech.bridge",GLFW.GLFW_KEY_V,"itemGroup.flytech");
    static final KeyMapping EXIT=new KeyMapping("key.flytech.exit",GLFW.GLFW_KEY_X,"itemGroup.flytech");
    static final KeyMapping SORTIE=new KeyMapping("key.flytech.sortie",GLFW.GLFW_KEY_H,"itemGroup.flytech");
    static final KeyMapping FASTER=new KeyMapping("key.flytech.faster",GLFW.GLFW_KEY_RIGHT_BRACKET,"itemGroup.flytech");
    static final KeyMapping SLOWER=new KeyMapping("key.flytech.slower",GLFW.GLFW_KEY_LEFT_BRACKET,"itemGroup.flytech");
    static final KeyMapping COAST=new KeyMapping("key.flytech.coast",GLFW.GLFW_KEY_I,"itemGroup.flytech");
    private static int lastBits=-1,hitTicks,flightTicks;
    private static boolean fireQueued;
    private static final DustParticleOptions AMMO=new DustParticleOptions(new Vector3f(.4f,.95f,1f),1.4f);
    static void tracer(CompoundTag data) {
        var mc=Minecraft.getInstance();
        if(mc.level==null || !(mc.level.getEntity(data.getInt("round")) instanceof Interceptor jet)) return;
        if(jet.hasPassenger(mc.player) && data.getBoolean("landed")) hitTicks=6;
        var end=new Vec3(data.getDouble("x"),data.getDouble("y"),data.getDouble("z"));
        var start=jet.position().add(0,2,0);
        var side=jet.getLookAngle().cross(new Vec3(0,1,0)).normalize().scale(2.17);
        int steps=Math.clamp((int)start.distanceTo(end),5,92);
        for(int j:new int[]{-1,1}) for(int i=0;i<steps;i++) {
            var point=start.add(side.scale(j)).lerp(end,(double)i/steps);
            mc.level.addParticle(AMMO,point.x,point.y,point.z,0,0,0);
        }
    }
    @SubscribeEvent public static void hands(RenderHandEvent e) {
        var player=Minecraft.getInstance().player;
        if(player!=null && player.getVehicle() instanceof Interceptor) e.setCanceled(true);
    }
    @SubscribeEvent public static void attack(InputEvent.InteractionKeyMappingTriggered event) {
        var mc=Minecraft.getInstance();
        if(event.isAttack() && mc.player!=null && mc.player.getVehicle() instanceof Interceptor) {
            event.setCanceled(true); event.setSwingHand(false);
            if(mc.screen==null) fireQueued=true;
        }
    }
    static void send(String s) { PacketDistributor.sendToServer(new FleetPacket.Request("air "+s)); }
    @SubscribeEvent public static void input(MovementInputUpdateEvent e) {
        if(e.getEntity().getVehicle() instanceof Flagship || e.getEntity().getVehicle() instanceof Interceptor) e.getInput().shiftKeyDown=false;
    }
    @SubscribeEvent public static void distance(CalculateDetachedCameraDistanceEvent e) {
        if(e.getCamera().getEntity()!=null && e.getCamera().getEntity().getVehicle() instanceof Flagship ship)
            e.setDistance((Flagship.LENGTH+ship.extra())*(e.isCameraFlipped()?.49f:.81f));
        else if(e.getCamera().getEntity()!=null && e.getCamera().getEntity().getVehicle() instanceof Interceptor) e.setDistance(25);
    }
    @SubscribeEvent public static void fog(ViewportEvent.RenderFog e) {
        if(e.getCamera().getEntity()!=null && e.getCamera().getEntity().getVehicle() instanceof Flagship ship
                && e.getCamera().isDetached() && e.getType()==net.minecraft.world.level.material.FogType.NONE
                && e.getMode()==net.minecraft.client.renderer.FogRenderer.FogMode.FOG_TERRAIN
                && e.getFarPlaneDistance()>48 && e.getFarPlaneDistance()<580+ship.extra()*1.6f) {
            e.setNearPlaneDistance(520+ship.extra()*1.6f); e.setFarPlaneDistance(580+ship.extra()*1.6f); e.setCanceled(true);
        }
    }
    private static Flagship last;
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var mc=Minecraft.getInstance();
        boolean exit=EXIT.consumeClick(),panel=PANEL.consumeClick();
        boolean launch=SORTIE.consumeClick(),faster=FASTER.consumeClick(),slower=SLOWER.consumeClick(),coast=COAST.consumeClick();
        if(mc.player!=null && mc.player.getVehicle() instanceof Interceptor) {
            if(++flightTicks==5) mc.gui.setOverlayMessage(net.minecraft.network.chat.Component.literal(
                    "舰载机就绪 · "+SORTIE.getTranslatedKeyMessage().getString()+" 返航 · "+EXIT.getTranslatedKeyMessage().getString()+" 弹射"),false);
            last=null;
            if(hitTicks>0) hitTicks--;
            var k=mc.options;
            boolean active=mc.screen==null && mc.isWindowActive();
            int bits=active?((k.keyUp.isDown()?1:0)|(k.keyDown.isDown()?2:0)|(k.keyLeft.isDown()?4:0)
                    |(k.keyRight.isDown()?8:0)|(k.keyJump.isDown()?16:0)|(k.keyShift.isDown()?32:0)
                    |(k.keySprint.isDown()?64:0)|(fireQueued||k.keyAttack.isDown()?128:0)):0;
            fireQueued=false;
            if(bits!=lastBits || mc.player.tickCount%2==0) send("jet "+bits);
            lastBits=bits;
            if(!active) return;
            if(exit) { send("exit"); return; }
            if(launch || panel) { send("recover"); return; }
            if(faster) send("faster");
            if(slower) send("slower");
            if(coast) send("coast");
            return;
        }
        lastBits=-1; hitTicks=0; flightTicks=0; fireQueued=false;
        if(mc.player==null || !(mc.player.getVehicle() instanceof Flagship f)) {
            last=null;
            if(panel && mc.player!=null && mc.screen==null && !mc.player.isPassenger()
                    && !mc.level.getEntitiesOfClass(Flagship.class,mc.player.getBoundingBox().inflate(512,96,512)).isEmpty())
                send("lift");
            return;
        }
        if(last!=f) {
            last=f;
            mc.gui.setOverlayMessage(net.minecraft.network.chat.Component.literal("潜行下降 · "+EXIT.getTranslatedKeyMessage().getString()+" 离舰 · F5 全舰视角"),false);
        }
        if(mc.screen!=null) return;
        if(exit) { send("exit"); return; }
        if(launch) { send("launch"); return; }
        if(panel) { send("panel"); return; }
        if(mc.player.tickCount%2==0) {
            var k=mc.options;
            send("fly "+((k.keyUp.isDown()?1:0)|(k.keyDown.isDown()?2:0)|(k.keyLeft.isDown()?4:0)
                    |(k.keyRight.isDown()?8:0)|(k.keyJump.isDown()?16:0)|(k.keyShift.isDown()?32:0)|(k.keySprint.isDown()?64:0)));
        }
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Post event) {
        var mc=Minecraft.getInstance();
        if(mc.player==null || mc.screen!=null || mc.options.hideGui) return;
        if(mc.player.getVehicle() instanceof Interceptor jet) {
            var g=event.getGuiGraphics();
            g.fill(6,6,187,62,0xd00d1120);
            g.fill(6,6,8,62,0xff65eeff);
            g.drawString(mc.font,"FT  /  舰载机    "+jet.speed()+" 格/秒",13,11,0xff96eeff,false);
            for(int i=0;i<10;i++) g.fill(13+i*17,23,28+i*17,26,i<jet.throttle()?0xff65eeff:0xff3d425a);
            g.drawString(mc.font,SLOWER.getTranslatedKeyMessage().getString()+" / "+FASTER.getTranslatedKeyMessage().getString()
                    +" 调速   "+COAST.getTranslatedKeyMessage().getString()+" 惯性 "+(jet.inertia()?"开":"关"),13,29,0xffefeaff,false);
            g.drawString(mc.font,"按住攻击键开火  ·  抢夺 50",13,40,0xffffcf8e,false);
            g.drawString(mc.font,SORTIE.getTranslatedKeyMessage().getString()+" 返航    "+EXIT.getTranslatedKeyMessage().getString()+" 弹射",13,51,0xffd5c3ff,false);
            int x=g.guiWidth()/2,y=g.guiHeight()/2,c=hitTicks>0?0xffff9755:0xff63e5fd;
            for(int i:new int[]{-1,1}) {
                g.fill(x+i*10,y-3,x+i*10+1,y+4,c);
                g.fill(x-3,y+i*10,x+4,y+i*10+1,c);
            }
            return;
        }
        if(!(mc.player.getVehicle() instanceof Flagship f)) return;
        var g=event.getGuiGraphics();
        g.fill(6,6,168,47,0xcf0c0d1b);
        g.fill(6,6,8,47,0xffb18cff);
        g.drawString(mc.font,"FT  /  "+f.blockPosition().toShortString(),13,11,0xffc9abff,false);
        g.drawString(mc.font,f.energy()+" AE",13,23,0xff69edff,false);
        g.fill(80,24,160,29,0xff313751);
        g.fill(80,24,80+80*f.energy()/65536,29,0xff69edff);
        g.drawString(mc.font,PANEL.getTranslatedKeyMessage().getString()+" 舰桥   "+EXIT.getTranslatedKeyMessage().getString()+" 离舰   "+SORTIE.getTranslatedKeyMessage().getString()+" 出击",13,35,0xffedeafa,false);
    }
}
