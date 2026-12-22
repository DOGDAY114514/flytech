// Regenerate the industrial set with node tools/industry.mjs (Node 22).
import {readFileSync,writeFileSync} from 'node:fs';
import {fileURLToPath} from 'node:url';
import {Sprite} from './sprite.mjs';
const root=fileURLToPath(new URL('../src/main/resources/',import.meta.url));
const a='assets/flytech/',d='data/flytech/';
function get(f){return JSON.parse(readFileSync(root+f+'.json','utf8'))}
function put(f,obj){writeFileSync(root+f+'.json',JSON.stringify(obj,null,2)+'\n')}
const blocks={
  "area_import": "ME 飞行输入总线",
  "area_export": "ME 飞行输出总线",
  "area_power": "ME 飞行供电器",
  "area_pattern": "ME 飞行样板供应器",
  "area_tick": "ME 飞行加速器",
  "area_repair": "ME 飞行维修器",
  "area_builder": "ME 飞行建筑器",
  "area_demolisher": "ME 飞行分解器",
  "area_farm": "ME 飞行农场",
  "area_balance": "ME 飞行物流调度器",
  "crystal_garden": "星璃培育仓",
  "crystal_refinery": "星璃精炼厂",
  "reconstructor": "星璃物质重构器",
  "singularity_press": "星璃奇点压缩机",
  "resonator": "星璃共振塔",
  "industry_hub": "ME 工业中枢",
  "quantum_matrix": "量子计算矩阵",
  "fusion_reactor": "星璃聚变反应堆",
  "void_rift": "虚空资源裂隙",
  "space_elevator": "轨道资源电梯",
  "artificial_sun": "星璃人工太阳",
  "dimension_core": "维度工业核心",
  "dyson_sphere": "戴森球工业系统",
  "ship_mine": "舰载虚空采矿平台",
  "ship_replicator": "舰载资源复制中心",
  "ship_collector": "舰载维度采集器",
  "ship_production": "舰载自动生产中心",
  "ship_transport": "舰载物质传送阵",
  "ship_satellite": "舰载卫星发射井",
  "ship_hangar": "舰载扩展机库"
};
const items={
  "pure_starglass": "纯净星璃",
  "superconducting_starglass": "超导星璃",
  "quantum_starglass": "量子星璃",
  "void_starglass": "虚空星璃",
  "eternal_starglass": "永恒星璃",
  "industrial_singularity": "工业奇点",
  "quantum_armor": "ME 量子装甲",
  "void_pack": "ME 虚空背包",
  "genesis_wand": "ME 创世之杖",
  "matter_gun": "ME 物质分解枪",
  "crystal_wings": "星璃飞行翼",
  "quantum_porter": "量子传送器",
  "omni_tool": "ME 万能工具"
};
const description=[
 [
  "从框内所有可用容器导入 ME。",
  "Import items and fluids into ME."
 ],
 [
  "用资源 ID 指定要送往容器的物品或流体。",
  "Export the selected resource to enclosed containers."
 ],
 [
  "给区域内开放 FE 输入的机器无线供电。",
  "Supply FE to nearby machines."
 ],
 [
  "扫描已识别的加工机器，把可用配方注册成 ME 样板。",
  "Expose recognized processing recipes as ME patterns."
 ],
 [
  "给机器追加工作刻，并加速随机生长。",
  "Accelerate block entities and plant ticks."
 ],
 [
  "为框内普通容器的耐久装备修复损耗。",
  "Repair damaged tools in writable containers."
 ],
 [
  "导入服务器 schematics 内的蓝图，从框内西北角搭建。",
  "Import a file from server schematics and build from the northwest."
 ],
 [
  "输入 CLEAR 确认后回收框内实心方块，默认一层。",
  "Type CLEAR to reclaim solid blocks, one layer by default."
 ],
 [
  "在本层或下方八格耕地种植、催熟和收割，基础产量四倍。",
  "Plant and harvest crops up to eight below at 4x yield."
 ],
 [
  "轮流比较相邻库存，把多余的物品分给较少的一方。",
  "Distribute surplus stacks among inventories."
 ],
 [
  "相邻放星璃、紫水晶或 AE 母岩，自动催生并采收晶簇。",
  "Grow and harvest adjacent budding crystals."
 ],
 [
  "每四颗同级星璃提纯为一颗更高品质的星璃。",
  "Refine four crystals into one higher grade."
 ],
 [
  "用八个圆石和电力重构一份指定的基础资源。",
  "Convert eight cobblestone into a selected mineral."
 ],
 [
  "压缩 512 件同种材料，输出工业奇点。",
  "Compress 512 identical items into a singularity."
 ],
 [
  "加速周围八格的可用机器。",
  "Accelerate machines within eight blocks."
 ],
 [
  "按库存上下限下单，查看电力、净变化和 CPU 进度。",
  "Manage stock thresholds, energy and crafting jobs."
 ],
 [
  "向网络提供超大容量的合成 CPU 与并行。",
  "Add a high-capacity crafting CPU and parallel processing."
 ],
 [
  "每颗星璃供应 120 轮聚变发电。",
  "Generate power for 120 cycles per crystal."
 ],
 [
  "用电力持续获取随机矿产。",
  "Extract mineral resources from the void."
 ],
 [
  "从轨道获取大批矿产。",
  "Collect large batches of orbital resources."
 ],
 [
  "向周围 32 格供电，余电回传网络。",
  "Power nearby machines and return excess energy to ME."
 ],
 [
  "调度生产，回收同号同所有者的异维度工业缓存。",
  "Plan jobs and recover remote production buffers."
 ],
 [
  "展开直径 257 格的集能场，向网络持续供电。",
  "Project a 257-block collector and send energy to ME."
 ],
 [
  "持续产出基础矿物，直接回传母舰网络。",
  "Continuously mine minerals into the carrier grid."
 ],
 [
  "指定基础矿产 ID，保留网络内样本并复制。",
  "Duplicate a sampled mineral using energy."
 ],
 [
  "同时收集主世界、下界与末地资源。",
  "Collect resources from all three dimensions."
 ],
 [
  "按库存上下限自动委托 AE 合成。",
  "Order missing stock through ME crafting."
 ],
 [
  "框选机器，输入航点编号传送到已加载的空地。",
  "Select machines and enter the waypoint number to move them."
 ],
 [
  "点击发射，启动轨道红石采集。",
  "Launch an orbital redstone collector."
 ],
 [
  "为母舰增设六个机位并派出警戒无人机。",
  "Add six flight slots and dispatch patrol drones."
 ],
 [
  "提纯星璃的第一阶段。",
  "First refined crystal grade."
 ],
 [
  "低损耗传能材料。",
  "Energy transmission crystal."
 ],
 [
  "量子矩阵的计算材料。",
  "Quantum computing material."
 ],
 [
  "虚空工业的稳定材料。",
  "Void stabilization material."
 ],
 [
  "最高品质的工业水晶。",
  "Highest industrial crystal grade."
 ],
 [
  "用星璃奇点压缩机压缩 512 个同种物品。",
  "Compress 512 identical items in the singularity press."
 ],
 [
  "装备胸甲，联网自动修复并提供抗性。",
  "Wear to repair armor and gain resistance."
 ],
 [
  "持背包右击打开远程终端，副手放入要存储的物品。",
  "Open a remote terminal and deposit your offhand stack."
 ],
 [
  "框选后副手拿方块，潜行右击从 ME 取材填充。",
  "Select a box, hold a block offhand and sneak-use to fill."
 ],
 [
  "框选后潜行右击回收实心方块到 ME。",
  "Sneak-use after selection to return solid blocks to ME."
 ],
 [
  "装备在胸甲栏，双击空格飞行，冲刺加速，潜行刹停。",
  "Equip, double jump, sprint to boost and sneak to brake."
 ],
 [
  "潜行右击切换航点，右击前往已加载的安全落点。",
  "Sneak-use to cycle waypoints, use to travel."
 ],
 [
  "右击切换精准采集与时运 X。",
  "Use to toggle Silk Touch and Fortune X."
 ]
];
const core='hopper dropper lightning_rod crafting_table clock anvil scaffolding iron_pickaxe wheat_seeds comparator amethyst_cluster blast_furnace cobblestone piston repeater lectern ae2:crafting_unit lava_bucket ender_pearl chain sunflower ender_eye daylight_detector iron_ore diamond quartz crafter ender_chest firework_rocket iron_door'.split(' ');
const tools='diamond_chestplate chest stick diamond_pickaxe phantom_membrane compass diamond_axe'.split(' ');
const hues=[0x56dbff,0xff9477,0xffd25a,0xc799ff,0x7b94ff,0xee83c4,0x5ddddd,0xff5045,0x71fa7f,0xfafdae];
const basic='flytech:starglass_crystal',crystals=Object.keys(items).slice(0,5).map(k=>'flytech:'+k);
const grade=[0x81fff3,0x547aff,0xc761ff,0x8845df,0xffcf67,0xffffff];
const names=Object.keys(blocks),pick=get('data/minecraft/tags/block/mineable/pickaxe');
const lang=['zh_cn','en_us'].map(s=>get(a+'lang/'+s));
const recipe=(name,pattern,map,count=1)=>put(d+'recipe/'+name,{type:'minecraft:crafting_shaped',category:'misc',pattern,key:Object.fromEntries(Object.entries(map).map(([k,v])=>[k,{item:v.includes(':')?v:'minecraft:'+v}])),result:{id:'flytech:'+name,count}});
const motifs=['0110011011110110','0110111101100110','0111111001110110','1111101111011111','0101010110101010','1001011011110110','0100111001001111','1001011001101001','1001011001101111','1111011010011111'];
for(const [i,name] of Object.keys({...blocks,...items}).entries()){
 const block=i<names.length,area=name.startsWith('area_'),ship=name.startsWith('ship_'),big=i>=16&&i<23;
 const j=i-names.length,c=block?hues[i%10]:j<6?grade[j]:hues[(j+7)%10];
 const glow=0xffffff,shade=0x212736;
 if(block){
  const t=new Sprite(16);
  t.rect(0,0,15,15,0x141720);t.rect(1,1,14,14,0x414359);t.rect(2,2,13,13,0x222332);
  for(let k=0;k<16;k++){
   let x=4+k%4*2,y=4+Math.floor(k/4)*2;
   if(motifs[i%10][k]==='1'){t.rect(x,y,x+1,y+1,c);t.dot(x,y,glow);}
  }
  for(let k=0;k<4;k++)for(let z of [1,13])t.rect(2+k*3,z,3+k*3,z+1,k===(i%4)?glow:c);
  t.save('block/'+name);
  const light=new Sprite(16);light.rect(0,0,15,15,c);light.rect(2,2,13,13,c,205);light.rect(0,0,15,1,glow);light.save('block/'+name+'_rim');
  const base=area?'flying_storage_bus':['projector','recycler','mothership','hangar','wireless_interface'][i%5];
  for(const group of ['block','item']){
    let model=get(a+'models/'+group+'/'+base);
    if(group==='item'&&!area)model={parent:'flytech:block/'+name};
    else {
      if(area){model.textures.flying_storage_bus='flytech:block/'+name;model.textures.light_bus='flytech:block/'+name+'_rim';}
      else{
        model.textures.frame='flytech:block/graphite';model.textures.accent='flytech:block/'+name+'_rim';model.textures.lens='flytech:block/'+name;
        const box=(from,to,key)=>model.elements.push({from,to,faces:Object.fromEntries(['up','down','north','south','east','west'].map(f=>[f,{texture:'#'+key,uv:[0,0,16,16]}]))});
        for(let x of [0,14])for(let z of [0,14]){
          box([x,1,z],[x+2,15,z+2],'frame');
          for(let k=0;k<1+i%3;k++)box([x-.1,4+3*k,z-.1],[x+2.1,5+3*k,z+2.1],'accent');
        }
        box([3,3,-.05],[13,13,.45],'lens');box([3,3,15.55],[13,13,16.05],'lens');
      }
    }
    put(a+'models/'+group+'/'+name,model);
  }
  put(a+'blockstates/'+name,{variants:{'':{model:'flytech:block/'+name}}});
  const drop=get(d+'loot_table/blocks/logistics');drop.pools[0].entries[0].name='flytech:'+name;put(d+'loot_table/blocks/'+name,drop);
  pick.values.push('flytech:'+name);
  if(name==='area_farm')recipe(name,['SFS','FCF','SFS'],{F:'flytech:me_flyer',S:'wheat_seeds',C:'wooden_hoe'},4);
  else if(area)recipe(name,['IFI','FCF','IFI'],{I:basic,F:'flytech:me_flyer',C:core[i]},4);
  else recipe(name,['IFI','SCS','IRI'],{I:'iron_ingot',F:'flytech:flight_frame',S:i===22?crystals[4]:i===20?crystals[3]:i===16?crystals[2]:i===17?crystals[1]:i>=16?crystals[0]:basic,C:core[i],R:ship?'flytech:me_flyer':i===22?'flytech:industrial_singularity':'ae2:fluix_crystal'});
 }else{
  const s=new Sprite(32);
  if(j<6){
   for(let y=2;y<30;y++){
    let w=Math.floor(Math.min(10,(y-2)*.91,(30-y)*.75));
    for(let x=-w;x<=w;x++)s.dot(16+x,y,Math.abs(x)===w?glow:x<0?c:0x49417e,Math.abs(x)===w?245:166);
   }
   s.line(glow,16,2,12,12,16,29,21,14,16,2);s.line(c,6,14,12,12,21,14,26,16);
   for(let k=0;k<=j;k++)s.rect(3+k*5,27,5+k*5,28,c);
  }else{
   const lines=(col,offset)=>{for(let n=-offset;n<=offset;n++)s.line(col,5+n,27,22+n,8)};
   if([8,9,12].includes(j)){lines(shade,3);lines(c,1);s.line(glow,6,26,24,6);for(let n=0;n<5;n++)s.line(n===2?glow:c,11,2+n,22,5+n,29,14+n);if(j===8)s.rect(18,3,26,11,c);}
   else if(j===10)for(let i=0;i<10;i++)for(let d of [-1,1])s.line(i%3===0?glow:c,16+d*2,15+i,16+d*(14-i),3+i*2,16+d*(11-i),18+i);
   else {s.rect(6,6,25,27,shade);s.rect(9,8,22,24,0x515774);s.rect(10,9,21,23,shade);s.rect(12,11,19,20,c);s.rect(14,12,17,17,glow);for(let k of [4,23])s.rect(k,7,k+4,13,c);if(j===6){s.rect(10,2,13,8,c);s.rect(18,2,21,8,c);}if(j===11)s.line(glow,16,1,30,16,16,30,1,16,16,1);}
  }
  if(j<6){
   const film=new Sprite(32,32*12);
   for(let f=0;f<12;f++)for(let y=0;y<32;y++)for(let x=0;x<32;x++){
    const off=y*129+1+x*4,alpha=s.data[off+3];if(!alpha)continue;
    const shine=Math.abs(x+y-f*5)<3;
    film.dot(x,y+32*f,shine?glow:s.data.readUIntBE(off,3),shine?250:alpha);
   }
   film.save('item/'+name);
   writeFileSync(root+a+'textures/item/'+name+'.png.mcmeta',JSON.stringify({animation:{frametime:4,interpolate:true}})+'\n');
  }else s.save('item/'+name);
  put(a+'models/item/'+name,{parent:'minecraft:item/generated',textures:{layer0:'flytech:item/'+name}});
  if(j>=6)recipe(name,['ISI','FCF','IRI'],{I:'iron_ingot',F:'flytech:flight_frame',C:tools[j-6],R:'ae2:fluix_crystal',S:crystals[0]});
 }
 for(let k=0;k<2;k++){
  const en=k===1,desc=description[i][k],t=lang[k],title=en?name.split('_').map(w=>w.charAt(0).toUpperCase()+w.slice(1)).join(' '):(blocks[name]||items[name]);
  t[(block?'block':'item')+'.flytech.'+name]=title;
  let one=area?(en?'Place four at one height and fleet.':'四角同高度、同编号，边线不算入范围。'):ship?(en?'Use the same fleet and grid as the carrier core.':'绑定母舰核心的非零编号，接入同一个 ME 网络。'):big?(en?'Preview the frame at the controller.':'在本机页预览结构。'):block?(en?'Connect to ME or supply FE.':'连接有电的 ME 网络，或在侧面接入 FE。'):j<6?(en?'Use the refinery or press.':'使用星璃精炼厂或奇点压缩机。'):(en?'Equip or hold this item.':'手持使用或穿戴到胸甲栏。');
  let tip=block?(en?'Use upgrade cards. Products wait in the output buffer until a network is available.':'手持 AE 升级卡右击安装。产物优先回网，剩余留在缓存。'):j<6?(en?'Automation supports ME or hoppers.':'可用 ME 或漏斗自动化。'):(en?'For remote access bind a graphite terminal to your fleet.':'远程设备需要同号黑曜终端、中枢或母舰。');
  if(name==='area_farm'){
   one=en?'Place four corners at one height above tilled soil. Supply FE or ME power.':'在耕地上方同高度摆四角。给任一角接入 FE 或有电的 ME。';
   tip=en?'Set a seed ID for mixed storage. Speed cards boost growth and harvest, capacity cards boost yield.':'混存时可指定种子 ID。加速卡催熟、加快收割，容量卡增产。';
  }
  if(name==='area_builder'){
   one=en?'Load a schematic, preview materials, then rotate or mirror before starting.':'输入完整文件名导入，点“预览与材料”检查缺口，可旋转或镜像。';
   tip=en?'Enable auto-supply to craft missing materials through ME. Existing blocks stay intact.':'开自动补料后，ME 用样板合成缺料。已有方块不会被覆盖。';
  }
  let steps=en?['Prepare','Operate','Check']:area?['围成四角','接入电力','检查运行']:['准备','使用','检查'];
  if(big){
    one=en?'Preview the frame in the controller, then build with industrial frames and Starglass Blocks.':'在本机预览结构，备齐工业框架与星璃水晶块，点一键搭建。';
    tip=en?'Keep all parts loaded. Repair missing blocks at the controller.':'保持整个结构区块加载。拆掉框架会停机，可从本机补齐。';
    steps=en?['Place core','Assemble','Check']:['放核心','搭建骨架','检查运行'];
  }
  let values=[desc,one,tip,...steps,one,desc,tip];
  ['purpose','use','tip','step1','step2','step3','play1','play2','play3'].forEach((field,n)=>t['guide.flytech.'+name+'.'+field]=values[n]);
 }
}
// One batch builds a stack of load-bearing rails. A full cube lets the chunk renderer cull interior faces.
{
 const id='industrial_frame',texture=new Sprite(16);
 texture.bevel(0,0,15,15,0x171d28,0x4c5866,0x090c14);
 texture.bevel(2,2,13,13,0x10141d,0x070b10,0x394357);
 texture.chamfer(3,3,12,12,2,0x283140);texture.chamfer(4,4,11,11,2,0x131a25);
 for(let i of [1,13])for(let j of [1,13])texture.bevel(i,j,i+1,j+1,0x52667a,0x7f8a99,0x0c111b);
 for(let i of [1,14]){texture.rect(6,i,9,i,0x59e0fe);texture.rect(i,6,i,9,0x44c9ec);}
 texture.chamfer(5,5,10,10,2,0x315b77);texture.chamfer(6,6,9,9,1,0x101822);
 texture.rect(7,7,8,8,0x9cf6ff);texture.save('block/'+id);
 put(a+'blockstates/'+id,{variants:{'':{model:'flytech:block/'+id}}});
 put(a+'models/block/'+id,{parent:'minecraft:block/cube_all',textures:{all:'flytech:block/'+id}});
 put(a+'models/item/'+id,{parent:'flytech:block/'+id});
 const drop=get(d+'loot_table/blocks/starglass_block');drop.pools[0].entries[0].name='flytech:'+id;put(d+'loot_table/blocks/'+id,drop);
 pick.values.push('flytech:'+id);names.push(id);
 recipe(id,['ISI','SCS','ISI'],{I:'iron_ingot',S:'stone',C:basic},64);
 const values=[['星璃工业框架','搭建七种大型工业设备的实体骨架。','四个铁锭、四个石头和一颗星璃水晶合成 64 个。','在控制器本机页查看材料并一键搭建。','合成','搭建','维修','铁锭放四角，星璃水晶放中心，石头放四边。','从控制器打开结构预览，备齐框架和水晶块。','拆除框架会停机，补齐后自动恢复。'],
 ['Starglass Industrial Frame','Structural block for seven industrial machines.','Four iron ingots, four stone and one Starglass Crystal yield 64 frames.','Check materials in the controller panel.','Craft','Build','Repair','Iron in corners, a crystal in the center and stone on the sides.','Preview and build from the controller.','Replace missing parts to restart.']];
 for(let k=0;k<2;k++){
  lang[k]['block.flytech.'+id]=values[k][0];
  ['purpose','use','tip','step1','step2','step3','play1','play2','play3'].forEach((field,n)=>lang[k]['guide.flytech.'+id+'.'+field]=values[k][n+1]);
 }
}
const frame=get(d+'advancement/flight_frame');
frame.rewards.recipes=[...new Set(frame.rewards.recipes.concat([...names,...Object.keys(items).slice(6)].map(k=>'flytech:'+k)))];
put(d+'advancement/flight_frame',frame);
pick.values=[...new Set(pick.values)].sort();put('data/minecraft/tags/block/mineable/pickaxe',pick);
for(let i=0;i<2;i++)put(a+'lang/'+['zh_cn','en_us'][i],lang[i]);
