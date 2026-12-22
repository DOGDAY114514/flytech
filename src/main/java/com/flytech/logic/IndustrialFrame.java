package com.flytech.logic;

import java.util.*;
import static java.lang.Math.*;

/** Shared voxel plans for server validation, construction and the in-game guide. Y zero is the cable deck. */
public final class IndustrialFrame {
    public record Part(int x,int y,int z,boolean glass) {}
    public record Plan(List<Part> parts,int width,int height,int depth,int glass) {
        public String dimensions(){return width+"×"+height+"×"+depth;}
        public int casing(){return parts.size()-glass;}
    }
    private record Point(int x,int y,int z) {}
    private final Map<Point,Boolean> voxels=new LinkedHashMap<>();
    private static final Map<String,Plan> PLANS=new LinkedHashMap<>();
    static {
        for(String id:List.of("legacy","quantum_matrix","fusion_reactor","void_rift","space_elevator",
                "artificial_sun","dimension_core","dyson_sphere","quantum_copier","universal_factory","black_hole","infinite_core","star_dock","terraformer","star_gate"))PLANS.put(id,new IndustrialFrame().build(id));
    }
    public static Plan plan(String id){return PLANS.get(id);}
    private void put(double x,double y,double z,boolean glass){
        voxels.merge(new Point((int)round(x),(int)round(y),(int)round(z)),glass,Boolean::logicalOr);
    }
    private void beam(int x,int y,int z,int u,int v,int w){
        int length=max(1,max(abs(u-x),max(abs(v-y),abs(w-z))));
        for(int i=0;i<=length;i++)put(x+(u-x)*i/(double)length,y+(v-y)*i/(double)length,z+(w-z)*i/(double)length,false);
    }
    // Tilt a hoop about its local X axis, then turn it about world Y.
    private void hoop(double r,int y,double tilt,double yaw){
        double a=toRadians(tilt),b=toRadians(yaw);
        int steps=(int)ceil(r*24);
        for(int i=0;i<steps;i++){
            double t=2*PI*i/steps,x=r*cos(t),z=r*sin(t)*cos(a);
            put(x*cos(b)-z*sin(b),y+r*sin(t)*sin(a),x*sin(b)+z*cos(b),false);
        }
    }
    private void square(int r,int y){
        for(int s:new int[]{-1,1}){
            beam(-r,y,s*r,r,y,s*r);beam(s*r,y,-r,s*r,y,r);
        }
    }
    private void columns(int radius,int y,int top){
        for(int x:new int[]{-radius,radius})for(int z:new int[]{-radius,radius}){
            beam(x,y,z,x,top,z);put(x,top,z,true);
        }
    }
    private void crown(int r,int y,int count,int height){
        for(int i=0;i<count;i++){
            double a=2*PI*i/count;
            int x=(int)round(r*cos(a)),z=(int)round(r*sin(a));
            beam(x,y,z,x,y+height,z);put(x,y+height,z,true);
        }
    }
    private Plan build(String id){
        for(int x:new int[]{-2,2})for(int z:new int[]{-2,2}){
            put(x,0,z,true);put(x,2,z,true);
            if(!id.equals("legacy"))put(x,1,z,false);
        }
        if(!id.equals("legacy"))square(2,2);
        switch(id){
            case "quantum_matrix" -> {
                for(int y:new int[]{2,4,10,12})square(7,y);
                columns(7,2,12);columns(3,2,10);square(3,10);
                for(int s:new int[]{-1,1})for(int k=-5;k<=5;k+=2){
                    beam(k,4,s*7,k,10,s*7);beam(s*7,4,k,s*7,10,k);
                    put(k,7,s*7,true);put(s*7,7,k,true);
                }
                for(int y=4;y<=8;y+=2)square(3,y);
                for(int x:new int[]{-1,1})for(int z:new int[]{-1,1})beam(x*2,2,z*2,x*7,2,z*7);
            }
            case "fusion_reactor" -> {
                for(int y:new int[]{4,10})hoop(9,y,0,0);
                for(int r:new int[]{6,12})hoop(r,7,0,0);
                for(int i=0;i<12;i++){
                    double a=i*PI/6;
                    for(int j=0;j<80;j++){
                        double t=j*PI/40,r=9+3*cos(t);
                        put(r*cos(a),7+3*sin(t),r*sin(a),j==20);
                    }
                }
                crown(9,2,12,2);hoop(9,2,0,0);
                for(int s:new int[]{1,-1})beam(s*2,2,0,s*9,2,0);
            }
            case "void_rift" -> {
                for(int z:new int[]{-2,2})for(int r:new int[]{11,13}){
                    for(int j=0;j<360;j++){double a=toRadians(j);put(r*cos(a),15+r*sin(a),z,false);}
                }
                for(int i=0;i<16;i++){
                    double a=i*PI/8;int x=(int)round(13*cos(a)),y=15+(int)round(13*sin(a));
                    beam(x,y,-3,x,y,3);put(x,y,-3,true);put(x,y,3,true);
                }
                for(int s:new int[]{-1,1}){
                    beam(s*15,1,0,s*15,15,0);beam(s*15,15,0,s*13,15,0);
                    for(int z:new int[]{-2,2})beam(0,2,z,s*15,2,z);
                    beam(s*15,2,-4,s*15,2,4);
                }
            }
            case "space_elevator" -> {
                columns(3,2,64);square(3,2);
                for(int y=2;y<=62;y+=10){
                    int r=y==2||y==62?8:5;
                    square(r,y);square(3,y);
                    for(int x:new int[]{-1,1})for(int z:new int[]{-1,1}){
                        beam(x*3,y,z*3,x*r,y,z*r);put(x*r,y,z*r,true);
                        if(y<62)beam(x*3,y,z*3,z*3,y+10,-x*3);
                    }
                }
                for(int s:new int[]{-1,1})beam(s*2,2,0,s*3,2,0);
                square(3,64);hoop(8,63,0,0);
            }
            case "artificial_sun" -> {
                hoop(16,18,90,0);hoop(16,18,90,90);
                for(int a:new int[]{0,90})hoop(15,18,45,a);
                hoop(16,18,0,0);crown(16,18,16,2);
                for(int r:new int[]{4,7,10})hoop(r,2,0,0);
                for(int s:new int[]{-1,1}){
                    beam(0,2,0,s*10,2,0);beam(0,2,0,0,2,s*10);
                    beam(s*10,2,0,s*16,18,0);beam(0,2,s*10,0,18,s*16);
                }
            }
            case "dimension_core" -> {
                for(int a:new int[]{0,60,120}){
                    hoop(14,16,90,a);hoop(13,16,90,a);
                }
                for(int y:new int[]{2,25})hoop(18,y,0,0);
                crown(18,2,12,23);hoop(7,16,0,0);
                for(int i=0;i<6;i++){
                    double a=i*PI/3;
                    int x=(int)round(18*cos(a)),z=(int)round(18*sin(a));
                    beam(0,2,0,x,2,z);beam(x,16,z,(int)round(7*cos(a)),16,(int)round(7*sin(a)));
                }
            }
            case "quantum_copier" -> {
                for(int y:new int[]{2,6,18,24})hoop(15,y,0,0);
                crown(15,2,8,22);columns(5,2,20);square(5,20);
                for(int y=3;y<24;y++)for(int k:new int[]{-1,1})put(k*9*cos(y*.28),y,k*9*sin(y*.28),y%4==0);
            }
            case "universal_factory" -> {
                for(int y:new int[]{2,5,21,24})square(20,y);
                columns(20,2,24);columns(10,2,21);square(10,21);
                for(int i=-15;i<=15;i+=5)for(int s:new int[]{-1,1}){
                    beam(i,5,20*s,i,21,20*s);beam(20*s,5,i,20*s,21,i);
                    put(i,13,20*s,true);put(20*s,13,i,true);
                    beam(i,24,20*s,i,24,10*s);
                }
            }
            case "black_hole" -> {
                for(int i=0;i<180;i+=45)hoop(32,32,90,i);
                for(int r=26;r<=32;r+=2)hoop(r,32,12,0);
                crown(30,32,24,3);hoop(8,2,0,0);
                // Keep the controller, its cable ports and a walk-in gap clear at the south pole.
                voxels.keySet().removeIf(v->v.y()<2&&abs(v.x())<=1&&abs(v.z())<=1);
            }
            case "infinite_core" -> {
                for(int i=2;i<=10;i+=2){square(i,2);square(i,20);columns(i,2,20);}
                for(int y=5;y<=17;y+=3){square(10,y);crown(7,y,8,1);hoop(7,y,0,0);}
            }
            case "star_dock" -> {
                for(int s:new int[]{-1,1}){
                    for(int y:new int[]{2,8,42,48})beam(-64,y,s*32,64,y,s*32);
                    for(int x=-64;x<=64;x+=16){
                        beam(x,2,s*32,x,48,s*32);beam(x,48,s*32,x,48,s*12);beam(x,48,s*12,x,41,s*12);
                        put(x,41,s*12,true);beam(x,2,s*32,x,2,0);
                    }
                }
            }
            case "terraformer" -> {
                for(int y:new int[]{2,5})square(24,y);
                columns(24,2,10);columns(4,2,34);square(4,34);
                for(int y:new int[]{10,20,30}){hoop(34-y,y,0,0);crown(34-y,y,12,2);}
                for(int x:new int[]{-1,1})for(int z:new int[]{-1,1})beam(x*24,10,z*24,x*4,34,z*4);
            }
            case "star_gate" -> {
                for(int z:new int[]{-3,0,3})for(int r:new int[]{23,25})for(int i=0;i<640;i++){
                    double a=i*PI/320;put(r*cos(a),29+r*sin(a),z,false);
                }
                for(int j=0;j<18;j++){
                    double a=j*PI/9;int x=(int)round(24*cos(a)),y=29+(int)round(24*sin(a));
                    beam(x,y,-4,x,y,4);put(x,y,4,true);put(x,y,-4,true);
                }
                for(int x:new int[]{-12,12}){beam(x,2,-7,x,2,7);beam(x,2,0,x,9,0);}
                beam(-12,2,0,12,2,0);
            }
            case "dyson_sphere" -> {
                for(int a=0;a<180;a+=30)hoop(24,26,90,a);
                for(int h:new int[]{-20,-14,-7,0,7,14,20})hoop(sqrt(576-h*h),26+h,0,0);
                for(int band:new int[]{-1,1})for(int i=0;i<24;i++){
                    double a=i*PI/12;
                    for(int h=1;h<=6;h++)for(int j=-1;j<=1;j++){
                        double r=sqrt(576-h*h),b=a+j/24d;
                        put(r*cos(b),26+band*h,r*sin(b),j==0&&h==4);
                    }
                }
                hoop(8,2,0,0);crown(8,2,12,2);
                for(int s:new int[]{-1,1}){beam(0,2,0,s*8,2,0);beam(0,2,0,0,2,s*8);}
            }
        }
        var out=new ArrayList<Part>();int x=0,y=0,z=0,glass=0;
        for(var entry:voxels.entrySet()){
            var p=entry.getKey();boolean g=entry.getValue();
            out.add(new Part(p.x,p.y,p.z,g));if(g)glass++;
            x=max(x,abs(p.x));y=max(y,p.y);z=max(z,abs(p.z));
        }
        out.sort(Comparator.comparingInt(Part::y));
        return new Plan(List.copyOf(out),2*x+1,y+1,2*z+1,glass);
    }
}
