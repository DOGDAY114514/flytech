"""Generate the 2.3 controllers, crystal grades and bilingual guide after the base assets."""
from pathlib import Path
import json,shutil
from PIL import Image,ImageDraw
r=Path('src/main/resources');a=r/'assets/flytech';d=r/'data/flytech'
def load(p):return json.loads(p.read_text(encoding='utf8'))
def emit(p,v):p.write_text(json.dumps(v,indent=2,ensure_ascii=False)+'\n',encoding='utf8')
langs={k:load(a/f'lang/{k}.json') for k in ['zh_cn','en_us']}
tag=r/'data/minecraft/tags/block/mineable/pickaxe.json';pick=load(tag)
def guide(key,kind,zh,en):
 for locale,info in zip(langs,[zh,en]):
  title,what,how,tip=info.split('|');t=langs[locale];t[f'{kind}.flytech.{key}']=title
  steps=(['放置控制器','预览并一键搭建','接入能源与 ME'] if locale=='zh_cn' else ['Place the controller','Preview and assemble','Connect power and ME']) if key in machines else (['精炼升级','合成母岩','收获成熟晶簇'] if locale=='zh_cn' else ['Refine crystals','Craft a matrix','Harvest mature clusters'])
  for suffix,val in zip(['purpose','use','tip','step1','step2','step3','play1','play2','play3'],[what,how,tip,*steps,what,how,tip]):t[f'guide.flytech.{key}.{suffix}']=val

def copy(old,key,block=True):
 files=[a/'models/item']
 if block:
  files.extend([a/'blockstates',a/'models/block',d/'loot_table/blocks']);pick['values'].append('flytech:'+key)
 for folder in files:(folder/f'{key}.json').write_text((folder/f'{old}.json').read_text(encoding='utf8').replace(old,key),encoding='utf8')
def tint(src,key,color,kind='block'):
 base=a/f'textures/{kind}';im=Image.open(base/f'{src}.png').convert('RGBA');pixels=[]
 for red,g,b,alpha in im.getdata():
  v=max(red,g,b)/255;floor=min(red,g,b)
  pixels.append((*[min(255,int(floor+(v-floor/255)*c)) for c in color],alpha))
 im.putdata(pixels);im.save(base/f'{key}.png')
 meta=base/f'{src}.png.mcmeta'
 if meta.exists():shutil.copy(meta,base/f'{key}.png.mcmeta')
def shapeless(key,*stuff):
 emit(d/f'recipe/{key}.json',{'type':'minecraft:crafting_shapeless','category':'misc','ingredients':[{'item':'flytech:'+k} for k in stuff],'result':{'id':'flytech:'+key,'count':1}})
machines={
'quantum_copier':('quantum_matrix','reconstructor',0,'ME 量子物质复制中心|消耗电力复制可堆叠样品。|手持物品，在运行设置扫描后启动。|每轮消耗 65536 FE，不接受含附加数据的物品。','ME Quantum Replicator|Replicate plain stackable items with power.|Scan the main hand and start replication.|Each cycle costs 65536 FE. Custom components are excluded.'),
'universal_factory':('fusion_reactor','area_pattern',1,'ME 万能加工工厂|为 ME 提供已识别机器的加工样板。|将机器放进框架内，再接入 ME。|仅提供可安全编码的配方，工具需在库。','ME Universal Factory|Publish supported machine recipes to ME.|Place machines inside the frame and attach ME.|Only encodable processes work. Keep tools in stock.'),
'black_hole':('void_rift','singularity_press',1,'星璃黑洞|吞噬指定物品的多余库存。|输入物品ID,保留数,DELETE 再确认。|每吞噬 512 件可换一个工业奇点，无法撤销。','Starglass Black Hole|Convert excess stock into matter points.|Confirm with item ID,reserve,DELETE.|512 consumed items buy one singularity. This is permanent.'),
'infinite_core':('dimension_core','graphite_storage',0,'ME 无尽存储核心|集中存放物品、流体及网络支持的能量。|完整搭建后从 ME 终端存取。|拆掉框架暂停挂载，修复后恢复。','ME Infinite Storage Core|Store items, fluids and supported energy keys.|Assemble and access from the ME terminal.|A broken frame disconnects storage until repaired.'),
'star_dock':('space_elevator','mothership',2,'星际造船厂|制造母舰、战机和无人机。|绑定非零集群并在运行设置选择建造。|上空需预留舰位，指挥地图可派遣舰船。','Interstellar Shipyard|Build carriers, fighter wings and drones.|Set a fleet ID and use Operations.|Leave launch space above the dock. Dispatch ships on the map.'),
'terraformer':('artificial_sun','area_builder',0,'ME 行星改造器|分批平地、填水、开挖和铺设蓝图。|框选两个对角，再选作业。|改地前输入 CLEAR，填水需要石头。','ME Terraformer|Level, fill water, excavate or build.|Select opposite corners and a task.|Confirm terrain edits with CLEAR. Fill requires stone.'),
'star_gate':('dyson_sphere','portal',2,'星门|把人员、货物、动物或母舰送往航点。|绑定集群并输入目标航点编号。|落点必须已加载且安全，每次需要 8192 FE。','Stargate|Send players, cargo, animals or carriers to a waypoint.|Bind a fleet and enter a waypoint number.|Use a safe loaded destination. Each trip costs 8192 FE.')}
grades=['stellar','singularity','genesis'];colors=[(255,157,56),(178,88,255),(62,255,194)]
for i,(key,(src,core,g,zh,en)) in enumerate(machines.items()):
 copy(src,key);guide(key,'block',zh,en);color=[(65,239,255),(128,180,255),(194,92,255),(55,255,216),(75,173,255),(250,182,86),(72,255,159)][i]
 tint(src+'_rim',key+'_rim',color)
 im=Image.new('RGB',(16,16),(8,12,23));draw=ImageDraw.Draw(im);draw.rounded_rectangle((0,0,15,15),3,outline=(54,76,89));draw.rounded_rectangle((1,1,14,14),3,outline=(21,31,46))
 if key=='black_hole':draw.ellipse((4,4,11,11),outline=color);draw.line((2,10,13,5),fill=(255,190,95));draw.ellipse((6,6,9,9),fill=(0,0,0))
 elif key=='star_gate':draw.ellipse((3,2,12,13),outline=color,width=2);draw.ellipse((6,5,9,10),outline='white')
 elif key=='infinite_core':draw.line([(2,8),(5,5),(10,10),(13,7),(10,5),(5,10),(2,8)],fill=color,width=2)
 elif key=='star_dock':draw.polygon([(8,2),(12,12),(8,10),(3,12)],outline=color);draw.line((8,6,8,11),fill='white')
 elif key=='terraformer':
  for h in [4,7,10]:draw.line([(3,h),(8,h+2),(12,h)],fill=color)
 elif key=='quantum_copier':draw.rectangle((3,3,9,9),outline=color);draw.rectangle((6,6,12,12),outline='white')
 else:
  for x in [3,9]:
   for y in [3,9]:draw.rectangle((x,y,x+3,y+3),outline=color)
 im.save(a/f'textures/block/{key}.png')
 rec=load(d/'recipe/dyson_sphere.json');rec['key']['C']['item']='flytech:'+core;rec['key']['S']['item']='flytech:'+grades[g]+'_starglass';rec['result']['id']='flytech:'+key;emit(d/f'recipe/{key}.json',rec)
prev='eternal';matrix='flawless_budding_starglass'
for grade,zh,color in zip(grades,['恒星','奇点','创世'],colors):
 key=grade+'_starglass';bud=grade+'_budding_starglass';title=grade.title()+' Starglass';copy('eternal_starglass',key,False);tint('eternal_starglass',key,color,'item');copy('flawless_budding_starglass',bud);tint('flawless_budding_starglass',bud,color)
 guide(key,'item',zh+'星璃|用于制造高级工业巨构。|将四颗前一级星璃放入精炼机。|也可以培育同级母岩获取。',title+'|Used in advanced industrial controllers.|Refine four crystals of the previous tier.|Matching matrices provide a renewable supply.')
 guide(bud,'block',zh+'星璃母岩|长出能产出'+zh+'星璃的晶簇。|在母岩侧面留出空间，等待四个生长阶段。|使用非精准采集工具或星璃培育器收获。',title+' Matrix|Grow clusters of '+title+'.|Leave free faces and wait for four stages.|Harvest with a garden or without Silk Touch.')
 shapeless(bud,matrix,key,key,'starglass_heart');prev=grade;matrix=bud
for loc,t in langs.items():emit(a/f'lang/{loc}.json',t)
pick['values']=sorted(set(pick['values']));emit(tag,pick)
for f in machines:
 for entry in load(d/f'recipe/{f}.json')['key'].values():
  if entry['item'].startswith('flytech:'):assert (a/'models/item'/(entry['item'][8:]+'.json')).exists(),entry
