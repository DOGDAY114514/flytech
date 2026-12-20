// Run with Node.js 22+ to regenerate the Starfall resources.
import {readFileSync,mkdirSync} from "node:fs";
import {dirname} from "node:path";
import {writeFileSync} from "node:fs";
import {deflateSync, crc32} from "node:zlib";
import {fileURLToPath} from "node:url";
const base=fileURLToPath(new URL("../src/main/resources/assets/flytech/",import.meta.url));
const json=(file,data)=>writeFileSync(base+file,JSON.stringify(data,null,2)+"\n");
const word=n=>{ const buf=Buffer.alloc(4);buf.writeUInt32BE(n);return buf; };
function chunk(id,data) {
    const body=Buffer.concat([Buffer.from(id),data]);
    return Buffer.concat([word(data.length),body,word(crc32(body))]);
}
class Sprite {
    constructor(width=32,height=width) {
        this.w=width; this.h=height;
        this.data=Buffer.alloc(height*(4*width+1));
    }
    dot(x,y,c,a=255) {
        if (x<0||y<0||x>=this.w||y>=this.h) return;
        const i=y*(this.w*4+1)+1+x*4;
        this.data[i]=c>>16; this.data[i+1]=c>>8; this.data[i+2]=c; this.data[i+3]=a;
    }
    rect(x,y,r,b,c,a=255) {
        for(let i=x;i<=r;i++) for(let j=y;j<=b;j++) this.dot(i,j,c,a);
    }
    line(c,...pts) {
        for(let i=2;i<pts.length;i+=2) {
            let x=pts[i-2],y=pts[i-1],dx=pts[i]-x,dy=pts[i+1]-y;
            let n=Math.max(1,Math.abs(dx),Math.abs(dy));
            for(let j=0;j<=n;j++) this.dot(x+Math.round(dx*j/n),y+Math.round(dy*j/n),c);
        }
    }
    bevel(l,t,r,b,color=gun,hi=rim,low=coal) {
        this.rect(l,t,r,b,color);
        this.line(hi,l,b,l,t,r,t);
        this.line(low,l,b,r,b,r,t+1);
    }
    chamfer(l,t,r,b,k,c) {
        for(let y=t;y<=b;y++) {
            let inset=Math.max(0,k-Math.min(y-t,b-y));
            this.rect(l+inset,y,r-inset,y,c);
        }
    }
    save(path) {
        writeFileSync(base+"textures/"+path+".png",Buffer.concat([
            Buffer.from([137,80,78,71,13,10,26,10]),
            chunk("IHDR",Buffer.concat([word(this.w),word(this.h),Buffer.from([8,6,0,0,0])])),
            chunk("IDAT",deflateSync(this.data)),chunk("IEND",Buffer.alloc(0))]));
    }
}

// Pale highlights on a blue-violet glass body. All surfaces are drawn from scratch.
const grades=["damaged","chipped","flawed","flawless"].map(g=>g+"_budding_starglass");
const buds=["small_starglass_bud","medium_starglass_bud","large_starglass_bud","starglass_cluster"];
const tiles=["starglass_block","starglass_meteorite","starglass_heart",...grades];
const vein="starglass_vein";
const names=[...tiles,...buds,"starglass_crystal",vein];
const blend=(a,b,f)=>[16,8,0].reduce((c,s)=>c|(Math.round(((a>>s)&255)*(1-f)+((b>>s)&255)*f)<<s),0);
const clamp=x=>Math.max(0,Math.min(1,x));
const pulse=(t,phase=0)=>.5+.5*Math.sin((t+phase)*Math.PI/6);
function texture(name,draw,frames=12){
    const img=new Sprite(32,32*frames);
    for(let t=0;t<frames;t++){
        function dot(x,y,c,a=255){if(x>=0&&y>=0&&x<32&&y<32)img.dot(x,y+32*t,c,a)}
        function line(c,a,...pts){
            for(let i=2;i<pts.length;i+=2){
                let x=pts[i-2],y=pts[i-1],dx=pts[i]-x,dy=pts[i+1]-y,n=Math.max(Math.abs(dx),Math.abs(dy),1);
                for(let j=0;j<=n;j++)dot(x+Math.round(j*dx/n),y+Math.round(j*dy/n),c,a);
            }
        }
        function star(x,y,r){
            for(let i=-r;i<=r;i++){
                let a=255-Math.abs(i)*39;
                dot(x+i,y,0xf5ffff,a); dot(x,y+i,0xfcffff,a);
            }
        }
        draw(dot,line,star,t);
    }
    img.save(name);
    if(frames>1)json("textures/"+name+".png.mcmeta",{animation:{interpolate:true,frametime:4}});
}
const color=[0xf4ffff,0x91fffb,0x54e2ff,0x42a6ec,0x6266dc,0xb489ff,0xffd9ff];
function prism(dot,cx,cy,w,h,lean,opacity,phase){
    for(let y=0;y<h;y++){
        let q=y/h,u=Math.round(cx+lean*(1-q)),r=Math.max(1,Math.round(w*Math.min(1,q*3.6,(1-q)*5)));
        for(let x=-r;x<=r;x++){
            let f=x/r;
            let facet=f<-.62?0:f<-.18?2:f<.42?1:f<.67?4:3;
            if(q<.28-Math.abs(f)*.08) facet=f<-.1?1:5;
            if(q>.8+f*.12) facet=f<0?3:4;
            let value=blend(color[facet],q>.52?0x493dbb:0x9dfbff,.17+.22*q);
            let shine=clamp(1-Math.abs((phase*3+4)%41-y+x*.55)/3);
            if(x===-r||y===0||x===0&&q<.45)value=0xeaffff;
            if(x===r)value=0xbaa9ff;
            dot(u+x,cy+y,blend(value,0xffffff,shine),Math.min(255,opacity+(x===-r||x===r?60:0)+shine*40));
        }
    }
}
texture("item/starglass_crystal",(dot,line,star,t)=>{
    prism(dot,12,2,7,28,9,222,t); prism(dot,10,10,4,17,-3,194,t);
    prism(dot,15,12,4,17,10,224,t); star(18,7,1+Math.round(2*pulse(t)));
    star(6,23,1); star(24,19,1+Math.round(pulse(t,5)));
});
texture("block/starglass_facet",(dot,line,star,t)=>{
    for(let y=0;y<32;y++)for(let x=0;x<32;x++){
        let k=x<4?1:x<10?2:x<18?3:x<23?5:4;
        if(y<11-x*.35)k=x<12?0:1;
        if(y>23-x*.24)k+=k<4?1:0;
        let c=blend(color[k],y<12?0xd8ffff:0x5836bd,.2);
        let g=clamp(1-Math.abs(t*4-5-y-x*.33)/4);
        if(x===0||x===9||x===30||y===0)c=0xe4ffff;
        dot(x,y,blend(c,0xfaffff,g),x===0||x===31?235:153+Math.round(65*g));
    }
    star(9,9,Math.round(2*pulse(t)));
});
texture("block/starglass_tip",(dot,line,star,t)=>{
    for(let y=0;y<32;y++)for(let x=0;x<32;x++){
        let d=Math.min(x,y,31-x,31-y);
        let c=y<x?(y<31-x?0xeaffff:0x7bddff):(y<31-x?0x8afffa:0xae87fa);
        dot(x,y,blend(c,0xffffff,.45*pulse(t)),d<2?235:167);
    }
});
texture("block/starglass_seed",(dot,line,star,t)=>{
    prism(dot,15,1,10,30,1,221,t); star(14,10,2+Math.round(2*pulse(t)));
    star(20,20,1);
});
const cracks=[[0,8,5,9,8,14,13,15,16,20,13,26,15,31],[31,6,27,9,24,7,21,13,16,14,13,15],[7,0,10,4,8,7,11,10,8,14],[31,28,27,23,27,19,23,17,21,13],[13,26,9,24,6,27,0,27]];
for(const [i,name] of tiles.entries())texture("block/"+name,(dot,line,star,t)=>{
    const meteor=i===1,heart=i===2,grade=i-3;
    let hi=meteor?0x6583db:grade>=0?[0xffa991,0xf0a0ff,0xb093ff,0xa8ffff][grade]:heart?0xffd8ff:0xafffff;
    let lo=meteor?0x140e47:heart?0x7336cd:grade>=0?0x35519a:0x427eda;
    for(let y=0;y<32;y++)for(let x=0;x<32;x++){
        let edge=Math.min(x,y,31-x,31-y),ref=x+y;
        let facet=((x*3+y*2<73)=== (y<x*.55+7))?.15:0;
        let c=blend(lo,hi,.12+facet+.22*(1-y/32));
        let a=meteor?158:grade>=0?71:36;
        if(ref===14||ref===15||ref===39||ref>=18&&ref<=21){c=hi;a+=meteor?15:36}
        if(edge===0){c=x===0||y===0?hi:lo;a=meteor?147:196}
        if(edge===1 && (x+y<15 || x+y>47)){c=0xffffff;a=167}
        dot(x,y,c,a);
    }
    if(meteor) {
        line(0x809de2,97,0,12,9,15,15,7,24,11,31,10);
        line(0x50e7ff,75,9,15,12,24,20,31);
        line(0xd79cff,80,24,11,21,21,31,28);
        return;
    }
    if(i===0){
        line(hi,172,2,8,2,2,8,2); line(hi,127,29,23,29,29,23,29); star(5,5,1);
        return;
    }
    if(grade>=0){
        for(let j=0;j<=grade;j++){
            let cx=[16,7,24,16][j],cy=[11,15,9,3][j];
            prism(dot,cx,cy,j===0?5:3,j===0?16:12,[1,-3,3,-1][j],143,t);
        }
        for(let k=0;k<(grade<3?5-grade*2:0);k++){
            line(0x283066,227,...cracks[k]);line(hi,184,...cracks[k].map((p,j)=>p+(j%2)));
        }
    }
    if(heart||grade===3){
        let c=blend(0x66ddff,0xffdeff,pulse(t));
        line(c,185,16,3,28,16,16,28,3,16,16,3);
        for(let [x,y] of [[16,3],[28,16],[16,28],[3,16]])star(x,y,1);
    }
    star(9,9,Math.round(1+2*pulse(t))); star(24,23,Math.round(2*pulse(t,4)));
},[0,1].includes(i)?1:12);

texture("block/"+vein,(dot,line,star,t)=>{
    for(let y=0;y<32;y++)for(let x=0;x<32;x++){
        let f=(x+y)/62;
        let c=blend(0x9352ff,0x26f6ff,clamp(.16+f*.64+.3*pulse(t,x/9)));
        const rim=Math.min(x,y,31-x,31-y);
        if(rim===0)c=0xb4faff;
        dot(x,y,c,rim===0?166:113);
    }
    line(0x99f6ff,186,0,16,9,12,13,15,19,11,23,18,31,16);
    line(0x97f4ff,171,16,0,19,11,13,15,15,22,11,27,16,31);
    star(18,12,1+Math.round(2*pulse(t)));
});
const dirs=["down","up","north","east","south","west"];
function box(from,to,tex,rotation=null,cull=false,glow=0){
    let faces={};
    for(const dir of dirs)faces[dir]={uv:[0,0,16,16],texture:"#"+(tex==="facet"&&dir==="up"?"tip":tex),
        ...(cull?{cullface:dir}:{}),...(glow?{neoforge_data:{block_light:glow,sky_light:glow}}:{})};
    const round=arr=>arr.map(k=>Math.round(k*1000)/1000);
    return {from:round(from),to:round(to),faces,...(rotation?{rotation}: {})};
}
const asset=(name,model,variants)=>{
    let ref="flytech:block/"+name;
    json("blockstates/"+name+".json",{variants:variants??{"":{model:ref}}});
    json("models/block/"+name+".json",{parent:"minecraft:block/block",render_type:"minecraft:translucent",ambientocclusion:false,...model});
    json("models/item/"+name+".json",{parent:ref,render_type:"minecraft:translucent"});
};
asset(vein,{textures:{particle:"flytech:block/"+vein,skin:"flytech:block/"+vein},
    elements:[box([0,0,0],[16,16,16],"skin",null,true,13)]});
for(const [i,name] of tiles.entries()){
    let surface="flytech:block/"+name;
    let textures={particle:surface,skin:surface};
    let elements=[box([0,0,0],[16,16,16],"skin",null,true)];
    if(i>=2){
        textures.seed="flytech:block/starglass_seed";
        const extent=i===2?4.3:1.8+(i-3)*.55;
        elements.push(box([8-extent,2,8-extent],[8+extent,14,8+extent],"seed",
            {origin:[8,8,8],axis:"y",angle:45},false,i===2?15:10));
    }
    asset(name,{textures,elements});
}
for(const [stage,name] of buds.entries()){
    let elements=[],h=5+stage*3;
    function point(x,z,w,H,axis,angle){
        const rotation={origin:[x,0,z],axis,angle};
        for(const [bottom,top,size] of [[0,.68,1],[.68,.83,.74],[.83,.93,.44],[.93,1,.21]]){
            let r=size*w;
            elements.push(box([x-r,bottom*H,z-r],[x+r,top*H,z+r],"facet",rotation,false,Math.round(6+stage*2+top*3)));
        }
    }
    point(8,8,1.6+stage*.4,h,"y",45);
    if(stage>=1)point(5.8,9.5,1.5,h*.67,"z",22.5);
    if(stage>=2)point(10.3,6.6,1.65,h*.74,"z",-22.5);
    if(stage>=3){point(7.6,11,1.4,h*.5,"x",22.5);point(6.8,5,1.35,h*.54,"x",-22.5)}
    let ref="flytech:block/"+name;
    let variants={};
    for(let [dir,x,y] of [["up",0,0],["down",180,0],["north",90,0],["east",90,90],["south",90,180],["west",90,270]])
        variants["facing="+dir]={model:ref,x,y};
    asset(name,{textures:{particle:"flytech:block/starglass_facet",facet:"flytech:block/starglass_facet",tip:"flytech:block/starglass_tip"},elements},variants);
}
json("models/item/starglass_crystal.json",{parent:"minecraft:item/generated",textures:{layer0:"flytech:item/starglass_crystal"}});

// Generate loot and recipes from the same registry list as the art.
const data=(path,value)=>{
    let dest=base+"../../data/"+path+".json";
    mkdirSync(dirname(dest),{recursive:true});
    writeFileSync(dest,JSON.stringify(value,null,2)+"\n");
};
const ft=name=>"flytech:"+name;
const crystal="starglass_crystal";
const silk={condition:"minecraft:match_tool",predicate:{predicates:{"minecraft:enchantments":[{enchantments:"minecraft:silk_touch",levels:{min:1}}]}}};
const drop=(name)=>({type:"minecraft:item",name:ft(name)});
for(let name of [...tiles,...buds,vein]){
    let entry=drop(name);
    if(buds.includes(name)){
        entry.conditions=[silk];
        if(name==="starglass_cluster")entry={type:"minecraft:alternatives",children:[entry,{
            ...drop(crystal),functions:[{function:"minecraft:set_count",count:4},
                {function:"minecraft:apply_bonus",enchantment:"minecraft:fortune",formula:"minecraft:ore_drops"}]}]};
    }
    data("flytech/loot_table/blocks/"+name,{type:"minecraft:block",pools:[{
        rolls:1,conditions:[{condition:"minecraft:survives_explosion"}],entries:[entry]}]});
}
data("ae2/tags/block/growth_acceleratable",{replace:false,values:grades.map(ft)});
for(let kind of ["item","block"])data("c/tags/"+kind+"/budding_blocks",{replace:false,values:grades.map(ft)});
let tool=JSON.parse(readFileSync(base+"../../data/minecraft/tags/block/mineable/pickaxe.json","utf8"));
tool.values=[...new Set([...tool.values,...tiles.map(ft),...buds.map(ft),ft(vein)])].sort();
data("minecraft/tags/block/mineable/pickaxe",tool);
const recipe=(id,inputs,result,count=1)=>data("flytech/recipe/"+id,{type:"minecraft:crafting_shapeless",
    category:"misc",ingredients:inputs.map(k=>({item:k.includes(":")?k:ft(k)})),result:{id:result.includes(":")?result:ft(result),count}});
recipe("starglass_block",Array(4).fill(crystal),tiles[0]);
recipe("unpack_starglass",["starglass_block"],crystal,4);
recipe("starglass_meteorite",["minecraft:glass","minecraft:glass","minecraft:glass","minecraft:glass","minecraft:deepslate",crystal],tiles[1],4);
recipe(vein,[tiles[1],tiles[1],crystal,"minecraft:glowstone_dust"],vein,2);
recipe("starglass_charging",[crystal,"ae2:certus_quartz_crystal"],"ae2:charged_certus_quartz_crystal");
recipe(grades[0],[tiles[0],tiles[1],"ae2:charged_certus_quartz_crystal"],grades[0]);
for(let i=1;i<4;i++)recipe(grades[i],[grades[i-1],crystal,crystal,i===3?tiles[2]:"ae2:charged_certus_quartz_crystal"],grades[i]);
const feature=ft("starfall_crater");
data("flytech/worldgen/configured_feature/starfall_crater",{type:feature,config:{}});
data("flytech/worldgen/placed_feature/starfall_crater",{feature,placement:[
    {type:"minecraft:rarity_filter",chance:128},
    {type:"minecraft:random_offset",xz_spread:8,y_spread:0},
    {type:"minecraft:heightmap",heightmap:"WORLD_SURFACE_WG"},
    {type:"minecraft:biome"}]});
data("flytech/neoforge/biome_modifier/starfall_crater",{type:"neoforge:add_features",biomes:"#minecraft:is_overworld",
    features:feature,step:"local_modifications"});

for(let cn of [true,false]){
    let file="lang/"+(cn?"zh_cn":"en_us")+".json";
    let lang=JSON.parse(readFileSync(base+file,"utf8"));
    let labels=cn?["星璃水晶块","星璃陨石","星璃陨核","破损的星璃母岩","残缺的星璃母岩","有瑕的星璃母岩","无瑕的星璃母岩",
        "小型星璃晶芽","中型星璃晶芽","大型星璃晶芽","星璃晶簇","星璃水晶"]:
        ["Starglass Block","Starglass Meteorite","Starglass Heart","Damaged Budding Starglass","Chipped Budding Starglass",
        "Flawed Budding Starglass","Flawless Budding Starglass","Small Starglass Bud","Medium Starglass Bud","Large Starglass Bud","Starglass Cluster","Starglass Crystal"];
    let descriptions=cn?["四颗水晶压制的半透明建筑材料，可拆回水晶。","撞击形成的深蓝玻璃，可用来制作初级母岩。","陨石裂隙深处的光源，用于把有瑕母岩提升至无瑕。",
        "最低等级母岩。再次退化时变为星璃水晶块。","二级母岩。用水晶和充能赛特斯石英水晶升级。","三级母岩。使用陨核和两颗星璃水晶提升至无瑕。","最高等级母岩，生长最快且永不退化。",
        "星璃萌发的第一阶段。","还需两次生长才能结晶。","下次生长时变成完整晶簇。","采收成熟晶簇可获得四颗星璃水晶，时运可增产。","透明的晶体。与赛特斯石英水晶合成可为后者充能。"]:
        ["A translucent block that packs four crystals.","Blue impact glass used to make budding starglass.","A light source that upgrades flawed matrices to flawless.",
        "The last grade before turning into a plain starglass block.","Upgrade with crystals and charged Certus Quartz.","Upgrade with a heart and two starglass crystals.","The fastest grade. Never decays.",
        "First stage of starglass growth.","Two growth stages left.","One growth stage left.","Drops four crystals, increased by Fortune.","Craft with Certus Quartz to charge it."];
    labels.push(cn?"星璃辉脉":"Starglass Vein");
    descriptions.push(cn?"从星璃陨石坑向外延展的发光玻璃，可用作灯带。":"Luminous glass tracing the impact lines of a starfall crater.");
    descriptions[2]=cn?"把陨核放在三格竖直星璃水晶块上方，露天时会投射星光。":"Place above three stacked starglass blocks under open sky to project a star.";
    names.forEach((name,i)=>{
        lang[(name===crystal?"item.":"block.")+"flytech."+name]=labels[i];
        let prefix="guide.flytech."+name+".";
        let values=cn?[descriptions[i],"在主世界寻找蓝紫色撞击环，用镐取得母岩，留出相邻空间让晶簇长大。",
            buds.includes(name)?"精准采集可保留晶芽或晶簇，普通开采请等到成熟。":"母岩可用 AE2 生长加速器催生。无瑕母岩不会退化。",
            "发现陨坑","培育晶芽","采收水晶","沿透明陨石坑的裂隙进入中心，寻找星璃陨核和四种母岩。",
            "把母岩放在空地，预留六面的生长空间。晶芽会依次长成小型、中型、大型和成熟晶簇。",
            "用普通镐采收成熟晶簇，保留母岩。四颗水晶可合成星璃水晶块。"]:
            [descriptions[i],"Look for a blue impact ring in the Overworld. Mine a matrix and leave space around it.",
            buds.includes(name)?"Silk Touch preserves buds and clusters. Otherwise wait for maturity.":"AE2 Growth Accelerators work here. Flawless matrices never decay.",
            "Find a crater","Grow buds","Harvest","Look inside the split meteor for a heart and four matrix grades.",
            "Leave room around budding starglass. Each bud grows through three stages before forming a cluster.",
            "Mine mature clusters with a pickaxe and keep the matrix. Four crystals make one block."];
        ["purpose","use","tip","step1","step2","step3","play1","play2","play3"].forEach((k,j)=>lang[prefix+k]=values[j]);
    });
    json(file,lang);
}
