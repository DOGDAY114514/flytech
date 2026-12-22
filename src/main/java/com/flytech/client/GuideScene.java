package com.flytech.client;

import com.flytech.item.FlightCardItem;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import static com.flytech.client.TerminalScreen.*;

/** Every frame is reconstructed from chapter time, so seeking backwards has no side effects. */
final class GuideScene extends GuideStage {
    private static final String CONTROL="fly_controller", FLY="me_flyer", STORE="graphite_storage",
        CABLE="graphite_cable", ENERGY="ae2:energy_cell", BRICK="minecraft:stone_bricks";
    private final String id;
    private final int capacity;

    GuideScene(String id,ItemStack stack){
        this.id=id;
        capacity=stack.getItem() instanceof FlightCardItem c?c.tier.perRow:0;
    }

    @Override protected void compose(){
        if(id.equals("industrial_frame")){frame("fusion_reactor");return;}
        if(com.flytech.logic.Plant.supports(id)){industrial();return;}
        if(id.equals("stellar_starglass")||id.equals("singularity_starglass")||id.equals("genesis_starglass")){starfall();return;}
        if(com.flytech.FlyTech.INDUSTRY.containsKey(id)){
            place("crystal_refinery",-1,0,0,0);place("graphite_terminal",1,0,0,1);
            item(id,-1+at(1,.95f)*2,1.7f+.2f*Mth.sin(t*5),0,25);return;
        }
        if(id.contains("starglass")) { starfall(); return; }
        switch(id){
            case "builder" -> build();
            case "hangar","wireless_interface" -> courier();
            case "mothership" -> ship();
            case "nav_marker" -> launch();
            case "portal" -> gates();
            case "projector" -> projection();
            case "recycler","stock_keeper","fabricator" -> orders();
            case "frame_selector", "me_flyer" -> corners();
            case "fly_controller", "status_controller" -> controller();
            case "power_flyer" -> power();
            case "chunk_destroyer" -> excavate();
            case "harvester" -> farm();
            case "flying_storage_bus" -> storageBus();
            case "logistics" -> logistics();
            case "spatial","quantum" -> pair();
            case "weather" -> weather();
            case "remote" -> tablet();
            case "flight_frame" -> craft();
            case "wireless","graphite_cable","graphite_terminal","graphite_storage" -> network();
            default -> { if(capacity>0) cards(); else chip(); }
        }
    }
    private void industrial(){
        if(id.startsWith("area_")){
            int n=0;
            for(int x:new int[]{-2,2})for(int z:new int[]{-1,1})drone(id,x,1,z,n++*.16f);
            if(t>.76f)outline(0,1.5f,0,4,.03f,2,ICE);
            for(int x=-1;x<=1;x++){
                if(id.equals("area_farm")){
                    place("minecraft:farmland",x,0,0,.43f+x*.1f);
                    if(t>.8f)wheat(x,0,t>2.45f?0:(int)(7*at(.8f,1.3f)));
                    if(t>2.4f)item("minecraft:wheat",x,1.75f,0,14);
                }else place(id.equals("area_builder")?BRICK:"minecraft:barrel",x,0,0,.92f+.11f*x);
            }
            place("graphite_terminal",2,0,1,1.3f);place(ENERGY,3,0,1,1.6f);
            if(t>2)tag("ME",2,2.2f,1,ICE);
        }else{
            if(com.flytech.logic.Structure.radius(id)>0){frame(id);return;}
            place(id,0,0,0,0);
            place(CABLE,1,0,0,1);place(ENERGY,2,0,0,1.24f);
            if(t>2)item("pure_starglass",0,1.8f+.2f*Mth.sin(8*t),0,22);
        }
    }
    private void frame(String kind){
        var plan=com.flytech.logic.IndustrialFrame.plan(kind);
        float scale=Math.min(5.1f/Math.max(plan.width(),plan.depth()),3.45f/plan.height());
        float zoom=1-(1-scale)*at(.45f,.5f);
        model(kind,0,0,0,zoom);
        if(t<.95f)return;
        float yLimit=at(.95f,1.15f)*plan.height();
        for(var part:plan.parts()){
            if(part.y()>yLimit)break;
            int color=part.glass()?0xff85fff5:part.y()+1>yLimit?0xff48dafa:0xff526781;
            box(part.x()*scale,(part.y()+.5f)*scale,part.z()*scale,scale,scale,scale,color);
        }
        if(t>2.1f){
            tag(plan.dimensions(),0,plan.height()*scale+.3f,0,ICE);
            float h=at(2.1f,.85f)*plan.height()*scale;
            outline(0,h,0,plan.width()*scale,.02f,plan.depth()*scale,ICE);
        }
    }
    private void starfall(){
        boolean advanced=id.startsWith("stellar_")||id.startsWith("genesis_")||id.startsWith("singularity_");
        String matrix=id.contains("budding")?id:advanced?id.replace("_starglass","_budding_starglass"):"flawless_budding_starglass";
        if(t<1) {
            for(int x=-3;x<=3;x++) for(int z=-2;z<=2;z++) {
                int d=x*x+z*z;
                if(d<=10) place(d<3?"starglass_block":"starglass_meteorite",x,d>6?0:-.8f,z,.035f*d);
            }
            place("starglass_heart",0,.2f,0,.42f);
            place(matrix,-1,.2f,0,.5f);
            place("starglass_cluster",-1,1.2f,0,.64f);
            return;
        }
        place(matrix,-1,0,0,1);
        place("ae2:growth_accelerator",-2,0,0,1.1f);
        String[] stages={"small_starglass_bud","medium_starglass_bud","large_starglass_bud","starglass_cluster"};
        if(t<2.28f)model(stages[Math.clamp((int)((t-1.2f)*4.5f),0,3)],-1,1,0,at(1.2f,.12f));
        if(t>2 && t<2.4f)item("minecraft:iron_pickaxe",-.2f,2-at(2,.3f)*.57f,0,23);
        if(t>=2.28f){
            float f=at(2.28f,.48f);
            item(advanced?matrix.replace("_budding_","_"):"starglass_crystal",-1+3*f,1.45f+Mth.sin(f*Mth.PI)*.57f,0,22);
            place("starglass_block",2,0,0,2.65f);
        }
    }
    private void courier(){
        place("minecraft:barrel",-2,0,0,0);
        if(t<1) item("frame_selector",-2,1.8f-at(.2f,.52f)*.65f,0,19);
        tag("A",-2,1.9f,.25f,AMBER);
        place(id,1,0,0,.65f);
        place(STORE,2,0,0,.8f);
        if(t>=1){
            float x=1-3*at(1.08f,.87f)+3*at(2.12f,.76f);
            flow(-2,1,.6f,0,at(1,.38f),ICE);
            if(id.equals("hangar"))model("logistics",x,1.55f+.09f*Mth.sin(t*11),0,.69f);
            if(t>=2)item("minecraft:carrot",x+at(2.77f,.2f),1.33f,.12f,16);
            if(t>2.72f)outline(2,0,0,1.04f,1.04f,1.04f,GREEN);
        }
    }
    private void launch(){
        place("mothership",-1.4f,0,0,0);
        place(ENERGY,-2.4f,0,0,.2f);
        place(STORE,-.4f,0,0,.4f);
        place(BRICK,2,0,0,.7f);
        float x=-1.4f+3.4f*at(2.38f,.12f);
        float y=1.18f+.87f*at(1.45f,.46f);
        if(t<1.4f) for(int z=-6;z<=6;z++){
            int w=com.flytech.logic.Airframe.beam(z*10)/7;
            for(int col=-w;col<=w;col++)
                if(t>.5f+(z+6)*.053f)
                    model(col==0?"minecraft:sea_lantern":"minecraft:polished_blackstone",x+col*.17f,y,z*.17f,.17f);
        }
        if(t>=1.4f) carrier(x,y,2.1f+1.27f*at(1.4f,.48f));
        if(t>1){
            item("nav_marker",2,1.35f-.5f*at(1,.6f),0,18);
            tag("A",2,1.58f,0,ICE);
        }
        if(t>2){
            flow(-1.4f,2,2.04f,0,at(2,.42f),FLUIX);
            outline(x,y+.38f,0,3.54f,.92f,1.54f,ICE);
        }
    }
    private void ship(){
        float x=-1.25f+2.5f*at(2,.87f);
        tower(x-1,0,0,0);
        place(id,x,0,0,.22f);
        place("hangar",x+1,0,0,.5f);
        if(t>=1){
            outline(x,0,0,3.1f,2.15f,1.1f,t<2?AMBER:ICE);
            if(t<2)item("frame_selector",x-1+2*at(1,.8f),.25f+1.65f*at(1,.8f),.6f,18);
            else tag("+8 X",x+.53f,1.6f,0,GREEN);
        }
    }
    private void gates(){
        for(int x:new int[]{-2,2}){
            place(id,x,0,0,x<0?0:.4f);
            if(t>.82f)tag("#71 / 03",x,2.52f,0,ICE);
            if(t>=1)outline(x,1,0,.89f,1.4f*at(1,.6f),.89f,FLUIX);
        }
        if(t>=2){
            float k=at(2,.82f);
            flow(-2,2,1.1f,0,k,FLUIX);
            item("minecraft:leather_boots",k<.5f?-2:2,1.36f+.53f*Mth.sin(k*Mth.PI),0,20);
        }
    }
    private void projection(){
        for(int i=0;i<3;i++)block(BRICK,-2+i%2,i/2,0);
        place(id,1.5f,0,0,.7f);
        if(t<2)outline(-1.5f,0,0,2.05f,2.05f,1.05f,AMBER);
        if(t>=1 && t<2)item("frame_selector",-1+2.5f*at(1,.75f),1.4f,0,18);
        if(t>=2){
            float a=(t-2)*4;
            for(int i=0;i<3;i++){
                float q=(i%2-.5f)*.42f;
                model(BRICK,1.5f+q*Mth.cos(a),1.26f+i/2*.42f,q*Mth.sin(a),.39f*at(2,.25f));
            }
        }
    }
    private void orders(){
        boolean trash=id.equals("recycler"), auto=id.equals("fabricator");
        place(STORE,-2,0,0,0);
        if(trash)place(id,0,0,0,.5f); else drone(id,0,0,0,.55f);
        if(auto)drone("builder",2,0,0,.24f);
        else place("minecraft:barrel",2,0,0,.34f);
        item(trash?"minecraft:iron_ingot":"minecraft:iron_block",-2,1.49f,0,18);
        if(t>1){
            tag(auto?"ME CPU":trash?"73 → 64":"48 / 64",0,1.88f,0,ICE);
            flow(-2,0,.5f,0,at(1,.6f),ICE);
        }
        if(t>=2){
            float k=at(2,.79f);
            float x=(auto?2:-2)*k;
            item("minecraft:iron_block",x,1.42f+.4f*Mth.sin(k*Mth.PI),.24f,18);
            if(k>.9f){
                if(auto)block("minecraft:iron_block",3,0,0);
                else tag(trash?"9 → 1":"64 / 64",-2,2.1f,0,GREEN);
            }
        }
    }
    private void tower(float x,float y,float z,float start){
        place(CONTROL,x,y,z,start);
        drone(FLY,x,y+1,z,start+.2f);
    }
    private void bind(float x,float y,float z,float start){
        if(t<start)return;
        float k=at(start,.45f);
        if(k<1)item("remote",x-1.1f+k,y+.8f-.5f*k,z,18);
        if(k>.65f)tag("#71",x,y+.38f,z,FLUIX);
    }
    private void build(){
        int i=0;
        for(int y=0;y<2;y++)for(int x=-1;x<=1;x++){
            String material=y==1 && x==0?"minecraft:sea_lantern":BRICK;
            block(material,x-2,y,0);
            float start=2+i++*.133f;
            float k=at(start,.18f);
            if(k>0)model(material,Mth.lerp(k,0,x+2),Mth.lerp(k,1.7f,y)+.4f*Mth.sin(k*Mth.PI),0,.28f+.72f*k);
        }
        if(t<1.18f) {
            float k=at(.22f,.5f);
            outline(-3+k,.01f,0,1.03f+k*2,1.02f+k,1.03f,AMBER);
            tag("A",-3,.65f,.55f,AMBER);
            if(k>.85f)tag("B",-1,1.75f,.55f,AMBER);
            item("frame_selector",-2.47f+2*k,.54f+k,.68f,17);
        }
        place(STORE,0,0,-1,1);
        drone("builder",0,0,0,1.15f);
        if(t>1.3f && t<2) {
            flow(-1,0,1.18f,.58f,at(1.3f,.36f),ICE);
            label("import",0,2.1f,0,ICE);
            outline(0,.01f,0,1.06f,1.02f,1.06f,ICE);
        }
        if(t>1.56f)outline(2,.02f,0,3.07f,2.04f,1.07f,GREEN);
        if(t>=2){
            label("source",-2,2.54f,0,AMBER);
            label("copy",2,2.54f,0,GREEN);
        }
    }
    private void corners(){
        boolean select=id.equals("frame_selector");
        if(!select){
            if(t<=2.6f)tower(-2,0,-1,0);
            bind(-2,1.95f,-1,1);
        }else{
            float k=at(.23f,.48f),y=at(1,.52f);
            block(BRICK,-2,0,-1);block(BRICK,2,0,1);
            outline(-2+2*k,1.02f+y,-1+k,1+4*k,.04f,1+2*k,AMBER);
            if(t<1) {
                item("frame_selector",-2+4*k,1.6f,-1+2*k,18);
                tag("A",-2,1.55f,-1,AMBER);
                if(k>.85f)tag("B",2,1.55f,1,AMBER);
            }else if(t<2)tag(y>.5f?"Y + 1":"Y",0,1.45f+y,0,AMBER);
        }
        float lift=select?0:at(2.6f,.34f)*.35f;
        if(!select && lift>0)tower(-2,lift,-1,-1);
        int i=0;
        for(int z:new int[]{-1,1})for(int x:new int[]{-2,2}){
            if(!select&&x==-2&&z==-1)continue;
            float start=1.76f+.14f*i++;
            if(select && t>=start && x*z<0)model("minecraft:smooth_stone",x,0,z,at(start,.15f));
            tower(x,select?.98f:lift,z,start);
        }
        if(t>=2.48f)outline(0,.06f,0,4.08f,(select?2.4f:1.4f)+lift,2.08f,ICE);
    }
    private void controller(){
        if(id.equals(CONTROL)){
            place(CONTROL,0,0,0,0);
            drone(FLY,0,1,0,1);
            if(t<1)outline(0,0,0,1.04f,1.04f,1.04f,FLUIX);
            place(ENERGY,-2,0,0,2);
            place(CABLE,-1,0,0,2.2f);
            if(t>2.35f)flow(-2,0,1.12f,0,at(2.35f,.34f),FLUIX);
        }else{
            float lift=at(2,.64f);
            tower(-1,lift,0,-1);tower(1,lift,0,-1);
            block(id,0,0,1);
            if(t<1)bind(0,1,1,0);
            if(t>=1&&t<2)item("flight_card_ii",0,2.1f-at(1,.72f)*1.4f,1,19);
            if(t>=2)tag("Y + 1",0,1.5f+lift,1,ICE);
        }
    }
    private void power(){
        for(int x:new int[]{-2,2}){
            place(CONTROL,x,1,0,0);
            drone(id,x,0,0,.26f);
            block(ENERGY,x+x/2,0,0);
        }
        if(t>=1)tag("#71   1",-2,2.31f,0,AMBER);
        if(t>=1.6f)tag("#71   2",2,2.31f,0,GREEN);
        if(t>=2)flow(-1.5f,1.5f,.5f,0,at(2,.43f),AMBER);
    }
    private void excavate(){
        place("chunk_destroyer",0,1,0,0);
        place(CABLE,1,1,0,.2f);place(STORE,2,1,0,.38f);place(ENERGY,3,1,0,.56f);
        int i=0;
        for(int z=-1;z<=1;z++)for(int x=-1;x<=1;x++){
            float k=at(2+i++*.087f,.22f);
            String ore=(x+z)%2==0?"minecraft:iron_ore":"minecraft:stone";
            if(k<1)model(ore,x,0,z,1-k);
            if(k>0&&k<1)model(ore,Mth.lerp(k,x,2),.3f+1.5f*k,Mth.lerp(k,z,0),.25f);
        }
        if(t>=1)outline(0,.01f,0,3.06f,1.02f,3.06f,t<2?RED:AMBER);
        if(t>=1&&t<2)tag("20 s",0,2.36f,0,RED);
        if(t>=2)label("stop",0,2.3f,0,AMBER);
    }
    private void farm(){
        block(STORE,2,0,0);block(CABLE,1,0,0);
        int i=0;
        for(int z=-1;z<=1;z++)for(int x=-2;x<=0;x++){
            block("minecraft:farmland",x,0,z);
            float start=2+i*.083f;
            float k=at(start,.28f);
            float growth=at(i++*.055f,.45f);
            wheat(x,z,k>0?0:Math.round(7*growth));
            if(k>0 && k<1)item("minecraft:wheat",Mth.lerp(k,x,2),1.25f+.74f*Mth.sin(k*Mth.PI),z*(1-k),13);
        }
        drone("harvester",-1,1.86f,0,1);
        if(t>=1.28f)outline(-1,.96f,0,3.02f,.08f,3.02f,GREEN);
    }
    private void storageBus(){
        int i=0;
        for(int z:new int[]{-1,1})for(int x:new int[]{-2,2})
            drone(id,x,1,z,.14f*i++);
        if(t>.65f)outline(0,1.5f,0,4,.035f,2,t<2?AMBER:ICE);
        place("minecraft:barrel",-1,0,0,1);
        place("minecraft:barrel",0,0,0,1.19f);
        place("minecraft:barrel",1,0,0,1.38f);
        if(t>=1.55f)outline(0,.02f,0,3.1f,1.05f,1.1f,GREEN);
        place("graphite_terminal",2,0,1,1.86f);
        place(ENERGY,3,0,1,2);
        if(t>2){
            float k=.5f-.5f*Mth.cos((t-2)*2*Mth.PI);
            item("minecraft:diamond",-1+3*k,1.2f+Mth.sin(k*Mth.PI),k,19);
            tag("ME",2,2.2f,1,ICE);
        }
    }
    private void logistics(){
        place("minecraft:barrel",-1,0,0,0);
        if(t<1)item("minecraft:iron_ingot",-1,1.8f-at(.3f,.5f),0,16);
        drone(id,-1,1,0,1);
        if(t>.15f&&t<1)label("container",-1,2.21f,0,FLUIX);
        if(t>1.25f&&t<2)label("above",-1,2.4f,0,ICE);
        if(t>=2)label("into",2,2.1f,0,GREEN);
        place("wireless",1,0,0,1.3f);place(STORE,2,0,0,1.54f);
        if(t>=2){
            flow(-1,2,1.32f,0,1,ICE);
            float k=(t-2)*2%1;
            item(t<2.5f?"minecraft:iron_ingot":"minecraft:gold_ingot",-1+3*k,1.7f-.6f*k+.53f*Mth.sin(k*Mth.PI),0,16);
        }
    }
    private void pair(){
        boolean space=id.equals("spatial");
        for(int x:new int[]{-2,2}){
            for(int i=-1;i<2;i++)block(x<0?"minecraft:grass_block":space?"minecraft:netherrack":"minecraft:stone_bricks",x+i,0,0);
            drone(id,x,1,0,x<0?.0f:1.1f);
            if(t>(x<0?1:1.35f))tag("#71 / 03",x,2.35f,0,FLUIX);
        }
        if(t>2) {
            flow(-2,2,1.43f,0,at(2,.27f),FLUIX);
            item(space?"minecraft:ender_pearl":"minecraft:diamond",-2+4*at(2.2f,.6f),1.77f,.4f,16);
        }
    }
    private void weather(){
        for(int x=-2;x<=2;x++)block("minecraft:grass_block",x,0,0);
        drone(id,0,1,0,1);
        if(t>=1&&t<2)bind(0,1.9f,0,1);
        if(t>=2)outline(0,.02f,0,4.9f,2.14f,2.9f,ICE);
        for(int i=0;i<29;i++){
            float x=(i*17%29-14)/4.6f,y=2.78f-(t*4+i*.371f)%1*2.6f;
            if(t<2||Math.abs(x)>2.45f||y>2.24f)
                box(x,y,(i*7%11-5)*.23f,.033f,.26f,.033f,ICE);
        }
    }
    private void tablet(){
        block("graphite_terminal",1,0,0);
        float k=at(2,.55f);
        item("remote",-1+2*k,1.35f-.5f*k,0,28);
        if(t>=1)tag("#71",-1+2*k,2.35f-.4f*k,0,FLUIX);
        if(k>.7f)outline(1,.01f,0,1.05f,1.04f,1.05f,GREEN);
    }
    private void network(){
        if(id.contains("starglass")) { starfall(); return; }
        switch(id){
            case "wireless" -> {
                tower(-2,0,0,0);
                place(id,1,0,0,1);
                if(t>1.22f)flow(-2,1,1.25f,0,at(1.22f,.45f),ICE);
                place(STORE,2,0,0,2);
                if(t>2.25f)outline(1.5f,0,0,2.08f,1.04f,1.04f,GREEN);
            }
            case "graphite_cable" -> {
                tower(-2,0,0,0);
                for(int i=0;i<3;i++)place(CABLE,i-1,0,0,1+i*.21f);
                place("graphite_terminal",2,0,0,2);
                if(t>=2.15f)flow(-2,2,1.14f,0,at(2.15f,.57f),FLUIX);
            }
            case "graphite_storage" -> {
                place("wireless",-1,0,0,0);
                place(STORE,0,0,0,.33f);
                if(t>=1&&t<2){
                    item("minecraft:iron_ingot",-.3f,2-at(1,.42f)*1.22f,0,16);
                    item("minecraft:water_bucket",.3f,2-at(1.42f,.42f)*1.22f,0,16);
                }
                place("graphite_terminal",1,0,0,2);
                if(t>=2.25f)item("minecraft:iron_ingot",at(2.25f,.48f),1.32f,0,16);
            }
            default -> {
                place(STORE,-1,0,0,0);place(CABLE,0,0,0,.2f);place(id,1,0,0,.4f);
                if(t>=1) {
                    float k=at(1.2f,.56f)-at(2.25f,.56f);
                    item("minecraft:iron_ingot",1-2*k,1.48f,0,18);
                    if(t>=2)tag("iron_ingot",1,2.32f,0,ICE);
                }
            }
        }
    }
    private void craft(){
        if(t<1.26f){
            for(int x=-1;x<=1;x++)for(int y=0;y<3;y++){
                float k=at(1,.26f);
                if((x==0||y==1)&&t>(y*3+x+1)*.065f)item(x==0&&y==1?"minecraft:copper_ingot":"minecraft:iron_ingot",
                        x*(1-k),1.39f+(y-1)*.94f*(1-k),0,14);
            }
        }else {
            item("flight_frame",0,1.25f,0,24);
            tag("x4",0,2.17f,0,GREEN);
            place(CONTROL,-2,0,0,2);
            if(t>2.3f)item("remote",2,at(2.3f,.34f),0,24);
        }
    }
    private void cards(){
        place("status_controller",0,0,0,0);
        if(t>=1) {
            String[] ranks={"ii","iii","iv","v","vi"};
            for(int i=0;i<5;i++){
                String rank="flight_card_"+ranks[i];
                float k=at(1+.15f*i,.22f);
                if(k>0)item(rank,(i-2)*1.12f,2.15f-.65f*k,0,15);
                if(rank.equals(id))break;
            }
        }
        if(t>=2)tag("x"+capacity,0,2.52f,0,GREEN);
    }
    private void chip(){
        String device=switch(id){
            case "chip_range","chip_silk","chip_fortune" -> "harvester";
            case "chip_filter" -> "logistics";
            case "chip_wireless" -> STORE;
            case "chip_dimension" -> "quantum";
            case "chip_efficiency" -> FLY;
            case "chip_loader" -> "wireless";
            default -> "builder";
        };
        float x=id.equals("chip_dimension")?-2:0;
        if(device.equals(STORE)||device.equals("wireless"))block(device,x,0,0);
        else drone(device,x,id.equals("chip_dimension")?1:.6f,0,-1);
        float k=at(1,.64f);
        if(k<1)item(id,x-1.1f*(1-k),2.04f-k,0,21);
        if(id.equals("chip_dimension")){
            drone(device,2,1,0,-1);
            if(k<1)item(id,3.1f-1.1f*k,2.04f-k,0,21);
        }
        if(t>=1.55f&&t<2)outline(x,.01f,0,1.2f,1.58f,1.2f,GREEN);
        if(t<2)return;
        float u=at(2,.68f);
        if(id.contains("starglass")) { starfall(); return; }
        switch(id){
            case "chip_silk","chip_fortune" -> {
                model("minecraft:diamond_ore",-2,0,0,1-u);
                if(id.equals("chip_silk"))model("minecraft:diamond_ore",-2+4*u,1.1f-u,0,u);
                else for(int i=0;i<3;i++)item("minecraft:diamond",-2+(3.1f+.82f*i)*u,1.36f-.76f*u,.65f,13);
            }
            case "chip_speed" -> {for(int i=0;i<4;i++)place(BRICK,i%2+1,i/2,0,2+.13f*i);}
            case "chip_range","chip_loader" -> {
                outline(0,0,0,2.5f,.06f,1.4f,FLUIX);
                if(id.equals("chip_range")){
                    outline(0,0,0,2.5f+2.3f*u,.09f,1.4f+1.28f*u,ICE);
                    tag(u<.5f?"9x9":"17x17",0,2.04f,0,ICE);
                }else outline(2.5f*u,.02f,0,2.5f,.06f,1.4f,GREEN);
            }
            case "chip_repair" -> {
                for(int i=1;i<=3;i++)if(i!=2)block(BRICK,i,0,0);
                outline(2,0,0,1.05f,1.05f,1.05f,GREEN);place(BRICK,2,0,0,2.42f);
            }
            case "chip_filter" -> {
                item("minecraft:coal",-2,.65f,0,16);
                item("minecraft:iron_ingot",-2+4*u,1.62f,.3f,16);
                block(STORE,2,0,0);
            }
            case "chip_wireless" -> {tower(-2,0,0,1.96f);flow(-2,0,1.22f,0,u,ICE);}
            case "chip_dimension" -> {
                block("minecraft:grass_block",-2,0,0);block("minecraft:netherrack",2,0,0);
                flow(-2,2,1.5f,0,u,FLUIX);
            }
            case "chip_redstone" -> {
                place("minecraft:redstone_block",-1,0,0,2);
                place(BRICK,1,0,0,2.4f);place(BRICK,2,0,0,2.67f);
            }
            case "chip_efficiency" -> {
                box(0,.14f,.6f,4-u*2,.25f,.22f,GREEN);
                tag(u<.5f?"100% AE":"50% AE",0,2.08f,0,GREEN);
            }
        }
    }
}
