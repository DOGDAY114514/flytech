// FlyTech block kit. One world pixel is one sixteenth of a metre.
// Original artwork generated entirely from these palettes, masks and cuboids.
export function buildBlocks(Sprite, json) {
    const [black,ink,coal,slate,trim,mid,silver,pearl,white] =
        [0x17171e,0x242431,0x363649,0x494a62,0x62667e,0x898fa7,0xb1b6c8,0xd8dbe4,0xf1f1f5];
    const purple=[0x3f2e63,0x7250ab,0xac73e6,0xe2b6ff],
          blue=[0x27385e,0x4467b2,0x72adf8,0xc6e2ff],
          sky=[0x224360,0x427da0,0x71c8e8,0xc3f6ff],
          amber=[0x603324,0xb75c2b,0xf6a742,0xffe6a0],
          rose=[0x5e2437,0xb34655,0xf97877,0xffcec4],
          dim=[0x21202c,0x34334a,0x51546c,0x81849a],
          mint=[0x18443e,0x318769,0x66d7a4,0xc4ffe4],
          lemon=[0x615020,0xbd8b26,0xffdc53,0xfff6ad],
          ice=[0x415176,0x8497be,0xd8e6ff,0xffffff];
    const drones={
        flying_storage_bus:["bus",[0x104049,0x037f89,0x26e8d4,0xd6fffb]],
        me_flyer:["violet",purple],power_flyer:["gold",amber],logistics:["logistics",blue],
        builder:["builder",mint],harvester:["harvester",lemon],quantum:["quantum",rose],
        spatial:["spatial",ice],weather:["weather",sky]
    };
    const paint=(id,s)=>s.save("block/"+id);
    // Place large logical pixels into a 16x16 texture. Smaller files force the
    // entire shared Minecraft block atlas to reduce its available mip levels.
    class ModuleSprite extends Sprite {
        constructor(columns, rows=columns) {
            super(16);
            this.dx=16/columns;
            this.dy=16/rows;
        }
        dot(x,y,c,a=255) {
            for(let u=Math.round(x*this.dx);u<Math.round((x+1)*this.dx);u++)
                for(let v=Math.round(y*this.dy);v<Math.round((y+1)*this.dy);v++)
                    super.dot(u,v,c,a);
        }
    }
    const tile=(c=black)=>{
        const s=new Sprite(16);
        s.rect(0,0,15,15,c);
        return s;
    };
    // Mirror an original quarter-panel across both axes.
    function mirror(s,draw) {
        for (const a of [1,-1]) for (const b of [1,-1]) {
            draw((x,y,r,t,c)=>{
                const u=a>0?x:15-r, v=b>0?y:15-t;
                s.rect(u,v,u+r-x,v+t-y,c);
            },a,b);
        }
    }
    function lens(s,x,y,r,b,p) {
        s.rect(x,y,r,b,p[0]);
        s.rect(x+1,y+1,r-1,b-1,p[1]);
        s.rect(x+1,y+1,r-1,y+1,p[2]);
        s.rect(x+1,y+1,x+1,b-1,p[2]);
        if(r-x>=5) s.rect(x+2,y+2,r-2,b-2,p[3]);
    }
    // Glossy charcoal body with quartz corner inserts and dark channels.
    function frame() {
        let s=tile();
        s.bevel(0,0,15,15,coal,mid,slate);
        s.rect(1,1,14,14,ink);
        s.bevel(2,2,13,13,coal,black,trim);
        mirror(s,(r,a,b)=>{
            r(0,0,4,0,b>0?pearl:silver);
            r(0,0,0,4,a>0?pearl:silver);
            r(1,1,3,1,b>0?white:silver);
            r(1,2,1,3,a>0?pearl:silver);
            r(2,2,2,2,mid);
        });
        return s;
    }
    for (const [state,p] of Object.entries({offline:dim,online:purple,conflicted:rose})) {
        const s=tile(ink);
        // Circuit tracks stop at the central crystal socket.
        mirror(s,(r,a,b)=>{
            r(0,0,6,0,b>0?pearl:silver);r(0,1,0,6,a>0?pearl:silver);
            r(1,1,6,1,slate);r(1,2,1,6,slate);
            r(2,2,5,2,silver);r(2,3,2,5,mid);
            r(3,3,4,4,coal); r(5,3,5,4,mid);r(3,5,4,5,silver);
            r(6,2,6,4,black);r(2,6,4,6,black);
            r(7,0,7,3,p[1]);r(0,7,3,7,p[1]);
            r(7,1,7,2,p[2]);r(1,7,2,7,p[2]);
            r(4,6,5,7,trim);r(6,4,7,5,trim);r(5,5,6,6,mid);
            r(5,7,6,7,p[0]);r(7,5,7,6,p[0]);
            r(6,6,7,7,p[2]);r(7,7,7,7,p[3]);
        });
        if(state==="conflicted"){
            s.line(rose[3],5,5,10,10);s.line(rose[3],5,10,10,5);
            s.rect(7,7,8,8,rose[1]);
        }
        paint("fly_controller_"+state,s);
    }
    const bottom=tile();
    bottom.bevel(0,0,15,15,coal,trim,ink);
    bottom.bevel(2,2,13,13,slate,ink,mid);
    for(let y=4;y<13;y+=2)bottom.rect(4,y,11,y,ink);
    paint("inset",bottom);
    const casing=tile();
    casing.bevel(0,0,15,15,coal,trim,ink);
    casing.bevel(1,1,14,14,coal,slate,ink);
    casing.bevel(3,3,12,12,slate,ink,mid);
    casing.rect(4,4,11,11,coal);
    paint("graphite",casing);
    const cap=frame();
    cap.bevel(3,3,12,12,slate,trim,coal);
    cap.bevel(4,4,11,11,coal,mid,ink);
    cap.rect(5,5,10,10,slate);
    paint("titanium",cap);

    // The coloured accents use one consistent light ramp across modules.
    const materials={violet:purple,cyan:sky,gold:amber,dim,red:rose};
    for(const [name,p] of Object.values(drones))materials[name]=p;
    for(const [name,p] of Object.entries(materials)) {
        let s=tile(p[1]);
        s.bevel(0,0,15,15,p[2],p[3],p[0]);
        s.rect(1,12,14,14,p[1]);
        s.rect(2,1,13,3,p[3]);
        paint("light_"+name,s);
    }
    // Pixel maps are shared by the top and bottom of the inset equipment belts.
    for(const [name,p] of [["status_controller",sky],["graphite_terminal",purple],["graphite_storage",blue],["chunk_destroyer",amber]]) {
        const s=frame(), t=frame();
        t.rect(3,3,12,12,slate);
        t.rect(4,4,11,11,ink);
        if(name==="status_controller"){
            // An oscillating signal on a black inset instrument panel.
            s.bevel(2,3,13,12,black,ink,trim);
            s.rect(3,4,12,11,0x21273c);
            for(let i=0;i<5;i++){
                const h=[2,4,6,3,5][i],x=3+i*2;
                s.rect(x,11-h,x,10,sky[1]);s.dot(x,11-h,sky[3]);s.dot(x,12-h,sky[2]);
            }
            t.rect(5,5,10,10,sky[1]);t.rect(6,6,9,9,sky[0]);
            t.rect(7,7,8,8,sky[3]);
            mirror(t,r=>{r(4,4,5,5,sky[2]);r(7,2,7,3,mid);r(2,7,3,7,mid);});
        } else if(name==="graphite_terminal"){
            s.bevel(2,2,13,11,black,slate,trim);
            s.rect(3,3,12,10,0x272144);
            for(const y of [4,6,8]){
                s.dot(4,y,sky[3]);s.rect(6,y,y===6?9:11,y,p[2]);
            }
            s.rect(3,12,12,13,mid);s.rect(4,12,11,12,pearl);s.rect(7,13,8,13,p[2]);
            lens(t,5,5,10,10,p);
            mirror(t,r=>{r(7,2,7,4,p[1]);r(2,7,4,7,p[1]);});
        } else if(name==="graphite_storage"){
            s.rect(2,2,13,13,black);
            for(let i=0;i<3;i++){
                let y=3+i*4;
                s.rect(3,y,12,y+1,slate);s.rect(3,y,9,y,mid);
                s.rect(4,y+1,9,y+1,trim);
                s.rect(11,y,12,y+1,p[1]);s.rect(11,y,12,y,p[3]);
            }
            for(let y=5;y<=10;y+=2)t.rect(5,y,10,y,trim);
            t.rect(7,11,8,11,blue[2]);
        } else {
            s.rect(2,2,13,13,black);
            for(let y of [3,7]){
                for(let x=3;x<=12;x++){
                    const v=y+Math.floor(Math.min(x-3,12-x)/2);
                    s.dot(x,v,p[3]);s.dot(x,v+1,p[1]);
                }
            }
            for(let x=3;x<=12;x+=3)s.rect(x,12,x+1,14,mid);
            lens(t,5,5,10,10,amber);
            mirror(t,r=>{r(3,6,4,7,p[2]);r(6,3,7,4,p[2]);});
        }
        paint(name,s);paint(name+"_top",t);
    }
    // Short exposed edges and shafts need plain metal, not a shrunken front panel.
    const strips=tile(slate);
    for (const [i,c] of [ink,coal,slate,trim,mid,silver,pearl,white].entries())
        strips.rect(2*i,0,2*i+1,15,c);
    paint("alloy",strips);
    const radio=frame();
    radio.rect(3,3,12,12,black);
    for (let i=0;i<3;i++) {
        const x=4+i*3;
        radio.rect(x,7-i,x+1,10,sky[1]);radio.rect(x,6-i,x+1,7-i,sky[2]);
    }
    paint("wireless",radio);
    const cable=tile();
    cable.bevel(0,0,15,15,ink,slate,black);
    cable.bevel(1,1,14,14,slate,silver,mid);
    cable.rect(2,2,13,13,coal);
    cable.rect(3,3,12,12,black);
    lens(cable,4,4,11,11,purple);
    paint("graphite_cable",cable);
    const floor=new Sprite(16);
    floor.rect(0,0,15,15,0x5f55af,62);
    mirror(floor,r=>{
        r(0,0,7,0,0x7760b1);r(0,0,0,7,0x7760b1);
        r(1,1,3,1,0xb7a3ec);r(1,1,1,3,0xb7a3ec);r(7,0,7,0,sky[2]);r(0,7,0,7,sky[2]);
    });
    paint("energy_floor",floor);

    // Aircraft are built on an 8 px core. The same markings remain legible at inventory scale.
    const emblems={
        flying_storage_bus:["+..+",".##.",".##.","+..+"],
        me_flyer:[".##.","#++#","#++#",".##."],
        power_flyer:["..##",".##.","###+",".##."],
        logistics:["####","#..#","####","++++"],
        builder:[".++.","#++#","#++#",".++."],
        harvester:["#..#","#..#",".##.",".++."],
        quantum:["#..#",".++.",".++.","#..#"],
        spatial:["####","#..#","#..#","####"],
        weather:[".##.","####","++++",".#.#"]
    };
    for (const [name,[,p]] of Object.entries(drones)){
        const roof=new ModuleSprite(8);
        roof.bevel(0,0,7,7,coal,silver,trim);
        roof.rect(1,1,6,6,ink);
        for (let y=0;y<4;y++) for (let x=0;x<4;x++) {
            const key=emblems[name][y][x];
            roof.dot(2+x,2+y,key==="."?p[0]:key==="+"?p[3]:p[2]);
        }
        paint(name, roof);
        const face=new ModuleSprite(8,6);
        face.rect(0,0,7,5,coal);
        face.rect(0,0,7,0,slate);face.rect(0,5,7,5,ink);
        face.rect(0,1,7,4,black);
        face.rect(1,1,6,4,p[0]);
        face.rect(1,2,6,3,p[2]);face.rect(2,2,5,2,p[3]);
        if (name==="logistics"||name==="harvester") face.rect(3,1,4,4,ink);
        if (name==="builder") face.rect(3,1,4,4,p[3]);
        if (name==="quantum"||name==="me_flyer") {
            face.rect(2,1,5,4,p[1]);face.rect(3,2,4,3,p[3]);
        }
        if(name==="power_flyer") {
            face.rect(0,1,7,1,p[2]);face.rect(0,3,7,3,ink);face.rect(0,4,7,4,p[2]);
        }
        if(name==="flying_storage_bus"){face.rect(1,2,6,2,ink);face.rect(3,2,4,3,p[3]);}
        if(name==="spatial")face.rect(2,2,5,3,p[0]);
        if(name==="weather")face.rect(1,3,6,3,p[1]);
        paint(name+"_body",face);
        const pod=new ModuleSprite(4);
        pod.rect(0,0,3,3,ink);pod.rect(0,0,3,0,silver);
        pod.rect(0,1,3,1,slate);pod.rect(1,2,2,2,p[2]);pod.rect(1,3,2,3,p[1]);
        paint(name+"_motor",pod);
    }
    const rotor=new Sprite(16);
    for (let i=0;i<4;i++) {
        const dot=(x,y,c)=>{
            for(let n=0;n<i;n++) [x,y]=[15-y,x];
            rotor.dot(x,y,c);
        };
        for (let y=1;y<8;y++){
            const x=y<4?9:8;
            dot(x-1,y,coal);dot(x,y,mid);dot(x+1,y,y<3?white:pearl);
        }
    }
    rotor.rect(6,6,9,9,ink);rotor.rect(7,7,8,8,white);
    paint("me_flyer_propeller",rotor);

    const faces=["up","down","north","south","east","west"];
    // Inset belts use cropped UVs from the same atlas as the upper and lower shell.
    function model(name,particle=name){
        const data={parent:"minecraft:block/block",textures:{particle:"flytech:block/"+particle},elements:[]};
        function box(from,to,surface,light=0,uvByFace={}) {
            const element={from,to,faces:{}};
            for (const side of faces){
                const tex=typeof surface==="string"?surface:surface[side]??surface.all;
                if(!tex)continue;
                data.textures[tex]="flytech:block/"+tex;
                let uv=uvByFace[side]??uvByFace.all;
                const axis=side==="up"||side==="down"?1:side==="east"||side==="west"?0:2;
                const size=to.map((v,i)=>v-from[i]).filter((_,i)=>i!==axis);
                const edge=Math.min(...size);
                if(!uv && (tex==="graphite"||tex==="titanium"||tex==="graphite_cable") && edge<=3) {
                    const u=tex==="graphite"?2:tex==="titanium"?10:6;
                    data.textures.alloy="flytech:block/alloy";
                    element.faces[side]={texture:"#alloy",uv:[u,1,u+2,15]};
                    continue;
                }
                if(!uv && tex.startsWith("light_") && edge<=2)uv=[3,2,13,9];
                const face={texture:"#"+tex,uv:uv??[0,0,16,16]};
                if (light>0)face.neoforge_data={block_light:light,sky_light:light,ambient_occlusion:false};
                element.faces[side]=face;
            }
            if(light===15)element.shade=false;
            data.elements.push(element);
        }
        const save=()=>json("models/block/"+name+".json",data);
        return {box,save,data};
    }
    function state(id,item=true){
        json("blockstates/"+id+".json",{variants:{"":{model:"flytech:block/"+id}}});
        if(item)json("models/item/"+id+".json",{parent:"flytech:block/"+id});
    }
    const variants={};
    for(const mode of ["offline","online","conflicted"]) {
        const name="fly_controller_"+mode;
        const m=model(name);
        m.box([0,0,0],[16,16,16],name,mode==="offline"?0:9);
        m.save();
        variants["state="+mode]={model:"flytech:block/"+name};
    }
    json("blockstates/fly_controller.json",{variants});
    json("models/item/fly_controller.json",{parent:"flytech:block/fly_controller_online"});
    for (const name of ["status_controller","graphite_terminal","graphite_storage","chunk_destroyer"]){
        const m=model(name);
        const bottom=name==="graphite_terminal"?4:2;
        const top=14;
        const slice=(y,h,d,light)=>{
            const uv=[0,16-h,16,16-y];
            const materials={all:name,up:h===16?name+"_top":"graphite",down:"inset"};
            m.box([d,y,d],[16-d,h,16-d],materials,light,
                {all:uv,up:[0,0,16,16],down:[0,0,16,16]});
        };
        slice(0,bottom,0,0);
        slice(bottom,top,name==="graphite_storage" ? .25 : .5,name==="chunk_destroyer"?7:9);
        slice(top,16,0,0);
        m.save();state(name);
    }
    {
        const m=model("wireless");
        m.box([0,0,0],[16,5,16],{all:"wireless",up:"titanium",down:"inset"},6);
        m.box([3,5,3],[13,7,13],"graphite");
        m.box([5,7,5],[11,13,11],"light_cyan",14);
        m.box([4.5,9.5,4.5],[11.5,10.5,11.5],"graphite");
        m.box([4,13,4],[12,15,12],{all:"graphite",up:"wireless"});
        for(const x of [1,13])for(const z of [1,13]){
            m.box([x,5,z],[x+2,11,z+2],"graphite");
            m.box([x,11,z],[x+2,12,z+2],"light_violet",13);
        }
        m.save();state("wireless");
    }
    {
        const m=model("graphite_cable");
        m.box([3,3,3],[13,13,13],"graphite");
        for(let axis=0;axis<3;axis++)for(const end of [false,true]){
            const segment=(start,stop,radius,texture,light)=>{
                const lo=Array(3).fill(8-radius),hi=Array(3).fill(8+radius);
                lo[axis]=end?16-stop:start;hi[axis]=end?16-start:stop;
                m.box(lo,hi,texture,light);
            };
            segment(2,3,3,"light_violet",12);
            segment(0,2,4,"graphite_cable",6);
        }
        m.save();state("graphite_cable");
    }
    for (const [name,[material]] of Object.entries(drones)) {
        const m=model(name,name+"_body"), led="light_"+material;
        const {box,data}=m;
        data.ambientocclusion=false;
        data.display={gui:{rotation:[32,225,0],translation:[0,0,0],scale:[.68,.68,.68]}};
        // White alloy lips frame the coloured core. The rotors clear the roof at all angles.
        box([4,5,4],[12,11,12],{all:name+"_body",up:name,down:"inset"},10);
        box([4,11,4],[12,11.75,12],{all:"titanium",up:name},8);
        if(name!=="weather")box([5,4,5],[11,5,11],"graphite");
        box([6,3,6],[10,4,10],led,14);
        if(name==="power_flyer"||name==="quantum"){
            box([5,2,5],[11,3,11],"titanium");
            box([6,1,6],[10,2,10],led,13);
        }
        if(name==="flying_storage_bus" || name==="spatial" || name==="quantum"){
            for(const x of [3.75,11])for(const z of [3.75,11])
                box([x,5,z],[x+1.25,11,z+1.25],"titanium");
        }
        if(name==="weather")box([4,4,4],[12,5,12],"light_weather",12);
        if(name==="logistics"||name==="harvester"){
            for(const x of [4,10])for(const z of [4,10])box([x,2,z],[x+2,5,z+2],"graphite");
        }
        for(const x of [2,14])for(const z of [2,14]){
            const dx=x<8?4:12,dz=z<8?4:12;
            box([dx-1.5,7,dz-1.5],[dx+1.5,9,dz+1.5],"titanium");
            box([x-2,6,z-2],[x+2,10,z+2],{all:name+"_motor",up:"graphite",down:"inset"},8);
            box([x-1.5,5,z-1.5],[x+1.5,6,z+1.5],led,14);
            box([x-1,10,z-1],[x+1,11,z+1],"titanium");
            box([x-.75,11,z-.75],[x+.75,12,z+.75],led,14);
        }
        m.save();state(name,false);
        for(const x of [2,14])for(const z of [2,14]){
            box([x-3,12,z-.5],[x+3,12.5,z+.5],"titanium");
            for(const off of [-3,.5])
                box([x-.5,12,z+off],[x+.5,12.5,z+off+2.5],"titanium");
            box([x-.75,12.5,z-.75],[x+.75,13,z+.75],led,15);
        }
        json("models/item/"+name+".json",data);
    }
    state("energy_floor",false);
    json("models/block/energy_floor.json",{parent:"minecraft:block/cube_all",render_type:"minecraft:translucent",textures:{all:"flytech:block/energy_floor"}});
}
