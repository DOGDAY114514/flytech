package com.flytech.logic;

import appeng.api.stacks.*;
import com.flytech.blockentity.FleetMachine;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.*;
import java.util.*;

final class MegaWorks {
    static final Set<String> IDS=Set.of("quantum_copier","universal_factory","black_hole","infinite_core","star_dock","terraformer","star_gate");
    static void off(Plant p){
        if(p.id.equals("universal_factory"))p.m.deck.factories(Set.of());
        Resources.publish(p,Set.of());
    }
    static void snapshot(Plant p,CompoundTag n){
        if(p.id.equals("star_dock"))FleetOps.snapshot(p,n);
    }
    static boolean run(ServerLevel l,Plant p){
        var m=p.m;var o=m.options;
        if(!IDS.contains(p.id)){Resources.update(l,p);return false;}
        if(p.id.equals("infinite_core")){
            boolean on=m.isOnline();m.syncVisual(on,new int[0]);m.report=on?"在线 · "+m.vault.view().size()+" 种资源":"等待 ME 网络";return true;
        }
        p.flush();m.report="待命";
        switch(p.id){
            case "quantum_copier" -> {
                var sample=p.selected();
                if(sample==Items.AIR||!o.getBoolean("work")){m.report="手持样品扫描后启动";break;}
                if(p.spend(65536))p.produce(sample,m.rate());
            }
            case "universal_factory" -> {
                var kinds=new HashSet<String>();var base=m.getBlockPos();
                if(m.isOnline())for(var pos:AreaWork.targets(l,m,base.offset(-20,23,-20),base.offset(20,23,20))){
                    if(pos.getY()<=base.getY())continue;
                    var item=l.getBlockState(pos).getBlock().asItem();
                    if(item==Items.FURNACE)kinds.add("普通熔炉");if(item==Items.SMOKER)kinds.add("烟熏炉");
                    for(var f:FactoryCatalog.get(l).factories)if(f.item()==item)kinds.add(f.title);
                    Resources.machines(item,kinds);
                }
                m.deck.factories(kinds);m.report="工艺 "+kinds.size()+" · ME 样板 "+m.deck.getAvailablePatterns().size();
            }
            case "black_hole" -> {
                long points=o.getLong("points");m.report="物质点 "+points;
                if(!o.getBoolean("work")||p.selected()==Items.AIR||p.grid()==null)break;
                var k=AEItemKey.of(p.selected());var inv=p.grid().getStorageService().getInventory();
                long surplus=inv.extract(k,Long.MAX_VALUE,appeng.api.config.Actionable.SIMULATE,Automation.SOURCE)-o.getLong("reserveCount");
                long n=Math.min(Math.min(surplus,Long.MAX_VALUE-points),256L*m.rate());
                if(n>0&&p.spend(128)){
                    long removed=inv.extract(k,n,appeng.api.config.Actionable.MODULATE,Automation.SOURCE);
                    var center=m.getBlockPos().above(32).getCenter();
                    double angle=l.getGameTime()*.19;
                    Industry.effect(l,center,center.add(22*Math.sin(angle),2,22*Math.cos(angle)),3);
                    o.putLong("points",points+removed);m.setChanged();m.report="吞噬 "+removed+" · 物质点 "+(points+removed);
                }
            }
            case "star_dock" -> FleetOps.tick(l,p);
            case "terraformer" -> {if(o.getBoolean("work"))terrain(l,p);else m.report="框选两角 · 填海 / 平地 / 挖空 / 蓝图";}
            case "star_gate" -> m.report="输入本集群航点编号 · 每次 8192 FE";
        }
        p.flush();m.syncVisual(!m.report.startsWith("等待"),new int[0]);return true;
    }
    static String action(ServerPlayer user,Plant p,String key,String arg){
        if(!IDS.contains(p.id))return null;
        var m=p.m;var o=m.options;var l=user.serverLevel();
        if(key.equals("work")&&!p.id.equals("quantum_copier"))return "请使用专用作业按钮";
        if(p.id.equals("quantum_copier")&&key.equals("scanItem")){
            var stack=user.getMainHandItem();
            if(stack.isEmpty()||!stack.getComponentsPatch().isEmpty()||stack.getMaxStackSize()<2)return "请手持可堆叠且无附加数据的样品";
            o.putString("sampleId",BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());o.putBoolean("work",false);
            return "已扫描 "+stack.getHoverName().getString();
        }
        if(p.id.equals("black_hole")){
            if(key.equals("eat")){
                if(!user.getUUID().equals(m.owner()))return "只有控制器所有者可设置吞噬";
                if(o.getBoolean("work")){o.putBoolean("work",false);return "吞噬已关闭";}
                String[] fields=arg.split(",");if(fields.length!=3||!fields[2].equals("DELETE"))return "输入物品ID,保留量,DELETE";
                var name=net.minecraft.resources.ResourceLocation.tryParse(fields[0]);long min=Long.parseLong(fields[1]);
                if(name==null||BuiltInRegistries.ITEM.get(name)==Items.AIR||name.toString().equals("flytech:industrial_singularity")||min<0)return "无效物品或保留量";
                o.putString("sampleId",name.toString());o.putLong("reserveCount",min);o.putBoolean("work",true);return "仅吞噬该物品超额库存";
            }
            if(key.equals("redeem")){
                if(!m.enabled()||!Structure.formed(l,m))return "请先完成结构";
                if(o.getLong("points")<512)return "需要 512 物质点";
                if(m.vault.view().getLong(AEItemKey.of(Plant.item("industrial_singularity")))==Long.MAX_VALUE)return "请先腾出缓存";
                o.putLong("points",o.getLong("points")-512);p.produce(Plant.item("industrial_singularity"),1);return "兑换工业奇点";
            }
        }
        if(p.id.equals("infinite_core")&&Set.of("collect","feed").contains(key))return "请从 ME 终端存取";
        if(p.id.equals("terraformer")){
            if(key.equals("file")){o.putBoolean("work",false);return Blueprints.load(m,arg);}
            if(key.equals("stopLand")){o.putBoolean("work",false);return "已停止";}
            if(Set.of("drainLand","flatLand","digLand","buildLand").contains(key)){
                var area=FlyerSelection.get(user);if(area==null||!area.hasB())return "请用框选器标记对角";
                if(!key.equals("buildLand")&&!arg.equals("CLEAR"))return "核对选区，输入 CLEAR 确认地形修改";
                var a=area.a();var b=area.b();var box=new AABB(a.getCenter(),b.getCenter());
                if(box.getXsize()>255||box.getZsize()>255||box.getYsize()>127)return "上限 256×128×256";
                if(key.equals("buildLand")){
                    if(o.getList("plan",10).isEmpty())return "请先导入蓝图";
                    var dim=Blueprints.size(m);if(dim.getY()>box.getYsize()+1||dim.getX()>box.getXsize()+1||dim.getZ()>box.getZsize()+1)return "蓝图超出选区";
                }
                o.putLong("lowPos",BlockPos.containing(box.minX,box.minY,box.minZ).asLong());o.putLong("highPos",BlockPos.containing(box.maxX,box.maxY,box.maxZ).asLong());
                o.putUUID("operator",user.getUUID());o.putString("terrain",key);o.putBoolean("work",true);m.scan=0;return "已开始分批作业";
            }
        }
        if(p.id.equals("star_gate")&&Set.of("jumpSelf","jumpCargo","jumpMob","jumpShip").contains(key)){
            if(user.isPassenger()||!m.enabled()||!Structure.formed(l,m)||m.fleet()==0)return "请搭建星门并绑定集群";
            var mark=FlightLog.get(l).chart(m.fleet()).get(Long.parseLong(arg));if(mark==null)return "找不到该航点";
            return transport(user,p,key,mark);
        }
        if(p.id.equals("star_dock"))return FleetOps.action(user,p,key,arg);
        return null;
    }
    static String transport(ServerPlayer user,Plant p,String key,FlightLog.Point mark){
        var l=user.serverLevel();var m=p.m;var out=mark.level(l);var pos=mark.pos();
        if(out==null||!AreaWork.available(out,pos,m)||!out.mayInteract(user,pos))return "目标未加载、越界或无权限";
        var zone=new AABB(m.getBlockPos()).inflate(5);Entity e=user;
        if(key.equals("jumpShip")){
            if(!user.getUUID().equals(m.owner()))return "仅所有者可调舰";
            var ship=l.getEntitiesOfClass(Flagship.class,zone.inflate(256),s->s.fleet==m.fleet()&&Objects.equals(s.owner,m.owner())&&!s.isVehicle()&&!s.busy()&&!s.workshop.hasOutput()).stream().min(Comparator.comparingDouble(user::distanceToSqr)).orElse(null);
            if(ship==null)return "附近无空闲同号母舰";
            var box=Flagship.bounds(pos,ship.extra());
            if(!Flagship.spaceFree(out,box,m.owner(),true,null)||Flagship.occupied(out,box,ship)||!out.getEntitiesOfClass(LivingEntity.class,box).isEmpty())return "目标舰位受阻";
            e=ship;
        }else if(!key.equals("jumpSelf")){
            e=l.getEntities(user,zone,v->!v.isPassenger()&&!v.isVehicle()&&v.isAlive()&&Claims.allowed(l,v.blockPosition(),m)&&
                (key.equals("jumpCargo")?v instanceof ItemEntity drop&&(drop.getOwner()==null||drop.getOwner()==user):v instanceof Animal animal&&(!(animal instanceof TamableAnimal pet)||pet.isOwnedBy(user))))
                .stream().min(Comparator.comparingDouble(user::distanceToSqr)).orElse(null);
            if(e==null)return "五格内无可传送目标";
        }
        var to=Vec3.atBottomCenterOf(pos).add(0,e instanceof Flagship?.35:0,0);
        if(!(e instanceof Flagship)&&!safeLanding(out,pos,to,e,m,user))return "落点需要安全地面与净空";
        int cost=p.price(8192);
        if(!p.spendExact(cost))return m.report;
        var moved=e.changeDimension(new DimensionTransition(out,to,Vec3.ZERO,e instanceof Flagship?180:e.getYRot(),0,DimensionTransition.DO_NOTHING));
        if(moved==null){p.receiveEnergy(cost,false);return "传送失败，能量已退回";}
        if(moved instanceof Flagship ship){ship.stop();ship.workshop.cancel();ship.getPersistentData().remove("ftEscort");}
        moved.fallDistance=0;
        return "已送往 "+mark.name();
    }
    private static boolean safeLanding(ServerLevel out,BlockPos pos,Vec3 to,Entity e,FleetMachine m,ServerPlayer user){
        var box=e.getBoundingBox().move(to.subtract(e.position()));
        var low=BlockPos.containing(box.minX,pos.getY()-1,box.minZ);
        var high=BlockPos.containing(box.maxX-1e-7,box.maxY-1e-7,box.maxZ-1e-7);
        for(var at:BlockPos.betweenClosed(low,high)){
            if(!AreaWork.available(out,at,m)||!out.mayInteract(user,at))return false;
            var state=out.getBlockState(at);
            if(!state.getFluidState().isEmpty()||state.is(net.minecraft.tags.BlockTags.FIRE)
                ||state.is(Blocks.MAGMA_BLOCK)||state.is(Blocks.CACTUS)||state.is(Blocks.POWDER_SNOW)
                ||state.is(Blocks.SWEET_BERRY_BUSH)||state.is(Blocks.WITHER_ROSE)
                ||net.minecraft.world.level.block.CampfireBlock.isLitCampfire(state))return false;
        }
        return out.getBlockState(pos.below()).isFaceSturdy(out,pos.below(),Direction.UP)&&out.noCollision(e,box);
    }
    private static void terrain(ServerLevel l,Plant p){
        var m=p.m;var o=m.options;var player=o.hasUUID("operator")?l.getServer().getPlayerList().getPlayer(o.getUUID("operator")):null;
        if(player==null||player.level()!=l||!player.mayBuild()||!m.mayOperate(player)){m.report="等待授权操作者";return;}
        var a=BlockPos.of(o.getLong("lowPos"));var b=BlockPos.of(o.getLong("highPos"));
        int w=b.getX()-a.getX()+1,d=b.getZ()-a.getZ()+1,total=w*d*(b.getY()-a.getY()+1);
        String mode=o.getString("terrain");
        if(mode.equals("buildLand")){m.report=Blueprints.build(l,p,m,new BlockPos(a.getX(),b.getY(),a.getZ()),w,d,16);return;}
        // Persist partial progress even if the batch only scans empty or protected terrain.
        if(m.scan<total)m.setChanged();
        for(int i=0;i<128&&m.scan<total;i++){
            int n=m.scan;var at=a.offset(n%w,n/(w*d),n/w%d);
            if(!AreaWork.available(l,at,m)||!l.mayInteract(player,at)){m.report="等待加载或权限 "+at.toShortString();return;}
            var state=l.getBlockState(at);boolean water=state.is(Blocks.WATER);
            if((mode.equals("drainLand")&&water)||(mode.equals("flatLand")&&at.getY()==a.getY()&&(state.isAir()||water))){
                var key=AEItemKey.of(Items.STONE);
                if(!l.isUnobstructed(Blocks.STONE.defaultBlockState(),at,net.minecraft.world.phys.shapes.CollisionContext.empty())){m.report="位置受阻 "+at.toShortString();return;}
                if(!p.available(key,1)||!p.spend(32)||!p.take(key,1)){m.report="等待石头和电力";return;}
                if(!l.setBlockAndUpdate(at,Blocks.STONE.defaultBlockState()))m.vault.insertInternal(key,1);
            }else if((mode.equals("digLand")||mode.equals("flatLand")&&at.getY()>a.getY())&&Automation.simple(l,at,state)){
                if(net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.BlockEvent.BreakEvent(l,at,state,player)).isCanceled()||l.getBlockState(at)!=state){m.report="位置受保护 "+at.toShortString();return;}
                if(!p.spend(64))return;
                var drops=Automation.drops(l,at,state,m);if(l.destroyBlock(at,false))for(var drop:drops)p.put(drop,1);
            }
            m.scan++;
        }
        if(m.scan>=total){o.putBoolean("work",false);m.setChanged();m.report="作业完成";}else m.report="进度 "+m.scan+" / "+total;
    }
}
