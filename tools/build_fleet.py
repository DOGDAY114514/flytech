import json
from pathlib import Path

r=Path('src/main/resources')
a=r/'assets/flytech'
d=r/'data/flytech'
def load(p): return json.loads(p.read_text(encoding='utf8'))
def write(p,x):
 p.write_text(json.dumps(x,ensure_ascii=False,indent=2)+'\n',encoding='utf8',newline='\n')
data={
'hangar':('无人机停机坪','Drone Hangar','builder','hopper','cyan',
'派遣实体无人机搬运、建造、修复或警戒|接入 ME 后选择任务并启动。切换任务会召回无人机。|修复按原选区补洞。读取个人蓝图后原点改为停机坪东侧。|绑定容器|派遣|返航|用框选器选箱子为 A 点，在停机坪绑定 A。|保持搬运模式，启动后无人机飞向箱子。|无人机带货返航，存入 ME 并补充电量。',
'Dispatch couriers, builders, repair crews or guards|Connect to ME, choose a task and start. Changing task recalls the fleet.|Repair uses the captured site. Loading a saved plan moves its origin east of the pad.|Bind chest|Dispatch|Return|Select the chest as A and bind A at the hangar.|Start courier mode. A drone flies to the chest.|It returns with cargo, deposits into ME and charges.'),
'mothership':('天空母舰核心','Sky Carrier Core','hangar','nether_star','violet',
'随船平移已装配的飞行工厂|用框选器包住核心、停机坪、飞行器和控制器，标记船体。|所有设备须同组联网。把乘客头顶空间也框入，先召回无人机。|组装|标记船体|预检并移动|核心和停机坪接入锚定的 ME 飞行器网络。|选两个对角，在核心标记船体和乘客区。|平板集群页输入 8,0,0，预检后确认向东移动。',
'Translate an assembled airborne factory|Select the core, hangar, anchored flyer and controller. Mark the hull.|Bind one fleet and grid. Include headroom for passengers and recall all drones.|Assemble|Mark hull|Move|Connect a core and hangar to the anchored flyer grid.|Select both corners and mark the hull including passengers.|Enter 8,0,0 in Fleets. Check and confirm an eastward move.'),
'projector':('全息投影仪','Hologram Projector','graphite_terminal','amethyst_cluster','cyan',
'旋转展示蓝图的缩小模型|接入 ME，导入选区或读取个人蓝图，再启动。|大型蓝图按比例采样，最多显示 192 块。|框选|导入|投影|选择建筑两个对角。|把选区导入投影仪，也可读取保存的蓝图。|启动后机身上方出现旋转缩略模型。',
'Preview a rotating miniature of a blueprint|Connect to ME, capture a selection or load a personal plan, then start.|Large plans are sampled at up to 192 blocks.|Select|Import|Project|Choose opposite corners of the structure.|Capture it at the projector or read a saved blueprint.|Start the projector to rotate the model above the lens.'),
'portal':('空间传送门','Spatial Gate','spatial','ender_eye','spatial',
'踏上已配对的平台传送|两端绑定相同非零集群、频段和 ME 网络，再分别激活。|出口上方留两格。潜行暂不传送，走下平台才能再次触发。|配对|激活|穿越|接入同一网络并绑定相同集群。|设置相同频段并激活两端，每个频段只放一对。|走上入口，消耗 4096 AE 抵达另一端。',
'Step onto a linked gate to warp|Use the same nonzero fleet, band and ME grid. Activate both ends.|Leave two blocks clear. Sneak to bypass. Step off before using it again.|Pair|Activate|Warp|Link both gates to the same grid and fleet.|Set a matching band and activate exactly two gates.|Step on the pad to travel for 4096 AE.'),
'wireless_interface':('无线 ME 接口','Wireless ME Interface','logistics','ender_chest','logistics',
'远程导入或导出物品和流体|选已加载的容器为 A，在接口绑定并运行。|操作容器顶面。导出需过滤芯片和资源 ID，默认距离 64 格。|选择容器|绑定 A|传输|用框选器选箱子或储罐为 A 点。|接口接入 ME，点击绑定 A。|启动后默认导入。安装过滤芯片可指定导出。',
'Move items and fluids remotely|Select a loaded container as A. Bind it at the interface and start.|Uses the top face within 64 blocks. Export needs a filter chip and ID.|Select|Bind A|Transfer|Mark the chest or tank as A.|Connect the interface to ME and bind A.|Start to import. Add a filter chip and ID for export.'),
'fabricator':('合成飞行器','Fabrication Flyer','builder','crafter','gold',
'为缺料的建造设备申请 ME 自动合成|与建造机或停机坪绑定同一集群并接入同一 ME 网络。|准备合成 CPU、样板供应器、相应样板和原料。|建造缺料|提交合成|继续施工|建造机遇到缺失的方块会等待。|开启合成飞行器，向 ME 合成 CPU 提交需求。|材料回到网络后，建造机继续放置。',
'Request missing construction materials from ME|Share a grid and fleet with a builder or hangar. Enable requests.|Provide a crafting CPU, pattern provider, patterns and ingredients.|Shortage|Request|Resume|A missing block stalls the builder.|Enable the flyer to request a job from ME.|The builder resumes when the output reaches storage.'),
'stock_keeper':('库存管理飞行器','Stock Keeper','fabricator','comparator','cyan',
'低于目标库存时自动补货|设置一个物品 ID 和保留量，启动后按缺口申请合成。|需要可用样板和 CPU。每次最多请求 256 件。|指定物品|设置下限|补货|接入 ME，输入 iron_block 并点击物品 ID。|输入 64，点击保留量，再启动。|库存少于 64 时自动申请合成差额。',
'Keep a minimum stock through ME crafting|Set one item ID and a target amount. Start to order deficits.|A pattern and CPU are required. Each request is capped at 256.|Choose|Set target|Restock|Connect to ME. Enter iron_block and set the item ID.|Enter 64, set the target, then start.|Request the shortfall whenever stock falls below 64.'),
'recycler':('智能垃圾处理器','Overflow Recycler','graphite_storage','composter','harvester',
'压缩超额库存，或明确启用销毁|设单个物品 ID 和保留量，启动后默认九合一。|输入 DELETE 才能启用不可逆销毁。修改物品或数量会关闭销毁。|指定物品|保留库存|压缩|输入 iron_ingot，设置物品 ID。|保留量设 64，再启动。|每多出 9 个铁锭就压成 1 个铁块。',
'Compress overflow or explicitly enable disposal|Set one item ID and a reserve. Start for safe nine-to-one packing.|Type DELETE to enable irreversible disposal. Editing settings disarms it.|Choose|Reserve|Pack|Set the item ID to iron_ingot.|Reserve 64 and start.|Every 9 extra ingots become an iron block.')
}
for loc,index in [('zh_cn',5),('en_us',6)]:
 p=a/'lang'/(loc+'.json')
 lang=load(p)
 for k,v in data.items():
  lang['block.flytech.'+k]=v[index-5]
  for suffix,text in zip(['purpose','use','tip','step1','step2','step3','play1','play2','play3'],v[index].split('|'),strict=True):
   lang['guide.flytech.'+k+'.'+suffix]=text
 lang['entity.flytech.scout']='作业无人机' if index==5 else 'Utility Drone'
 write(p,lang)
for k,(cn,en,parent,core,light,*_) in data.items():
 state={'variants':{'':{'model':'flytech:block/'+k}}}
 write(a/'blockstates'/(k+'.json'),state)
 recipe=load(d/'recipe/builder.json')
 lens='minecraft:amethyst_shard' if k in ('hangar','recycler') else 'flytech:starglass_crystal'
 if k=='mothership': lens='flytech:starglass_block'
 recipe.update(pattern=['IFI','ACA','IRI'],key={i:{'item':s} for i,s in zip('IFACR',['minecraft:iron_ingot','flytech:flight_frame',lens,'minecraft:'+core,'flytech:'+parent])})
 recipe['result']['id']='flytech:'+k
 write(d/'recipe'/(k+'.json'),recipe)
 adv=load(d/'advancement/builder.json')
 adv['parent']='flytech:'+parent
 adv['criteria']['acquired']['conditions']['items'][0]['items']='flytech:'+k
 adv['display'].update(icon={'id':'flytech:'+k},title={'translate':'block.flytech.'+k},description={'translate':'guide.flytech.'+k+'.use'},frame='challenge' if k=='mothership' else 'task')
 adv.pop('rewards',None)
 write(d/'advancement'/(k+'.json'),adv)
 loot=load(d/'loot_table/blocks/builder.json')
 loot['pools'][0]['entries'][0]['name']='flytech:'+k
 write(d/'loot_table/blocks'/(k+'.json'),loot)
 def cube(x,y,z,X,Y,Z,t):
  model['elements'].append({'from':[x,y,z],'to':[X,Y,Z],'faces':{face:{'texture':'#'+t,'uv':[0,0,16,16]} for face in 'up down north south east west'.split()}})
 if k in ('fabricator','stock_keeper'):
  for kind in ['block','item']:
   model=load(a/('models/'+kind+'/builder.json'))
   model['textures']['light_builder']='flytech:block/light_'+light
   model['textures']['accent']='flytech:block/light_'+light
   for x in ([6,9] if k=='fabricator' else [5,7.5,10]):
    cube(x,2,5,x+1,6,11,'graphite')
    cube(x,1.8,6,x+1,2,10,'accent')
   write(a/('models/'+kind+'/'+k+'.json'),model)
  continue
 tex={'particle':'graphite','frame':'graphite','inset':'inset','edge':'alloy','accent':'light_'+light,'lens':{'projector':'graphite_terminal_top','mothership':'graphite_storage_top','recycler':'graphite_storage','wireless_interface':'graphite_terminal'}.get(k,'graphite_cable')}
 model={'parent':'minecraft:block/block','textures':{key:'flytech:block/'+val for key,val in tex.items()},'elements':[]}
 cube(0,0,0,16,2,16,'frame')
 cube(1,2,1,15,13,15,'inset')
 cube(0,13,0,16,15,16,'frame')
 cube(3,15,3,13,16,13,'lens')
 for x in [0,13]:
  for z in [0,13]:
   cube(x,2,z,x+3,15,z+3,'frame')
   cube(x,15,z,x+3,16,z+3,'edge')
   cube(x,10,z,x+3,11,z+3,'accent')
 for x in (0,15):
  cube(x,3,4,x+1,9,12,'lens')
  cube(4,3,x,12,9,x+1,'lens')
  cube(4,11,x,12,12,x+1,'accent')
  cube(x,11,4,x+1,12,12,'accent')
 for x in [2,13]:
  cube(x,15,3,x+1,16,13,'accent')
  if k!='hangar': cube(3,15,x,13,16,x+1,'accent')
 if k=='hangar':
  for x in [5,10]:cube(x,16,5,x+1,16.1,11,'accent')
  cube(6,16,7.5,10,16.1,8.5,'accent')
 elif k=='projector':
  cube(5,16,5,11,16.4,11,'accent')
  cube(6,16.4,6,10,17,10,'inset')
 elif k=='recycler':
  for x in [4,6,8,10]:cube(x,16,4,x+1,16.3,12,'edge')
 elif k=='wireless_interface':
  for x in [4,11]:
   cube(x,16,7,x+1,18,9,'edge')
   cube(x,18,7,x+1,19,9,'accent')
 elif k=='mothership':
  cube(5,16,5,11,17,11,'frame')
  cube(6,17,6,10,18,10,'accent')
 write(a/'models/block'/(k+'.json'),model)
 write(a/'models/item'/(k+'.json'),{'parent':'flytech:block/'+k})
for p in (d/'advancement').glob('*.json'):
 adv=load(p)
 if p.stem not in data:
  adv['display']['description']={'translate':'guide.flytech.'+('flight_card' if p.stem.startswith('flight_card_') else p.stem)+'.use'}
 if p.stem.startswith('flight_card_'):
  adv['display']['description']['with']=[{'text':p.stem[12:].upper()}]
 for k,v in data.items():
  if v[2]==p.stem:
   recipes=adv.setdefault('rewards',{}).setdefault('recipes',[])
   if 'flytech:'+k not in recipes: recipes.append('flytech:'+k)
 write(p,adv)
p=r/'data/minecraft/tags/block/mineable/pickaxe.json'
values=load(p)
values['values']=sorted(set(values['values'])|{'flytech:'+f.stem for f in (a/'blockstates').glob('*.json') if f.stem!='energy_floor'})
write(p,values)

missions={
 'delivery':('hangar','初次返航','无人机把货物运回 ME 网络','First Delivery','Return cargo to ME with a courier'),
 'build':('hangar','空中施工','让建造蜂群放置一块建材','Aerial Assembly','Place a block with the swarm'),
 'patch':('hangar','修复如初','让无人机填补蓝图中的空缺','Good as New','Repair a missing block from a plan'),
 'guard':('hangar','守卫领空','让警戒无人机击中敌对生物','Air Patrol','Hit a hostile mob with a drone'),
 'warp':('portal','一步千里','通过已配对的空间传送门','One Giant Step','Walk through a linked gate'),
 'order':('fabricator','按需生产','用合成或库存飞行器提交一笔 ME 合成任务','On Demand','Submit an ME job with a crafting or stock flyer'),
 'voyage':('mothership','母舰首航','驾驶装配完成的母舰移动一次','Maiden Voyage','Move an assembled carrier')
}
folder=d/'advancement/missions'
folder.mkdir(exist_ok=True)
for locale,idx in [('zh_cn',1),('en_us',3)]:
 p=a/'lang'/(locale+'.json')
 lang=load(p)
 for k,v in missions.items():
  key='advancement.flytech.mission.'+k
  lang[key]=v[idx]
  lang[key+'.desc']=v[idx+1]
  title={'translate':key}
  desc={'translate':key+'.desc'}
  icon={'id':'flytech:'+v[0]}
  display=dict(title=title,description=desc,icon=icon,frame='challenge' if k=='voyage' else 'goal',announce_to_chat=False)
  write(folder/(k+'.json'),dict(parent='flytech:'+v[0],display=display,criteria={'done':{'trigger':'minecraft:impossible'}}))
 write(p,lang)
