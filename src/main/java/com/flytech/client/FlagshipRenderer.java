package com.flytech.client;

import com.flytech.logic.Flagship;
import com.flytech.logic.Interceptor;
import com.flytech.logic.Factory;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.client.model.pipeline.VertexConsumerWrapper;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

public final class FlagshipRenderer extends EntityRenderer<Flagship> {
    private static final ResourceLocation BODY=ResourceLocation.parse("flytech:textures/entity/carrier.png");
    public FlagshipRenderer(EntityRendererProvider.Context context) { super(context); shadowRadius=3; }
    @Override public ResourceLocation getTextureLocation(Flagship ship) { return BODY; }
    private static final int DARK=0x232e3d, PLATE=0x59687b, SEAM=0x111323,
            CYAN=0x61faff, VIOLET=0xc78aff, GLASS=0x15354a;
    @Override public void render(Flagship ship,float yaw,float dt,PoseStack p,MultiBufferSource b,int light) {
        var mc=Minecraft.getInstance();
        boolean inside=mc.player!=null && ship.hasPassenger(mc.player) && mc.options.getCameraType().isFirstPerson();
        p.pushPose();
        p.mulPose(Axis.YP.rotationDegrees(-yaw));
        var mesh=new Hull(p,b.getBuffer(RenderType.entityCutoutNoCull(BODY)),light);
        float t=ship.tickCount+dt;
        p.translate(0,0,ship.extra()*.5);
        carrier(mesh,t,inside,ship.extra(),ship);
        for(var f:ship.layout()) {
            boolean active=ship.installed(f);
            double x=f.x,z=bay(f,ship.extra());
            if(active)for(int i=0;i<3;i++)mesh.box(x,41.6+i*.35,z-4.4+((t*.12+i*3)%9),7,.10,.23,i==1?CYAN:VIOLET);
            mesh.box(x,40.28,z,10,.49,10,SEAM);
            mesh.box(x,40.65,z,9.2,.25,9.2,PLATE);
            for(int side:new int[]{-1,1}) {
                int ring=active?CYAN:VIOLET;
                mesh.box(x+side*4.32,40.87,z,.32,.27,8.92,ring);
                mesh.box(x,40.87,z+side*4.32,8.92,.27,.32,ring);
                for(int k:new int[]{1,-1}) {
                    mesh.box(x+side*4.35,41.56,z+k*4.35,.83,1.97,.83,DARK);
                    mesh.box(x+side*4.35,42.62,z+k*4.35,.54,.25,.54,ring);
                }
            }
            if(!active) mesh.box(x,41.65+5.7*(.5+.5*Math.sin(t*.07+f.z)),z+3.55,7.8,.07,.12,VIOLET);
        }
        for(var f:ship.layout()) {
            boolean active=ship.installed(f);
            p.pushPose();
            p.translate(f.x,active?44.34:44.8+.42*Math.sin(t*.075+f.z),bay(f,ship.extra()));
            if(!active) p.mulPose(Axis.YP.rotationDegrees(t*.75f));
            p.scale(7,7,7);
            MultiBufferSource hologram=ignored->new VertexConsumerWrapper(b.getBuffer(RenderType.entityTranslucent(TextureAtlas.LOCATION_BLOCKS))) {
                @Override public VertexConsumer setColor(int r,int g,int blue,int a) {
                    return super.setColor(72+r/3,128+g/2,255,119);
                }
            };
            mc.getItemRenderer().renderStatic(new ItemStack(f.item()),ItemDisplayContext.NONE,active?light:LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY,p,active?b:hologram,ship.level(),0);
            p.popPose();
        }
        p.popPose();
    }
    static void preview(PoseStack pose,MultiBufferSource buffers,float time) {
        var mesh=new Hull(pose,buffers.getBuffer(RenderType.entityCutoutNoCull(BODY)),LightTexture.FULL_BRIGHT);
        carrier(mesh,time,false,0,null);
    }
    private static double bay(Factory f,int extra) {
        return f.z==-118?f.z-extra:f.z;
    }
    // +Z is forward, -X is starboard. Insert new hangar bays just aft of the island.
    private static final int NAVY=0x252f3d, STEEL=0x818f9e, RIM=0xbcc6cc, GREY=0x596879,
            DECK=0x505b69, RUNWAY=0x424e5c, WHITE=0xfff9dc, GOLD=0xfdb33d, BOOT=0x822f32;
    private static final int[] SIDES={-1,1};
    private static double top(double z) {
        return Flagship.deckHeight(z);
    }
    private static void carrier(Hull h,float t,boolean inside,int extra,Flagship ship) {
        // Stations are (distance, deck half-width, hangar width, waterline width,
        // keel rise, longitudinal rake). Plating flares out over the waterline.
        double[][] stations={
            {-192-extra,25,22,14,11,6},{-188-extra,28,24,17,9,4},
            {-145-extra,31,26,21,3,0},{-132-extra,43,29,23,1,0},
            {-123-extra,45,31,24,0,0},{-87-extra,46,32,25,0,0},
            {-87,46,32,25,0,0},{-73,46,32,25,0,0},{-12,46,32,25,0,0},
            {50,46,31,24,0,0},{72,45,30,23,0,0},{94,34,28,21,0,0},
            {124,30,25,17,0,0},{144,27.5,22,13,0,0},
            {156,26,20,10,0,-2},{168,24.5,17,7,0,-6},
            {180,23,13,4,0,-12},{190,22,9,1.4,1,-18},{192,21,7,.7,2,-19}};
        for(int i=1;i<stations.length;i++) {
            var a=stations[i-1]; var b=stations[i];
            if(b[0]<=a[0]) continue;
            for(int side:SIDES) plate(h,a,b,side,i==1,i==stations.length-1);
        }
        flightDeck(h,t,extra);
        for(int side:SIDES) {
            // Under-deck galleries, aircraft lifts, access bays and tie-downs.
            for(int z=-108-extra;z<=75;z+=8) {
                h.box(side*34,34.4,z,5.5,5.4,7.84,GREY);
                h.box(side*36.8,34.2,z,.22,2.8,6.9,NAVY);
                h.box(side*36.97,34.3,z,.14,.55,5.6,GLASS);
                h.box(side*37.1,34.32,z,.18,.39,1.83,(z&16)==0?CYAN:RIM);
                h.box(side*40,36.8,z,7.5,1.2,1.6,STEEL);
                h.turn(0,0,-side*35,side*37.4,33.7,z+3.4);
                h.box(0,0,0,1.35,11,1.1,GREY); h.end();
            }
            for(int z:new int[]{-111-extra,-52,16,57}) gallery(h,side,z);
            for(int z=-76;z<=46;z+=5) {
                h.box(side*28,18.4,z,2.1,1.2,2.1,SEAM);
                h.box(side*29.12,18.4,z,.18,.73,1.43,z%3==0?CYAN:GLASS);
            }
            for(int z:new int[]{-129-extra,-82,0,69}) {
                h.box(side*46.3,37,z,7.6,2.25,10,GREY);
                h.box(side*46.3,38.3,z,7.8,.6,10.3,STEEL);
                h.box(side*47,39,z,4.8,1.2,5.7,NAVY);
                h.box(side*47,40.4,z,3.7,2.7,4.4,RIM);
                h.box(side*47,42,z,2.45,.7,3.1,STEEL);
                h.box(side*47,40.1,z,3.85,.54,4.5,GLASS);
            }
            // Below the waterline, four separate lift ducts and a propeller shaft.
            for(int z:new int[]{-112-extra,-57,10,80}) {
                h.box(side*17,5.1,z,8,3.1,18,BOOT);
                h.box(side*17,3.5,z,7.2,.7,15.8,NAVY);
                for(int k=-3;k<=3;k++) h.box(side*17,3.1,z+2*k,5.8,.25,.8,k%3==0?CYAN:GLASS);
            }
            h.box(side*11,8,-166-extra,2.6,2.5,29,NAVY);
            h.turn(0,0,side*t*3,side*11,8,-181-extra);
            h.box(0,0,0,2.6,2.6,3.3,GREY);
            for(int j=0;j<5;j++) {
                h.turn(0,19,j*72,0,0,0);
                h.box(0,3.6,0,1.65,4.8,.56,0xbb9657);h.end();
            }
            h.end();
        }
        if(ship!=null){
            double pulse=.5+.5*Math.sin(t*.16);
            for(int side:new int[]{-1,1})for(int z:new int[]{-100-extra,0,95}){
                for(int i=0;i<4;i++)h.box(side*18,2-i*1.15,z,14-i*2,1.15,20-i*3,i==3?CYAN:i%2==0?SEAM:RIM);
                for(int i=0;i<5;i++)h.box(side*18,-3-i*1.1-pulse,z,5-i,.41,7-i,i%2==0?VIOLET:CYAN);
                if(ship.position().distanceToSqr(ship.xo,ship.yo,ship.zo)>.001)h.box(side*18,-3,z-8,2,1,18+8*pulse,VIOLET);
            }
            if(ship.satellite()){
                h.turn(t*.85f,0,0,0,102,0);
                h.box(86,0,0,3,3,4,RIM);
                h.box(86,0,0,18,.5,3.3,GLASS);
                h.box(86,1.6,0,1.6,.5,1.6,CYAN);h.end();
            }
        }
        stern(h,extra);
        island(h,t,inside);
        int index=0;
        for(var spot:Interceptor.spots(extra,ship!=null&&ship.expanded())) {
            if(ship==null || !ship.deployed(index)) jet(h,spot.x(),spot.z(),spot.scale(),spot.angle());
            index++;
        }
        // Rotating lift beacon below the keel follows the entity centre.
        for(int j=0;j<2;j++) for(int i=0;i<16;i++) {
            h.turn(i*22.5f+t*(j==0?1:-1),0,0,0,.55,-extra*.5);
            h.box(0,0,6+2*j,1.91,.42,.61,j==1?VIOLET:CYAN); h.end();
        }
    }
    private static double[][] section(double[] a,int side) {
        double z=a[0],w=a[1],hangar=a[2],b=a[3],k=a[4],r=a[5],y=top(z);
        return new double[][]{
            {0,y,z},{side*w,y,z},{side*(w+.28),y-.64,z},{side*w,y-2.6,z},
            {side*(w-1),y-3.1,z},{side*hangar,y-3.1,z},
            {side*hangar,30,z+r*.23},{side*(hangar-.2),25,z+r*.46},
            {side*(b+.25*(hangar-b)),14+k*.75,z+r*.79},
            {side*b,8+k,z+r},{side*b*.98,7+k,z+r},
            {side*b*.83,3.3+k,z+r},{side*b*.57,1+k,z+r},{0,1+k,z+r}};
    }
    private static final int[] BANDS={DECK,RIM,STEEL,NAVY,0x323c48,0x384758,GREY,0x697989,0x5d6c7c,
            0x151b26,BOOT,0x67272c,0x402029};
    private static void plate(Hull h,double[] a,double[] b,int side,boolean aft,boolean fore) {
        var left=section(a,side); var right=section(b,side);
        for(int i=0;i<BANDS.length;i++) {
            h.face(BANDS[i],side,left[i],right[i],right[i+1],left[i+1]);
            if(aft || fore) {
                var edge=aft?left:right;
                var v=edge[i]; var u=edge[i+1];
                if(i!=0 && v[1]!=u[1]) h.face(BANDS[i],(aft?1:-1)*side,
                        new double[]{0,v[1],v[2]},v,u,new double[]{0,u[1],u[2]});
            }
        }
        double z=a[0],end=b[0],w=a[1],next=b[1];
        h.stripe(side*(w-1.55),z,side*(next-1.55),end,.29,.09,WHITE);
        h.stripe(side*(w-.75),z,side*(next-.75),end,.36,.09,GOLD);
        for(double d=z;d<end;d+=6) {
            double f=(d-z)/(end-z), x=side*(w+f*(next-w));
            h.box(x,top(d)-.03,d,.26,1.56,.22,STEEL);
            h.box(x,top(d)+.79,d,.39,.31,.41,CYAN);
        }
        h.stripe(side*w,z,side*next,end,.2,.68,RIM);
    }
    private static void gallery(Hull h,int side,double z) {
        h.box(side*36,26,z,15,3.6,29,0x374756);
        h.box(side*37,28,z,14.4,.89,29.42,STEEL);
        h.box(side*37.2,28.6,z,13.6,.45,28.51,RIM);
        h.box(side*38,32.9,z,6.2,8.4,23,NAVY);
        h.box(side*41.2,32.6,z,.54,7.4,19,SEAM);
        for(int k:new int[]{-1,1}) {
            h.box(side*41.6,32.5,z+k*10,.91,7.8,1.6,RIM);
            h.box(side*41.8,32.5,z+k*8.8,.42,6.8,.48,CYAN);
        }
        for(int j=0;j<4;j++) h.box(side*41.5,35.6-j*.57,z,.43,.43,17,GREY);
        h.box(side*43,29.74,z,.26,.21,28,RIM);
        for(int i=-6;i<=6;i++) h.box(side*43,29.3,z+i*2,.18,1.25,.18,STEEL);
    }
    private static void stern(Hull h,int extra) {
        double z=-192-extra;
        h.box(0,27.2,z+.38,38,12,.72,NAVY);
        h.box(0,27,z-.03,34,10.8,.39,SEAM);
        h.box(0,21.3,z-.11,42,.95,.76,STEEL);
        h.box(0,33,z-.14,37,.55,.54,RIM);
        for(int s:SIDES) {
            h.box(s*18.3,27,z-.15,1.31,10.8,.54,GREY);
            h.box(s*17.27,27,z-.25,.38,9.8,.24,CYAN);
            for(int j=0;j<3;j++) h.box(s*(19+j*1.3),34.85,z-.14,.73,1.04,.36,GOLD);
        }
        for(int j=-7;j<=7;j++) h.box(j*2.13,27,z-.29,.16,9.8,.18,0x313b48);
    }
    private static void flightDeck(Hull h,float t,int extra) {
        double tail=-190-extra;
        // Angled recovery lane. Keep the centre clear of the starboard island.
        h.stripe(3,tail,21,86,25,.045,RUNWAY);
        for(int s:SIDES) {
            h.stripe(3+12*s,tail,21+12*s,86,.48,.15,WHITE);
            h.stripe(3+11*s,tail,21+11*s,86,.24,.16,GOLD);
            for(double z=tail+6;z<85;z+=8) {
                double x=3+(z-tail)*18/(86-tail)+11.53*s;
                h.box(x,40.19,z,.33,.13,1.29,CYAN);
            }
        }
        h.stripe(3,tail,21,86,.79,.18,GOLD);
        for(double z=tail;z<80;z+=10) {
            double dx=18/(86-tail);
            h.stripe(3+(z-tail)*dx,z,3+(z+5-tail)*dx,z+5,1.42,.22,WHITE);
        }
        for(int i=0;i<4;i++) {
            double z=tail+34+i*6;
            h.stripe(-10,z+1,22,z-1,.42,.3,SEAM);
            for(int side:SIDES) h.box(6+16*side,40.43,z-side,1.38,.7,1.21,STEEL);
        }
        for(int j=-4;j<=4;j++) if(j!=0) h.stripe(3+2*j,tail+3,3.4+2*j,tail+11,1.13,.29,WHITE);
        // Two forward catapults and their ski-jump, split at the same ribs as the deck.
        int[] stops={144,156,168,180,190,192};
        for(int side:SIDES) {
            double x=side*10;
            int start=side<0?2:87;
            for(int end:stops) {
                for(int edge:SIDES) h.stripe(x+edge*7.8,start,x+edge*7.8,end,.44,.26,WHITE);
                h.stripe(x,start,x,end,1.64,.25,NAVY);
                h.stripe(x,start,x,end,.5,.29,GOLD);
                start=end;
            }
            for(int k=0;k<3;k++) for(int s:SIDES)
                h.stripe(x+4*s,148+8*k,x,153+8*k,1.06,.45,WHITE);
            for(int z=96;z<188;z+=4)
                h.box(x+side*7.3,top(z)+.42,z,.51,.36,.71,(z/4+(int)(t*.26))%7==0?CYAN:RIM);
            for(int z=-72;z<72;z+=24) {
                h.stripe(side*30,z,side*44,z,.21,.08,0xb19864);
                h.stripe(side*30,z,side*30,z+19,.21,.08,0xb19864);
            }
        }
        // Deck identification stencil, read from the stern.
        double mark=tail+81;
        for(int side:SIDES) {
            h.stripe(-23.5+3.2*side,mark-6,-23.5+3.2*side,mark+6,1.52,.16,WHITE);
            h.stripe(-27.4,mark+side*6,-19.55,mark+side*6,1.6,.17,WHITE);
        }
        h.stripe(-17,mark+6,-9.6,mark+6,1.6,.17,WHITE);
        h.stripe(-10.3,mark+6,-15.4,mark-6.5,1.64,.18,WHITE);
        // Aircraft elevators, with hazard stripes and a recessed perimeter.
        for(int z:new int[]{20,53}) {
            h.box(36.5,40.07,z,17.6,.13,22,NAVY);
            h.box(36.5,40.17,z,16.8,.15,21,0x657383);
            for(int i=-4;i<=4;i++) {
                h.stripe(29, z+i*2,30,z+1+i*2,.69,.3,(i&1)==0?GOLD:WHITE);
                h.stripe(43, z+i*2,44,z+1+i*2,.69,.3,(i&1)==0?GOLD:WHITE);
            }
        }
    }
    private static void island(Hull h,float t,boolean inside) {
        // Bridge windows wrap three sides. The pilot sits just behind the forward panes.
        h.turn(0,0,0,Flagship.BRIDGE_X,40,Flagship.BRIDGE_Z);
        h.box(0,1,-23,16,2,52,NAVY);
        h.box(0,6,-23,14,10,49,GREY);
        h.box(0,12,-23,15.4,7,47,STEEL);
        h.box(0,15,-23,18.5,.9,51,NAVY);
        h.box(0,15.68,-23,18,.56,50,RIM);
        h.box(0,17.4,-23,15,3.25,46,GREY);
        h.box(0,18.69,-6,20,.58,21,STEEL);
        h.box(0,19.05,-6,19.5,.27,20,NAVY);
        h.box(0,20.48,-10,18.64,2.7,11,GLASS);
        if(!inside) h.box(0,20.48,-.33,18.64,2.7,8.4,GLASS);
        h.box(0,22.27,-6,20.4,.98,22,RIM);
        h.box(0,23,-7,17.7,.61,18,GREY);
        h.box(0,24.72,-7,15.9,3.1,16,STEEL);
        h.box(0,24.95,-6.55,16.05,1.38,16.51,GLASS);
        h.box(0,26.49,-7,17,.52,17.5,RIM);
        for(int s:SIDES) {
            h.box(s*7.7,9.8,-23,.55,1.62,40,NAVY);
            h.box(s*7.95,9.85,-25,.18,.46,29,CYAN);
            h.box(s*7.97,13,-23,.44,.62,40,GREY);
            for(int i=-4;i<=4;i++) {
                h.box(s*7.64,6.55,-23+4.6*i,.55,1.52,1.85,SEAM);
                h.box(s*7.75,17,-23+4.6*i,.74,1.11,3.15,GLASS);
            }
            for(int i=-3;i<=3;i++) {
                h.box(s*9.38,20.49,-6+3.12*i,.37,2.65,.27,RIM);
                h.box(s*9.35,20.2,-6+3.12*i,.26,.32,2.31,CYAN);
                if(!inside) h.box(i*2.9,20.48,3.96,.31,2.76,.39,RIM);
            }
            h.box(s*8.25,17.2,-35,.45,.43,17,VIOLET);
        }
        h.box(0,20,-35,14,8,22,STEEL);
        h.box(0,24,-35,15,.71,23,NAVY);
        for(int j=0;j<4;j++) {
            h.turn(0,-12,0,0,25,-32-3.2*j);
            h.box(0,0,0,10,5.1,2.8,GREY);
            h.box(0,2.57,0,9.2,.24,2.1,SEAM); h.end();
        }
        // Tapered mast, yardarms and moving radar.
        for(int i=0;i<6;i++) h.box(0,22+3*i,-21,9-i,3.1,10-i,STEEL);
        h.box(0,42,-21,1.6,17,1.8,STEEL);
        for(int i=0;i<3;i++) {
            double y=35+i*5.6;
            h.box(0,y,-21,18-i*3,.66,2.9,STEEL);
            for(int s:SIDES) {
                h.box(s*(8-i*1.5),y+.97,-21,.54,2,.54,NAVY);
                h.box(s*(8-i*1.5),y+2,-21,.66,.37,.66,CYAN);
                h.turn(0,0,s*27,-s*3,y-1.47,-21);
                h.box(0,0,0,6.38,.46,.82,GREY);h.end();
            }
        }
        h.box(0,51,-21,.9,2.1,.9,RIM);
        h.box(0,52.23,-21,1,.44,1,GOLD);
        h.turn(t*2.1f,0,0,0,42.08,-21);
        h.box(0,0,0,12,2.3,.94,NAVY);
        h.box(0,.25,.5,11.4,.48,.13,CYAN);h.end();
        for(int i:new int[]{-8,-36}) {
            double y=i==-8?27:28;
            h.box(0,y,i,2.2,4,2.2,GREY);
            h.box(0,y+2,i,4.6,2.9,4.6,RIM);
            h.box(0,y+3.8,i,3.3,1.33,3.3,WHITE);
        }
        h.end();
    }
    static final class Aircraft extends EntityRenderer<Interceptor> {
        Aircraft(EntityRendererProvider.Context context) { super(context); shadowRadius=1.9f; }
        @Override public ResourceLocation getTextureLocation(Interceptor entity) { return BODY; }
        @Override public void render(Interceptor entity,float yaw,float dt,PoseStack p,MultiBufferSource output,int light) {
            var mc=Minecraft.getInstance();
            if(mc.player!=null && entity.hasPassenger(mc.player) && mc.options.getCameraType().isFirstPerson()) return;
            p.pushPose();
            p.translate(0,2.4,0);
            p.mulPose(Axis.YP.rotationDegrees(-yaw));
            p.mulPose(Axis.XP.rotationDegrees(entity.getViewXRot(dt)));
            p.translate(0,-2.35,-3.8);
            var hull=new Hull(p,output.getBuffer(RenderType.entityCutoutNoCull(BODY)),light);
            airframe(hull,true);
            p.popPose();
        }
    }
    private static void jet(Hull h,double x,double z,float size,float yaw) {
        h.turn(yaw,0,0,x,40.4,z);
        h.pose.scale(size,size,size);
        airframe(h,false);
        h.end();
    }
    private static void airframe(Hull h,boolean flying) {
        h.box(0,1.6,0,2.71,1.75,13.3,STEEL);
        h.box(0,2,.48,2.5,1.59,11.9,RIM);
        h.box(0,1.92,7.33,1.55,1.23,3.1,RIM);
        h.box(0,1.88,9.4,.67,.51,1.33,STEEL);
        h.box(0,3,3.86,1.53,1.34,4,GLASS);
        h.box(0,3.7,4.4,1.3,.23,2.11,0x89cbe2);
        if(!flying) h.box(0,.54,5,.48,1.1,.82,SEAM);
        for(int s:SIDES) {
            h.face(RIM,s,new double[]{s,2,4},new double[]{8*s,2,-3.2},new double[]{8*s,2,-5},new double[]{s,2,-4.1});
            h.turn(-s*44,0,0,4.4*s,1.93,.34);
            h.box(0,0,0,.5,.53,10,STEEL); h.end();
            h.box(2*s,1.58,-2.4,1.73,1.36,10.54,GREY);
            h.box(2*s,1.64,-7.7,1.59,1.13,.64,NAVY);
            if(!flying) h.box(2*s,.49,-2,.78,1.2,1.1,SEAM);
            h.turn(0,22,-s*21,2.3*s,3.17,-5.8);
            h.box(0,0,0,.38,4.15,2.78,RIM);
            h.box(0,1.61,0,.52,.58,2.85,NAVY);h.end();
            h.box(3.42*s,2.13,-6.8,3.52,.29,2.51,STEEL);
            h.box(2.17*s,1.36,2.96,.51,.59,4.5,NAVY);
            h.box(2.17*s,1.36,5.26,.36,.36,.23,CYAN);
            if(flying) {
                h.box(2*s,1.62,-8.13,1.13,.81,.55,CYAN);
                h.box(2*s,1.62,-9.4,.69,.44,2.48,VIOLET);
            }
        }
    }
    private record Hull(PoseStack pose,VertexConsumer buffer,int light) {
        private static final int[][] FACES={{1,5,7,3,1,0,0},{4,0,2,6,-1,0,0},{2,3,7,6,0,1,0},
                {4,5,1,0,0,-1,0},{5,4,6,7,0,0,1},{0,1,3,2,0,0,-1}};
        // The cross section and deck strips share a tiled steel sheet. Always
        // compute normals from the actual slope, including the ski-jump.
        void face(int color,int winding,double[] a,double[] b,double[] c,double[] d) {
            if(winding<0) { var swap=b; b=d; d=swap; }
            double u=b[0]-a[0],v=b[1]-a[1],w=b[2]-a[2];
            double x=d[0]-a[0],y=d[1]-a[1],z=d[2]-a[2];
            double nx=v*z-w*y,ny=w*x-u*z,nz=u*y-v*x;
            double len=Math.sqrt(nx*nx+ny*ny+nz*nz);
            if(len<1e-7) return;
            float sx=(float)Math.sqrt(u*u+v*v+w*w)/22,sy=(float)Math.sqrt(x*x+y*y+z*z)/22;
            int rgb=color|0xff000000;
            for(int i=0;i<4;i++) {
                var q=i==0?a:i==1?b:i==2?c:d;
                buffer.addVertex(pose.last(),(float)q[0],(float)q[1],(float)q[2])
                        .setColor(rgb).setUv(i==1||i==2?sx:0,i>=2?sy:0)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                        .setNormal(pose.last(),(float)(nx/len),(float)(ny/len),(float)(nz/len));
            }
        }
        void stripe(double x,double z,double x1,double z1,double width,double offset,int color) {
            double scale=.5*width/Math.hypot(x1-x,z1-z);
            double dx=(z1-z)*scale,dz=(x-x1)*scale,y=top(z)+offset,y1=top(z1)+offset;
            face(color,1,new double[]{x-dx,y,z-dz},new double[]{x1-dx,y1,z1-dz},
                    new double[]{x1+dx,y1,z1+dz},new double[]{x+dx,y,z+dz});
        }
        void turn(float y,float x,float z,double dx,double dy,double dz) {
            pose.pushPose(); pose.translate(dx,dy,dz);
            pose.mulPose(Axis.YP.rotationDegrees(y)); pose.mulPose(Axis.XP.rotationDegrees(x)); pose.mulPose(Axis.ZP.rotationDegrees(z));
        }
        void end() { pose.popPose(); }
        void box(double x,double y,double z,double w,double h,double d,int color) {
            var transform=pose.last();
            boolean lit=color==CYAN || color==VIOLET;
            for(var face:FACES) for(int k=0;k<4;k++) {
                int v=face[k];
                buffer.addVertex(transform,(float)(x+((v&1)-.5)*w),(float)(y+((v>>1&1)-.5)*h),(float)(z+((v>>2)-.5)*d))
                    .setColor(0xff000000|color).setUv(.0625f,.0625f)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(lit?LightTexture.FULL_BRIGHT:light)
                    .setNormal(transform,face[4],face[5],face[6]);
            }
        }
    }
}
