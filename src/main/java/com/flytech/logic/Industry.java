package com.flytech.logic;

import appeng.api.networking.IGrid;
import appeng.api.stacks.*;
import com.flytech.FlyTechConfig;
import com.flytech.net.FleetPacket;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.parameters.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.*;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;
import static appeng.api.config.Actionable.*;
import static com.flytech.logic.Automation.SOURCE;

/** Server-owned orders. Clients choose a chart row or a hotbar slot, never coordinates or loot IDs. */
final class Industry {
    private static final List<String> MODES=List.of("laser","remote","void","bio","build","cargo");
    private CompoundTag data=new CompoundTag();
    final StockPlanner planner=new StockPlanner();
    private final Map<String,String> notes=new HashMap<>();
    private long lastFlash=-100;
    private int localScan,remoteScan,slot;
    private String state="待机";

    void save(CompoundTag t,HolderLookup.Provider regs) {
        var n=data.copy(); planner.save(n,regs); t.put("industry",n);
    }
    void read(CompoundTag t,HolderLookup.Provider regs) {
        data=t.getCompound("industry").copy();
        planner.read(data,regs); data.remove("goals"); data.remove("sample");
    }
    private FlightLog.Point site(Flagship ship) {
        return FlightLog.get((ServerLevel)ship.level()).chart(ship.fleet).get(data.getLong("site"));
    }
    void cancelMining(){data.putBoolean("remote",false);}
    String bind(FlightLog.Point point) {
        data.putLong("site",point.id()); remoteScan=0;
        for(String mode:List.of("remote","build","cargo")) data.putBoolean(mode,false);
        data.putInt("cursor",0);
        return "作业点 · "+point.name()+"，请重新启动远程作业";
    }
    private AEItemKey item(Flagship ship,String tag) {
        if(!data.contains(tag)) return null;
        return AEKey.fromTagGeneric(ship.registryAccess(),data.getCompound(tag)) instanceof AEItemKey k?k:null;
    }
    private boolean ore(AEKey k) {
        return k instanceof AEItemKey i && i.getItem() instanceof BlockItem b
                && b.getBlock().defaultBlockState().is(Tags.Blocks.ORES)
                && !b.getBlock().defaultBlockState().hasBlockEntity()
                && !FlyTechConfig.protectedBlocks().contains(b.getBlock());
    }
    String action(Flagship ship,ServerPlayer p,String input) {
        var a=input.split(" ",2);
        String op=a[0];
        int num=a.length>1?Integer.parseInt(a[1]):0;
        if(op.equals("pick") && a.length>1 && num>=0 && num<9) {
            var stack=p.getInventory().getItem(num);
            if(stack.isEmpty()) return "快捷栏此格为空";
            planner.sample=AEItemKey.of(stack);
            return "已取样 · "+stack.getHoverName().getString();
        }
        if(op.equals("next")) return planner.next();
        if(op.equals("keep") && a.length>1 && num>=0) return planner.set(num);
        if(op.equals("plan") && num>0) return planner.plan(FlightLog.port(p.serverLevel(),ship.fleet,ship.uplink,false),planner.sample,num,true);
        if(op.equals("halt")) {
            for(var mode:MODES) data.putBoolean(mode,false);
            planner.cancel(); data.putBoolean("hold",true);
            return "已关闭所有作业并暂停补货，已提交的 ME 订单继续执行";
        }
        if(op.equals("hold")) {
            planner.cancel(); data.putBoolean("hold",!data.getBoolean("hold"));
            return data.getBoolean("hold")?"自动补货已暂停":"自动补货已恢复";
        }
        if(op.equals("import")) {
            var tmp=new CompoundTag();
            var text=Automation.capture(p,null,tmp);
            if(tmp.contains("plan")) {
                data.put("plan",tmp.get("plan")); data.putInt("cursor",0); data.putBoolean("build",false);
            }
            return text;
        }
        var point=site(ship);
        if(op.equals("scan")) {
            if(point==null) return "先在航点页指定生物附近的作业点";
            var world=point.level(p.serverLevel());
            if(world==null) return "维度不可用";
            if(!world.isLoaded(point.pos())) {
                world.getChunkSource().addRegionTicket(TicketType.PORTAL,new ChunkPos(point.pos()),2,point.pos());
                return "正在加载作业点，请稍后再扫描";
            }
            var mob=world.getEntitiesOfClass(Mob.class,new AABB(point.pos()).inflate(12),
                    m->m.isAlive() && m.getMaxHealth()<=100 && !m.isBaby() && !(m instanceof TamableAnimal)
                            && m.getType().getCategory()!=MobCategory.MISC
                            && Claims.allowed(world,m.blockPosition(),p.getUUID())).stream()
                    .min(Comparator.comparingDouble(e->e.distanceToSqr(point.pos().getCenter()))).orElse(null);
            if(mob==null) return "12 格内没有可扫描的普通成年生物";
            data.putString("mob",BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString());
            data.putBoolean("bio",false);
            effect(world,mob.position(),mob.position().add(0,4,0),3);
            return "已扫描 "+mob.getType().getDescription().getString();
        }
        if(!MODES.contains(op)) return "未知作业";
        if(data.getBoolean(op)) { data.putBoolean(op,false); return "已停止作业"; }
        if(List.of("build","remote","cargo").contains(op) && point==null) return "请先在航点页选作业点";
        if(op.equals("void")) {
            if(!ore(planner.sample)) return "请选择矿石方块作为样本";
            data.put("ore",AEItemKey.of(((AEItemKey)planner.sample).getItem()).toTagGeneric(ship.registryAccess()));
        }
        if(op.equals("bio") && !data.contains("mob")) return "请先扫描生物";
        if(op.equals("cargo")) {
            if(!(planner.sample instanceof AEItemKey)) return "请选择要投放的物品样本";
            data.put("feed",planner.sample.toTagGeneric(ship.registryAccess()));
        }
        if(op.equals("build")) {
            int size=data.getList("plan",10).size();
            if(size==0) return "请先用框选器选区并导入蓝图";
            if(data.getInt("cursor")>=size) data.putInt("cursor",0);
        }
        notes.remove(op); data.putBoolean(op,true);
        return "作业已启动";
    }
    CompoundTag snapshot(Flagship ship,int page) {
        var n=new CompoundTag();
        var point=site(ship);
        n.putString("site",point==null?"未绑定 · 请在航点页选择":point.name()+" / "+point.dimension().replace("minecraft:","")+" "+point.pos().toShortString());
        for(var mode:MODES) {
            n.putBoolean(mode,data.getBoolean(mode));
            n.putString(mode+"Info",data.getBoolean(mode)?notes.getOrDefault(mode,"等待作业"):"已关闭");
        }
        n.putBoolean("hold",data.getBoolean("hold"));
        n.putString("state",state);
        for(String key:List.of("feed","ore")) {
            var i=item(ship,key);
            n.putString(key,i==null?"未设":i.getDisplayName().getString());
        }
        var mobId=ResourceLocation.tryParse(data.getString("mob"));
        if(mobId!=null && BuiltInRegistries.ENTITY_TYPE.containsKey(mobId))
            n.putString("mob",BuiltInRegistries.ENTITY_TYPE.get(mobId).getDescription().getString());
        n.putInt("cursor",data.getInt("cursor")); n.putInt("size",data.getList("plan",10).size());
        planner.snapshot(n,ship.network(false));
        int max=Math.max(0,(planner.report.size()-1)/3);
        page=Math.clamp(page,0,max);
        n.putInt("page",page); n.putInt("max",max);
        for(int i=0;i<3 && page*3+i<planner.report.size();i++) n.putString("line"+i,planner.report.get(page*3+i));
        return n;
    }
    void tick(Flagship ship,ServerLevel l) {
        long now=l.getGameTime();
        if(now%5!=0) return;
        var owner=ship.owner==null?null:l.getServer().getPlayerList().getPlayer(ship.owner);
        if(owner==null || !ship.manage(owner) || !owner.mayBuild()) {
            planner.cancel(); state="等待舰主在线并具备建造权限"; return;
        }
        var port=FlightLog.port(l,ship.fleet,ship.uplink,now%80==0 && MODES.stream().anyMatch(data::getBoolean));
        if(port==null || !port.mayOperate(owner)) { planner.cancel(); state="等待授权的在线 ME 端口"; return; }
        var g=port.gridNode().getGrid();
        if(!data.getBoolean("hold") || planner.previewing()) planner.tick(port,now);
        state="ME 在线";
        if(ship.workshop.hasOutput()) { state="等待回存 · 请腾出 ME 空间"; return; }
        var point=site(ship);
        var world=point==null?null:point.level(l);
        if(world!=null && now%80==0 && (data.getBoolean("remote") || data.getBoolean("cargo") || data.getBoolean("build")))
            world.getChunkSource().addRegionTicket(TicketType.PORTAL,new ChunkPos(point.pos()),2,point.pos());
        for(String mode:MODES) {
            if(!data.getBoolean(mode) || ship.workshop.hasOutput()) continue;
            if((mode.equals("bio") || mode.equals("void")) && now%20!=0) continue;
            if(List.of("remote","build","cargo").contains(mode) && (world==null || !world.isLoaded(point.pos()))) {
                notes.put(mode,point==null?"航点已删除":"等待区块"); continue;
            }
            try {
                String note=switch(mode) {
                    case "laser" -> mine(ship,l,ship.blockPosition(),owner,g,false);
                    case "remote" -> mine(ship,world,point.pos(),owner,g,true);
                    case "void" -> generate(ship,g);
                    case "bio" -> simulate(ship,l,g);
                    case "build" -> build(ship,world,point.pos(),owner,g);
                    default -> transfer(ship,world,point.pos().below(),owner,g);
                };
                notes.put(mode,note);
                ship.workshop.deliver(g);
            } catch(RuntimeException ex) {
                data.putBoolean(mode,false); state="作业异常已暂停 · "+mode;
                com.flytech.FlyTech.LOGGER.warn("Paused industrial operation {}",mode,ex);
            }
        }
    }
    private boolean allowed(ServerLevel l,BlockPos pos,ServerPlayer p) {
        return l.isInWorldBounds(pos) && l.getWorldBorder().isWithinBounds(pos) && l.isLoaded(pos)
                && l.mayInteract(p,pos) && Claims.allowed(l,pos,p.getUUID());
    }
    private String mine(Flagship ship,ServerLevel l,BlockPos base,ServerPlayer p,IGrid g,boolean remote) {
        int top=Math.min(base.getY()-1,l.getMaxBuildHeight()-1);
        int depth=top-l.getMinBuildHeight()+1;
        if(depth<=0) return "高度越界";
        var tool=new ItemStack(Items.NETHERITE_PICKAXE);
        for(int i=0;i<768;i++) {
            int index=Math.floorMod(remote?remoteScan++:localScan++,depth*31*31);
            int column=index/depth;
            var at=new BlockPos(base.getX()+(column%31+15)%31-15,top-index%depth,base.getZ()+(column/31+15)%31-15);
            if(!l.isLoaded(at)) continue;
            var s=l.getBlockState(at);
            if(!s.is(Tags.Blocks.ORES) || s.hasBlockEntity() || s.getDestroySpeed(l,at)<0
                    || FlyTechConfig.protectedBlocks().contains(s.getBlock()) || !allowed(l,at,p)
                    || s.requiresCorrectToolForDrops() && !tool.isCorrectToolForDrops(s)) continue;
            if(NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(l,at,s,p)).isCanceled() || l.getBlockState(at)!=s) continue;
            if(!Fleet.pay(g,remote?512:256)) return "缺电";
            var drops=Block.getDrops(s,l,at,null,p,tool);
            if(!l.removeBlock(at,false)) continue;
            drops.forEach(ship.workshop::collect);
            var start=remote?base.getCenter().add(0,12,0):ship.position();
            effect(l,at.getCenter(),start,remote?1:0);
            if(remote) deck(ship,1);
            return "采出 "+s.getBlock().getName().getString();
        }
        return "扫描 31 × 31";
    }
    private String generate(Flagship ship,IGrid g) {
        var k=item(ship,"ore");
        if(!ore(k)) return "矿物失效";
        if(!Fleet.pay(g,2048)) return "缺 2048 AE";
        ship.workshop.collect(k.toStack(1)); deck(ship,2);
        return "生成 1 / 秒";
    }
    private String simulate(Flagship ship,ServerLevel l,IGrid g) {
        var id=ResourceLocation.tryParse(data.getString("mob"));
        if(id==null || !BuiltInRegistries.ENTITY_TYPE.containsKey(id)
                || !(BuiltInRegistries.ENTITY_TYPE.get(id).create(l) instanceof Mob mob)) return "样本失效";
        if(!Fleet.pay(g,1024)) return "缺 1024 AE";
        mob.setPos(ship.position());
        var params=new LootParams.Builder(l).withParameter(LootContextParams.THIS_ENTITY,mob)
                .withParameter(LootContextParams.ORIGIN,mob.position())
                .withParameter(LootContextParams.DAMAGE_SOURCE,l.damageSources().generic())
                .create(LootContextParamSets.ENTITY);
        var loot=l.getServer().reloadableRegistries().getLootTable(mob.getType().getDefaultLootTable());
        var drops=loot.getRandomItems(params);
        drops.forEach(ship.workshop::collect);
        deck(ship,3);
        return "掉落 "+drops.stream().mapToInt(ItemStack::getCount).sum()+" 件";
    }
    private String transfer(Flagship ship,ServerLevel l,BlockPos at,ServerPlayer p,IGrid g) {
        var key=item(ship,"feed");
        if(key==null || !allowed(l,at,p) || FlyTechConfig.protectedBlocks().contains(l.getBlockState(at).getBlock())) return "目标不可用";
        if(l.getBlockEntity(at) instanceof com.flytech.blockentity.OwnedMachine m && !m.mayOperate(p)) return "无权限";
        var in=l.getCapability(Capabilities.ItemHandler.BLOCK,at,Direction.UP);
        var out=l.getCapability(Capabilities.ItemHandler.BLOCK,at,Direction.DOWN);
        if(in==null && out==null) return "请标记机器顶面";
        var inv=g.getStorageService().getInventory();
        if(!Fleet.pay(g,16)) return "缺电";
        int sent=0,got=0;
        if(in!=null && in.getSlots()<=256) {
            var stack=key.toStack(Math.min(64,key.getItem().getDefaultMaxStackSize()));
            int room=stack.getCount()-ItemHandlerHelper.insertItemStacked(in,stack.copy(),true).getCount();
            if(room>0) {
                int n=(int)inv.extract(key,room,MODULATE,SOURCE);
                if(n>0) {
                    var left=ItemHandlerHelper.insertItemStacked(in,key.toStack(n),false);
                    sent=n-left.getCount();
                    ship.workshop.collect(left);
                }
            }
        }
        if(out!=null && out.getSlots()>0) {
            for(int i=0;i<Math.min(16,out.getSlots());i++) {
                int j=Math.floorMod(slot++,out.getSlots());
                var candidate=out.extractItem(j,64,true);
                if(candidate.isEmpty() || key.equals(AEItemKey.of(candidate))) continue;
                var picked=out.extractItem(j,64,false);
                got=picked.getCount(); ship.workshop.collect(picked); break;
            }
        }
        if(sent+got>0) effect(l,at.getCenter(),at.getCenter().add(0,3,0),5);
        return "投 "+sent+"  收 "+got;
    }
    private String build(Flagship ship,ServerLevel l,BlockPos base,ServerPlayer p,IGrid g) {
        var plan=data.getList("plan",10);
        int cursor=data.getInt("cursor");
        var inv=g.getStorageService().getInventory();
        for(int i=0;i<32 && cursor<plan.size();i++) {
            var entry=plan.getCompound(cursor);
            int off=entry.getInt("offset");
            var pos=base.offset(off%64,off/4096,off/64%64);
            if(l.isInWorldBounds(pos) && l.getWorldBorder().isWithinBounds(pos) && !l.isLoaded(pos)) {
                l.getChunkSource().addRegionTicket(TicketType.PORTAL,new ChunkPos(pos),2,pos);
                return "加载建造区块";
            }
            if(!allowed(l,pos,p)) return "越界或受保护";
            var block=BuiltInRegistries.BLOCK.get(ResourceLocation.parse(entry.getString("block")));
            var s=block.defaultBlockState();
            if(!l.isEmptyBlock(pos) || !Automation.simple(l,pos,s) || !s.canSurvive(l,pos)) {
                data.putInt("cursor",++cursor); continue;
            }
            if(!l.isUnobstructed(s,pos,net.minecraft.world.phys.shapes.CollisionContext.empty())) return "等待实体离开";
            var key=AEItemKey.of(block.asItem());
            if(inv.extract(key,1,SIMULATE,SOURCE)!=1) return "缺 "+key.getDisplayName().getString();
            if(!Fleet.pay(g,32)) return "缺电";
            if(inv.extract(key,1,MODULATE,SOURCE)!=1) return "等待材料";
            var snap=BlockSnapshot.create(l.dimension(),l,pos);
            if(!l.setBlock(pos,s,2)) { ship.workshop.collect(key.toStack(1)); return "放置失败"; }
            if(EventHooks.onBlockPlace(p,snap,Direction.UP)) {
                snap.restore(); ship.workshop.collect(key.toStack(1)); return "禁止放置";
            }
            l.updateNeighborsAt(pos,block);
            data.putInt("cursor",++cursor);
            effect(l,pos.getCenter(),pos.getCenter().add(0,4,0),4);
            return "建造中";
        }
        if(cursor>=plan.size()) data.putBoolean("build",false);
        return "检查蓝图";
    }
    void fabricate(Flagship ship,String type) {
        long time=ship.level().getGameTime();
        if(time-lastFlash<8) return;
        lastFlash=time;
        for(var f:ship.layout()) if(ship.installed(f) && f.title.equals(type)) {
            var pos=ship.position().add(new Vec3(f.x,44,f.z+ship.extra()*.5).yRot((float)Math.toRadians(-ship.getYRot())));
            effect((ServerLevel)ship.level(),pos,pos.add(0,10,0),6);
            return;
        }
    }
    private void deck(Flagship ship,int mode) {
        var pos=ship.position().add(new Vec3(-18+(mode%4)*10,41,ship.extra()*.5-18)
                .yRot((float)Math.toRadians(-ship.getYRot())));
        effect((ServerLevel)ship.level(),pos,pos.add(0,9,0),mode);
    }
    static void effect(ServerLevel level,Vec3 end,Vec3 start,int mode) {
        var n=new CompoundTag();
        n.putInt("industryFx",mode);
        n.putLong("end",BlockPos.containing(end).asLong()); n.putLong("start",BlockPos.containing(start).asLong());
        n.putString("dim",level.dimension().location().toString());
        for(var p:level.players()) if(p.distanceToSqr(start)<256*256 || p.distanceToSqr(end)<192*192)
            PacketDistributor.sendToPlayer(p,new FleetPacket(n));
        if(mode<2 || level.getGameTime()%40==0) level.playSound(null,BlockPos.containing(end),
                mode<2?SoundEvents.BEACON_DEACTIVATE:SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.BLOCKS,.32f,.9f+mode*.12f);
    }
}
