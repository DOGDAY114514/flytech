// FlyTech graphite series. Run with node tools/build_art.mjs (Node >= 22).
// Pixel coordinates here are inclusive. The resource builder has no external dependencies.
import {writeFileSync} from "node:fs";
import {Sprite} from "./sprite.mjs";
import {fileURLToPath} from "node:url";
const base=fileURLToPath(new URL("../src/main/resources/assets/flytech/",import.meta.url));
const json=(file,data)=>writeFileSync(base+file,JSON.stringify(data,null,2)+"\n");
const ink=0x070910, coal=0x10121c, basecoat=0x1b1e29, gun=0x2a2f3e, rim=0x484e62, edge=0x707891, steel=0xa2aec6;
const violet=[0x3a2368,0x7846ca,0xbc86ff,0xfaeaff],
      cyan=[0x103c57,0x127ca7,0x46e5ff,0xd4ffff],
      gold=[0x5a3016,0xc4771b,0xffbb42,0xfff5be],
      red=[0x541929,0xbd3844,0xff5b5c,0xffe0c9],
      dim=[0x201c32,0x383052,0x685781,0xa799c1],
      mint=[0x0c413a,0x19986e,0x49f3ad,0xc3ffdc];
// Tiling flight deck steel. The neutral patch is reserved for painted lines.
{
    const sheet=new Sprite(128);
    let seed=4838;
    for(let y=0;y<128;y++) for(let x=0;x<128;x++) {
        seed=(Math.imul(seed,1664525)+1013904223)>>>0;
        const dx=x%64,dy=(y+(x>63?32:0))%64;
        let grey=234+(seed>>>28)-((x>>6)^(y>>6))*4;
        if(dx===0||dy===0)grey=200;
        else if(dx===1||dy===1)grey=252;
        if((dx===4||dx===60)&&(dy%16===4))grey=173;
        sheet.dot(x,y,grey*0x10101);
    }
    sheet.rect(6,6,10,10,0xffffff);
    sheet.save("entity/carrier");
}
function rotate(s,fn,span=32) {
    for(let i=0;i<4;i++) {
        const point=(x,y)=>[[x,y],[span-1-y,x],[span-1-x,span-1-y],[y,span-1-x]][i];
        fn((c,...xy)=>s.line(c,...xy.flatMap((v,j)=>j%2?[]:point(v,xy[j+1]))),i);
    }
}
// Machine geometry and palette live together to keep world and inventory UVs in sync.
import {buildBlocks} from "./block_art.mjs";
buildBlocks(Sprite, json);

const ring=new Sprite(128);
for(let i=0;i<128;i++)for(let j=0;j<128;j++){
    const dx=i-63.5,dy=j-63.5, r=Math.hypot(dx,dy),a=Math.atan2(dy,dx)+Math.PI;
    const arc=a*8/Math.PI%1;
    if(r>47&&r<57)ring.dot(i,j,0xa66bff,Math.round(78*Math.exp(-Math.abs(r-52)/2)));
    if((r>51&&r<53&&arc<.79)||(r>46&&r<47&&arc>.24))ring.dot(i,j,0xf0dfff,224);
    if(r>=55&&r<60&&arc<.11)ring.dot(i,j,0x8df6ff,245);
}
ring.save("block/hover_ring");
const wall=new Sprite(64);
for(let y=0;y<64;y++)for(let x=0;x<64;x++) {
    // A complete lattice cell wraps at all four texture edges.
    const sy=Math.min(y,64-y), dx=Math.abs((x+16)%64-32);
    const joint=(sy===0&&dx<=10)||(sy===32&&dx>=22);
    const slope=Math.abs(dx-10-sy*12/32);
    const point=(sy===0&&dx===10)||(sy===32&&dx===22);
    wall.dot(x,y,0xffffff,point?205:joint||slope<.69?116:60);
}
wall.save("block/shield_wall");

// Inventory components. Contacts, cut corners and notches share a 32px grid.
for(const [index,roman] of ["ii","iii","iv","v","vi"].entries()) {
    const s=new Sprite(), p=[cyan,mint,violet,gold,red][index];
    s.chamfer(3,1,28,30,3,ink);
    s.chamfer(4,2,27,29,3,edge);s.chamfer(5,3,26,28,3,basecoat);
    s.rect(4,25,27,29,ink);
    for(let x=6;x<=25;x+=4)s.bevel(x,25,x+2,29,0xd69848,0xffda81,0x88461d);
    s.line(rim,6,21,9,18,9,10,12,7,20,7,24,11,24,19);
    s.line(p[1],6,7,6,13,9,16);
    s.rect(22,4,25,6,p[2]);s.dot(7,4,steel);
    s.chamfer(8,6,23,20,3,ink);s.chamfer(9,7,22,19,3,p[0]);
    for(let y of [9,14])for(let a=0;a<3;a++)s.line(p[3-a],11,y+3+a,15,y+a,16,y+a,20,y+3+a);
    for(let n=0;n<5;n++)s.rect(6+4*n,22,8+4*n,23,n<=index?p[2]:rim);
    s.save("item/flight_card_"+roman);
}
const frame=new Sprite();
rotate(frame,(line)=>{
    line(ink,6,1,25,1,30,6,30,13);
    for(let j=2;j<7;j++)line([edge,gun,basecoat,rim,ink][j-2],6,j,25,j,31-j,6,31-j,13);
    line(violet[2],9,4,15,4,16,3,21,3);
    line(ink,6,7,9,7,13,11,13,13);
    line(rim,6,8,8,8,12,12);
    line(ink,6,9,7,9,11,13,13,13);
    line(cyan[2],5,5,6,5);
});
frame.chamfer(10,10,21,21,4,ink);frame.chamfer(11,11,20,20,4,violet[1]);
frame.chamfer(13,13,18,18,2,violet[2]);frame.rect(14,14,16,15,violet[3]);
frame.save("item/flight_frame");
const wand=new Sprite();
for(let n=-3;n<=3;n++)wand.line([ink,edge,gun,coal,violet[1],basecoat,ink][n+3],4+n,27,19+n,12);
wand.chamfer(2,24,8,30,2,ink);wand.chamfer(3,25,7,29,2,rim);wand.rect(4,26,5,27,cyan[2]);
wand.chamfer(12,2,29,19,5,ink);wand.chamfer(13,3,28,18,5,rim);wand.chamfer(14,4,27,17,4,coal);
wand.chamfer(16,6,25,15,3,violet[0]);wand.chamfer(17,7,24,14,3,violet[2]);wand.chamfer(19,9,22,12,1,violet[3]);
for(let a=0;a<2;a++){
    wand.line(cyan[2+a],12+a,8,12+a,2+a,18,2+a);
    wand.line(cyan[2+a],29-a,13,29-a,19-a,23,19-a);
}
wand.save("item/frame_selector");
json("models/item/frame_selector.json",{parent:"minecraft:item/handheld",textures:{layer0:"flytech:item/frame_selector"}});

const chips="speed efficiency range wireless filter dimension loader silk fortune repair redstone".split(" ");
for(const [i,id] of [...chips.map(k=>"chip_"+k),"remote"].entries()) {
    const s=new Sprite(),p=[cyan,mint,gold,violet,red][i%5];
    if(id==="remote") {
        s.chamfer(1,5,30,26,3,ink);s.chamfer(2,6,29,25,3,rim);s.chamfer(3,7,28,24,2,coal);
        s.bevel(5,9,26,22,0x19172f,violet[1],gun);
        s.line(violet[2],8,19,14,12,22,15,8,19);
        for(const [x,y] of [[8,19],[14,12],[22,15]])s.rect(x-1,y-1,x+1,y+1,cyan[2]);
        s.rect(14,24,17,24,steel);
    } else {
        rotate(s,(line)=>{for(let k=7;k<=25;k+=4)line(gold[2],k,2,k,6)});
        s.chamfer(4,4,27,27,3,ink);s.chamfer(5,5,26,26,3,rim);
        s.chamfer(6,6,25,25,3,coal);s.bevel(9,9,22,22,p[0],p[2],p[1]);
        for(let b=0;b<4;b++) if((i+1)&(1<<b))s.rect(11+3*b,12,12+3*b,19,p[3]);
        s.rect(7,7,9,7,steel);s.rect(21,24,24,24,p[2]);
    }
    s.save("item/"+id);json("models/item/"+id+".json",{parent:"minecraft:item/generated",textures:{layer0:"flytech:item/"+id}});
}
