package com.flytech.logic;

import appeng.api.stacks.*;
import com.flytech.FlyTechConfig;
import com.flytech.blockentity.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.*;
import java.util.*;

final class AreaWork {
    static void run(ServerLevel l,FleetMachine m,BlockPos a,BlockPos b,List<FleetMachine> corners){
        var p=m.plant;
        for(var corner:corners)if(corner!=m){
            if(corner.kind.equals("area_farm"))Resources.publish(corner.plant,Set.of());
            if(corner.kind.equals("area_pattern"))corner.deck.factories(Set.of());
            if(!corner.vault.view().isEmpty()){
                for(var key:List.copyOf(corner.vault.view().keySet())){
                    long accepted=m.vault.insertInternal(key,corner.vault.view().getLong(key));
                    corner.vault.extract(key,accepted,appeng.api.config.Actionable.MODULATE,Automation.SOURCE);
                }
            }
            if(m.kind.equals("area_farm")||m.kind.equals("area_builder")){
                for(int slot=0;slot<9;slot++){
                    var stack=corner.plant.input.getStackInSlot(slot);
                    if(stack.isEmpty())continue;
                    var left=ItemHandlerHelper.insertItemStacked(p.input,stack.copy(),false);
                    if(left.getCount()<stack.getCount())corner.plant.input.setStackInSlot(slot,left);
                }
            }
            int moved=p.receiveEnergy(corner.plant.power,false);
            if(moved>0){corner.plant.power-=moved;corner.setChanged();}
        }
        p.flush();
        int speed=Math.min(32,1+corners.stream().mapToInt(c->c.rate()-1).sum());
        int yield=Math.min(64,4+corners.stream().mapToInt(c->c.cards.yieldBonus()-1).sum()+speed-1);
        var control=corners.stream().filter(c->c.options.getBoolean("work")).findFirst().orElse(m);
        int w=b.getX()-a.getX()-1,d=b.getZ()-a.getZ()-1;
        var base=a.offset(1,0,1);
        m.report="范围 "+w+"×"+d+" · 速度 ×"+speed;
        if(m.kind.equals("area_farm")){
            Resources.farm(p,corners.stream().anyMatch(c->c.options.getBoolean("orders")));
            var selected=filters(corners);
            p.seeds=null;
            if(!selected.isEmpty()){
                // Resolve only the requested seeds. An empty stock must never substitute another crop.
                p.seeds=new ArrayList<>();
                for(String id:selected){
                    var key=net.minecraft.resources.ResourceLocation.tryParse(id);
                    if(key!=null&&BuiltInRegistries.ITEM.get(key) instanceof BlockItem bi&&crop(bi.getBlock().defaultBlockState()))
                        p.seeds.add(AEItemKey.of(bi));
                }
                if(p.seeds.isEmpty()){m.report="种子 ID 无效";return;}
            }
            int done=0;
            for(int i=0;i<Math.min(w*d*9,96*speed)&&done<8*speed;i++){
                int j=Math.floorMod(m.scan++,w*d*9);
                var pos=base.offset(j%w,-j/(w*d),j/w%d);
                if(!available(l,pos,m))continue;
                if(farm(l,pos,p,speed,yield,!selected.isEmpty()))done++;
                if(m.report.startsWith("等待"))break;
            }
            if(!m.report.startsWith("等待"))m.report="农场 ×"+speed+" · 产量 ×"+yield+" · 作业 "+done;
        }else if(m.kind.equals("area_builder")){
            for(var corner:corners){
                if(corner.plant.survey!=null)corner.plant.survey.step(l,p,corner,base,w,d);
                if(corner!=control||!corner.options.getBoolean("work"))corner.supply.cancel();
            }
            if(!control.options.getBoolean("work"))m.report=corners.stream().map(c->c.plant.buildResult)
                    .filter(result->!result.isEmpty()).findFirst().orElse("导入蓝图后启动");
            else m.report=Blueprints.build(l,p,control,base,w,d,speed);
        }else if(m.kind.equals("area_demolisher")){
            if(!control.options.getBoolean("work")){m.report="输入 CLEAR 确认拆除";return;}
            int depth=Math.clamp(control.options.getInt("depth"),1,64);
            for(int i=0;i<128*speed;i++){
                if(control.scan>=w*d*depth){
                    control.options.putBoolean("work",false);control.scan=0;control.setChanged();m.report="拆除完成";break;
                }
                int j=control.scan++;
                var pos=base.offset(j%w,-j/(w*d),j/w%d);
                if(!available(l,pos,m))continue;
                var s=l.getBlockState(pos);
                if(!Automation.simple(l,pos,s))continue;
                if(!p.spend(60)){control.scan--;break;}
                var drops=Automation.drops(l,pos,s,m);
                if(l.destroyBlock(pos,false))for(var drop:drops)p.put(drop,1);
                if(i>=speed*8)break;
            }
        }else{
            var targets=targets(l,m,a,b);
            var g=p.grid();
            switch(m.kind){
                case "area_pattern" -> {
                    Set<String> kinds=new HashSet<>();
                    if(g!=null)for(var pos:targets){
                        var block=l.getBlockState(pos).getBlock().asItem();
                        if(block==Items.FURNACE)kinds.add("普通熔炉");
                        if(block==Items.SMOKER)kinds.add("烟熏炉");
                        for(var f:FactoryCatalog.get(l).factories)if(f.item()==block)kinds.add(f.title);
                    }
                    m.deck.factories(kinds);m.report="加工类型 "+kinds.size()+" · 样板 "+m.deck.getAvailablePatterns().size();
                }
                case "area_import","area_export" -> {
                    if(g==null){m.report="等待 ME 网络";break;}
                    boolean out=m.kind.endsWith("export");
                    // Keep each corner's settings local so clearing one cannot leave a stale copied filter.
                    String filter=String.join(",",filters(corners));
                    if(out&&filter.isEmpty()){m.report="请设置导出资源 ID";break;}
                    for(int i=0;i<Math.min(targets.size()*speed,8*speed);i++){
                        var pos=targets.get(Math.floorMod(p.targetCursor++,targets.size()));
                        if(container(l,pos,m,a,b)&&p.spend(8))Automation.transfer(l,m,g.getStorageService().getInventory(),pos,out,filter);
                    }
                }
                case "area_balance" -> balance(l,p,targets,a,b,speed);
                default -> {
                    for(int i=0;i<Math.min(targets.size(),64*speed);i++){
                        var pos=targets.get(Math.floorMod(p.targetCursor++,targets.size()));
                        if(m.kind.equals("area_power"))supply(l,p,pos,4096*speed);
                        if(m.kind.equals("area_tick"))accelerate(l,p,pos,speed);
                        if(m.kind.equals("area_repair")&&container(l,pos,m,a,b))repair(l,p,pos,speed);
                    }
                    if(m.kind.equals("area_tick"))for(int i=0;i<Math.min(96*speed,w*d*9);i++){
                        int j=l.random.nextInt(w*d*9);
                        var pos=base.offset(j%w,-j/(w*d),j/w%d);
                        if(available(l,pos,m)&&l.getBlockState(pos).isRandomlyTicking()&&p.spend(2))l.getBlockState(pos).randomTick(l,pos,l.random);
                    }
                }
            }
        }
        p.flush();
    }
    private static List<String> filters(List<FleetMachine> corners){
        return corners.stream().flatMap(c->Arrays.stream(c.options.getString("filter").split(",")))
                .filter(x->!x.isBlank()).distinct().toList();
    }
    static boolean available(ServerLevel l,BlockPos pos,FleetMachine m){
        return l.isInWorldBounds(pos)&&l.isLoaded(pos)&&l.getWorldBorder().isWithinBounds(pos)&&Claims.allowed(l,pos,m);
    }
    static boolean crop(BlockState s){
        var b=s.getBlock();
        return b instanceof CropBlock||s.is(BlockTags.CROPS)||b instanceof NetherWartBlock
                ||b instanceof SweetBerryBushBlock||b instanceof CocoaBlock||b instanceof StemBlock
                ||b.asItem() instanceof ItemNameBlockItem&&b.getStateDefinition().getProperty("age") instanceof IntegerProperty;
    }
    static boolean farm(ServerLevel l,BlockPos pos,Plant p,int speed,int mult,boolean filtered){
        var s=l.getBlockState(pos);
        if(s.isAir()){
            var below=l.getBlockState(pos.below());
            if(below.isAir()||below.getCollisionShape(l,pos.below()).isEmpty())return false;
            if(p.orderSeed!=null&&(!filtered||p.seeds.contains(p.orderSeed))&&plant(l,pos,p,p.orderSeed))return true;
            if(filtered){
                for(var k:p.seeds)if(plant(l,pos,p,k))return true;
                return false;
            }
            for(int i=0;i<9;i++)if(plant(l,pos,p,AEItemKey.of(p.input.getStackInSlot(i))))return true;
            if(p.grid()!=null){
                if(p.seeds==null){
                    p.seeds=new ArrayList<>();
                    for(var e:p.grid().getStorageService().getCachedInventory())
                        if(e.getLongValue()>0&&e.getKey() instanceof AEItemKey k&&k.getItem() instanceof BlockItem bi
                                &&crop(bi.getBlock().defaultBlockState()))p.seeds.add(k);
                }
                for(var k:p.seeds)if(plant(l,pos,p,k))return true;
            }
            return false;
        }
        if(s.hasBlockEntity()||FlyTechConfig.protectedBlocks().contains(s.getBlock()))return false;
        if(s.is(Blocks.PUMPKIN)||s.is(Blocks.MELON)||s.is(Blocks.SUGAR_CANE)||s.is(Blocks.CACTUS)||s.is(Blocks.BAMBOO)){
            boolean mature=s.is(Blocks.PUMPKIN)||s.is(Blocks.MELON);
            if(mature){
                boolean attached=false;
                for(var dir:Direction.Plane.HORIZONTAL)if(l.isLoaded(pos.relative(dir))&&l.getBlockState(pos.relative(dir)).getBlock() instanceof AttachedStemBlock)attached=true;
                if(!attached)return false;
            }else if(!l.getBlockState(pos.below()).is(s.getBlock())||l.getBlockState(pos.above()).is(s.getBlock()))return false;
            if(!p.spend(4))return false;
            var drops=Automation.drops(l,pos,s,p.m);
            if(!l.destroyBlock(pos,false))return false;
            for(var out:drops){p.put(out,mult);if(!out.isEmpty())p.harvests.put(AEItemKey.of(out),l.getGameTime());}
            return true;
        }
        if(!crop(s))return false;
        if(s.getBlock() instanceof StemBlock stem){
            if(!p.spend(4))return false;
            for(int i=0;i<speed*3&&l.getBlockState(pos).is(stem);i++)l.getBlockState(pos).randomTick(l,pos,l.random);
            return true;
        }
        if(!(s.getBlock().getStateDefinition().getProperty("age") instanceof IntegerProperty age))return false;
        int max=Collections.max(age.getPossibleValues()),now=s.getValue(age);
        if(!p.spend(4))return false;
        if(now<max)return l.setBlockAndUpdate(pos,s.setValue(age,Math.min(max,now+speed*2)));
        var drops=Automation.drops(l,pos,s,p.m);
        if(drops.isEmpty()||!l.setBlockAndUpdate(pos,s.setValue(age,Collections.min(age.getPossibleValues()))))return false;
        for(var drop:drops){p.put(drop,mult);if(!drop.isEmpty())p.harvests.put(AEItemKey.of(drop),l.getGameTime());}
        return true;
    }
    static boolean plant(ServerLevel l,BlockPos pos,Plant p,AEItemKey key){
        if(key==null||!(key.getItem() instanceof BlockItem bi))return false;
        var s=bi.getBlock().defaultBlockState();
        if(!crop(s)||FlyTechConfig.protectedBlocks().contains(s.getBlock()))return false;
        if(!s.canSurvive(l,pos)||s.hasBlockEntity()||!p.available(key,1)||!p.spend(4)||!p.take(key,1))return false;
        if(l.setBlockAndUpdate(pos,s))return true;
        p.m.vault.insertInternal(key,1);return false;
    }
    static List<BlockPos> targets(ServerLevel l,FleetMachine m,BlockPos a,BlockPos b){
        var list=new ArrayList<BlockPos>();
        for(int x=a.getX()>>4;x<=b.getX()>>4;x++)for(int z=a.getZ()>>4;z<=b.getZ()>>4;z++){
            var c=l.getChunkSource().getChunkNow(x,z);if(c==null)continue;
            for(var pos:c.getBlockEntitiesPos())if(pos.getX()>a.getX()&&pos.getZ()>a.getZ()&&pos.getX()<b.getX()&&pos.getZ()<b.getZ()
                &&pos.getY()<=a.getY()&&pos.getY()>=a.getY()-64&&available(l,pos,m)&&!pos.equals(m.getBlockPos()))list.add(pos);
        }
        list.sort(BlockPos::compareTo);return list;
    }
    static boolean container(ServerLevel l,BlockPos pos,FleetMachine m,BlockPos a,BlockPos b){
        var be=l.getBlockEntity(pos);
        if(be==null||be instanceof OwnedMachine||l.getCapability(appeng.api.AECapabilities.IN_WORLD_GRID_NODE_HOST,pos,null)!=null
            ||be instanceof net.minecraft.world.RandomizableContainer r&&r.getLootTable()!=null
            ||be instanceof com.flytech.mixin.ContainerLockAccess lock&&!net.minecraft.world.LockCode.NO_LOCK.equals(lock.flytech$getLock()))return false;
        var s=be.getBlockState();
        if(s.getBlock() instanceof ChestBlock&&s.hasProperty(ChestBlock.TYPE)&&s.getValue(ChestBlock.TYPE)!=ChestType.SINGLE){
            var other=pos.relative(ChestBlock.getConnectedDirection(s));
            if(pos.compareTo(other)>0||other.getX()<=a.getX()||other.getX()>=b.getX()||other.getZ()<=a.getZ()||other.getZ()>=b.getZ()||!available(l,other,m))return false;
            var pair=l.getBlockEntity(other);
            if(pair==null||pair instanceof net.minecraft.world.RandomizableContainer r&&r.getLootTable()!=null
                ||pair instanceof com.flytech.mixin.ContainerLockAccess lock&&!net.minecraft.world.LockCode.NO_LOCK.equals(lock.flytech$getLock()))return false;
        }
        return true;
    }
    static void supply(ServerLevel l,Plant p,BlockPos pos,int rate){
        for(var dir:Direction.values()){
            var h=l.getCapability(Capabilities.EnergyStorage.BLOCK,pos,dir);
            if(h==null||!h.canReceive()||h==p)continue;
            int n=Math.clamp(h.receiveEnergy(rate,true),0,rate);
            if(n>0&&p.spendExact(n)){
                int left=n-Math.clamp(h.receiveEnergy(n,false),0,n);
                p.power=Math.min(Plant.MAX,p.power+left);
            }
            break;
        }
    }
    static void broadcast(ServerLevel l,Plant p){
        var a=p.m.getBlockPos();
        for(var pos:targets(l,p.m,a.offset(-33,32,-33),a.offset(33,32,33))){
            if(p.power<=0)return;
            supply(l,p,pos,Math.min(p.power,65536));
        }
    }
    @SuppressWarnings({"unchecked","rawtypes"})
    static void accelerate(ServerLevel l,Plant p,BlockPos pos,int speed){
        var be=l.getBlockEntity(pos);
        if(be==null||be instanceof OwnedMachine||be instanceof appeng.api.networking.IInWorldGridNodeHost)return;
        var s=be.getBlockState();
        var ticker=s.getTicker(l,(net.minecraft.world.level.block.entity.BlockEntityType)be.getType());
        if(ticker==null)return;
        for(int i=0;i<Math.min(32,2*speed)&&!be.isRemoved()&&l.getBlockState(pos)==s&&p.spend(16);i++)ticker.tick(l,pos,s,be);
    }
    static void resonate(ServerLevel l,Plant p){
        var a=p.m.getBlockPos();
        var list=targets(l,p.m,a.offset(-9,8,-9),a.offset(9,8,9));
        for(var pos:list)if(Math.abs(pos.getY()-a.getY())<=8)accelerate(l,p,pos,p.m.rate()*2);
    }
    static void repair(ServerLevel l,Plant p,BlockPos pos,int speed){
        var h=l.getCapability(Capabilities.ItemHandler.BLOCK,pos,Direction.UP);
        if(!(h instanceof IItemHandlerModifiable writable))return;
        for(int i=0;i<Math.min(256,h.getSlots());i++){
            var stack=h.getStackInSlot(i);
            if(stack.isDamaged()&&p.spend(32)){
                var repaired=stack.copy();repaired.setDamageValue(Math.max(0,stack.getDamageValue()-8*speed));
                writable.setStackInSlot(i,repaired);return;
            }
        }
    }
    static void balance(ServerLevel l,Plant p,List<BlockPos> list,BlockPos a,BlockPos b,int speed){
        if(list.size()<2)return;
        for(int i=0;i<speed;i++){
            var x=list.get(Math.floorMod(p.m.scan++,list.size()));var y=list.get(Math.floorMod(p.m.scan,list.size()));
            if(!container(l,x,p.m,a,b)||!container(l,y,p.m,a,b))continue;
            var from=l.getCapability(Capabilities.ItemHandler.BLOCK,x,Direction.UP);
            var to=l.getCapability(Capabilities.ItemHandler.BLOCK,y,Direction.UP);
            if(from==null||to==null||from==to)continue;
            for(int j=0;j<Math.min(128,from.getSlots());j++){
                var s=from.extractItem(j,64,true);if(s.isEmpty())continue;
                int count=0;
                for(int k=0;k<Math.min(128,to.getSlots());k++)if(ItemStack.isSameItemSameComponents(s,to.getStackInSlot(k)))count+=to.getStackInSlot(k).getCount();
                int n=(s.getCount()-count)/2;
                if(n<=0||!p.spend(8))continue;
                var left=ItemHandlerHelper.insertItemStacked(to,from.extractItem(j,n,false),false);
                if(!left.isEmpty())p.put(ItemHandlerHelper.insertItemStacked(from,left,false),1);
                break;
            }
        }
    }
}
