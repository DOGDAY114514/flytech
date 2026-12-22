package com.flytech.logic;

import appeng.api.stacks.AEItemKey;
import com.flytech.FlyTechConfig;
import com.flytech.blockentity.FleetMachine;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** File imports are server-owned. Decode positions and palettes only, never entity NBT. */
final class Blueprints {
    static final int MAX=32768;
    private static final List<String> KEYS=List.of("facing","axis","half","rotation","horizontal_facing","shape","type");
    private final Map<BlockPos,CompoundTag> blocks=new TreeMap<>();
    private void add(BlockPos at,CompoundTag state){
        if(state.contains("state",10))state=state.getCompound("state");
        var name=ResourceLocation.tryParse(state.getString("Name"));
        if(name==null||!BuiltInRegistries.BLOCK.containsKey(name))return;
        var block=BuiltInRegistries.BLOCK.get(name);
        if(!(block.asItem() instanceof BlockItem item)||item.getBlock()!=block||FlyTechConfig.protectedBlocks().contains(block))return;
        var e=new CompoundTag();e.putString("block",name.toString());
        var props=state.getCompound("Properties");
        for(String k:KEYS){
            String value=props.getString(k);
            if(!value.isBlank()&&!value.equals("double")&&value.length()<40)e.putString(k,value);
        }
        if(blocks.size()>=MAX)throw new IllegalArgumentException();
        blocks.put(at,e);
    }
    static BlockState state(CompoundTag t){
        var b=BuiltInRegistries.BLOCK.get(ResourceLocation.parse(t.getString("block")));
        var data=new CompoundTag();data.putString("Name",t.getString("block"));
        var props=new CompoundTag();
        for(var property:b.getStateDefinition().getProperties())if(t.contains(property.getName(),8))
            props.putString(property.getName(),t.getString(property.getName()));
        data.put("Properties",props);
        return NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(),data);
    }
    static BlockPos pos(CompoundTag c){
        return new BlockPos(c.getInt("x")+c.getInt("X"),c.getInt("y")+c.getInt("Y"),c.getInt("z")+c.getInt("Z"));
    }
    private void litematic(CompoundTag regions){
        int budget=1_048_576;
        for(String key:regions.getAllKeys()){
            var r=regions.getCompound(key);var palette=r.getList("BlockStatePalette",10);
            var size=pos(r.getCompound("Size"));var origin=pos(r.getCompound("Position"));
            int sx=size.getX(),sy=size.getY(),sz=size.getZ();
            long lw=Math.abs((long)sx),lh=Math.abs((long)sy),ld=Math.abs((long)sz);
            if(lw<1||lh<1||ld<1||lw>256||lh>256||ld>256||(budget-=(int)(lw*lh*ld))<0)throw new IllegalArgumentException();
            int w=(int)lw,h=(int)lh,d=(int)ld;
            var base=origin.offset(Math.min(0,sx+1),Math.min(0,sy+1),Math.min(0,sz+1));
            long[] words=r.getLongArray("BlockStates");
            if(palette.isEmpty())throw new IllegalArgumentException();
            int bits=Math.max(2,32-Integer.numberOfLeadingZeros(palette.size()-1));
            int expected=(int)(((long)w*h*d*bits+63)/64);
            if(words.length<expected)throw new IllegalArgumentException();
            for(int i=0;i<w*h*d;i++){
                int off=i*bits,word=off/64,shift=off%64;
                long v=words[word]>>>shift;
                if(shift+bits>64)v|=words[word+1]<<(64-shift);
                int n=(int)(v&((1L<<bits)-1));
                if(n>=palette.size())throw new IllegalArgumentException();
                add(base.offset(i%w,i/(w*d),i/w%d),palette.getCompound(n));
            }
        }
    }
    void read(CompoundTag tag){
        if(tag.contains("Regions")){litematic(tag.getCompound("Regions"));return;}
        if(tag.contains("statelist")){
            var palette=tag.getList("blockstatemap",10);
            var start=pos(tag.getCompound("startpos"));var end=pos(tag.getCompound("endpos"));
            long dx=Math.abs((long)end.getX()-start.getX())+1;
            long dy=Math.abs((long)end.getY()-start.getY())+1;
            long dz=Math.abs((long)end.getZ()-start.getZ())+1;
            var indices=tag.getIntArray("statelist");
            if(dx<1||dy<1||dz<1||dx>256||dy>256||dz>256||palette.isEmpty())throw new IllegalArgumentException();
            long volume=dx*dy*dz;
            if(volume>1048576||indices.length!=volume)throw new IllegalArgumentException();
            int w=(int)dx,h=(int)dy;
            for(int i=0;i<indices.length;i++){
                int index=indices[i];
                if(index<0||index>=palette.size())throw new IllegalArgumentException();
                add(new BlockPos(i%w,i/w%h,i/(w*h)),palette.getCompound(index));
            }
            return;
        }
        if(tag.contains("data")&&tag.contains("pos")){
            var palette=tag.getList("data",10);
            for(var el:tag.getList("pos",4)){
                long n=((LongTag)el).getAsLong();
                int index=(int)(n>>>40);
                if(index>=palette.size())throw new IllegalArgumentException();
                add(new BlockPos((int)(n>>24)&65535,(int)(n>>16)&255,(int)n&65535),palette.getCompound(index));
            }
            return;
        }
        var palette=tag.getList("palette",10);
        if(palette.isEmpty())palette=tag.getList("palettes",9).getList(0);
        for(var el:tag.getList("blocks",10)){
            var e=(CompoundTag)el;var p=e.getList("pos",3);
            int index=e.getInt("state");
            if(p.size()!=3||!e.contains("state",3)||index<0||index>=palette.size())throw new IllegalArgumentException();
            add(new BlockPos(p.getInt(0),p.getInt(1),p.getInt(2)),palette.getCompound(index));
        }
    }
    private static CompoundTag compressed(byte[] bytes)throws IOException{
        return NbtIo.readCompressed(new ByteArrayInputStream(bytes),NbtAccounter.create(24L*1024*1024));
    }
    static String load(FleetMachine m,String name){
        try{
            if(!name.matches("[\\p{L}\\p{N}_. ()-]{1,100}\\.(nbt|litematic|json|txt|rts|blueprint)"))return "请输入带扩展名的文件名";
            var root=Path.of("schematics");Files.createDirectories(root);
            var file=root.resolve(name);
            if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>4194304)return "schematics 中无此文件或大于 4 MiB";
            var reader=new Blueprints();
            if(name.endsWith(".txt")||name.endsWith(".json")){
                var json=JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                if(json.has("statePosArrayList"))reader.read(TagParser.parseTag(json.get("statePosArrayList").getAsString()));
                else reader.read(compressed(Base64.getDecoder().decode(json.get("body").getAsString())));
            }else reader.read(compressed(Files.readAllBytes(file)));
            if(reader.blocks.isEmpty())return "没有识别出可用的方块";
            int x=Integer.MAX_VALUE,y=x,z=x;
            for(var p:reader.blocks.keySet()){x=Math.min(x,p.getX());y=Math.min(y,p.getY());z=Math.min(z,p.getZ());}
            var list=new ListTag();
            for(var entry:reader.blocks.entrySet()){
                var q=entry.getKey().offset(-x,-y,-z);
                if(q.getX()<0||q.getY()<0||q.getZ()<0||q.getX()>254||q.getY()>64||q.getZ()>254)return "蓝图超过 255×65×255";
                var e=entry.getValue();e.putLong("at",q.asLong());list.add(e);
            }
            if(m.kind.equals("star_dock")){
                list=legacy(list);
                if(list==null)return "无人机蓝图上限 64³ 且不超过 4096 格";
            }
            replace(m,list);
            if(m.kind.equals("star_dock"))return "已导入 "+list.size()+" 格 · 默认从船厂东侧向上建造";
            return "已导入 "+list.size()+" 格 · 从西北角内侧向下定位";
        }catch(Exception ex){return "文件格式异常或超过 32768 格";}
    }
    static BlockPos offset(CompoundTag e){
        if(e.contains("at"))return BlockPos.of(e.getLong("at"));
        int n=e.getInt("offset");return new BlockPos(n%64,n/4096,n/64%64);
    }
    static void replace(FleetMachine m,ListTag list){
        m.supply.resetConstruction();m.plant.survey=null;m.plant.measuredPlan=null;
        m.plant.buildResult="";m.plant.skipped=0;
        m.options.put("plan",list);m.options.remove("planHeight");m.options.putBoolean("work",false);
        m.scan=0;m.setChanged();
    }
    static BlockPos size(FleetMachine m){
        var list=m.options.getList("plan",10);
        if(m.plant.measuredPlan!=list){
            int x=0,y=0,z=0;
            for(var entry:list){
                var q=offset((CompoundTag)entry);
                x=Math.max(x,q.getX()+1);y=Math.max(y,q.getY()+1);z=Math.max(z,q.getZ()+1);
            }
            m.plant.measuredPlan=list;m.plant.planSize=new BlockPos(x,y,z);
        }
        return m.plant.planSize;
    }
    static boolean matches(CompoundTag entry,BlockState desired,BlockState current){
        if(!current.is(desired.getBlock()))return false;
        for(var property:desired.getProperties())if(entry.contains(property.getName(),8)
                &&!desired.getValue(property).equals(current.getValue(property)))return false;
        return true;
    }
    static boolean placeable(ServerLevel level,BlockPos pos,BlockState s){
        return !s.isAir()&&s.getDestroySpeed(level,pos)>=0&&!FlyTechConfig.protectedBlocks().contains(s.getBlock())
                &&s.getBlock().asItem() instanceof BlockItem item&&item.getBlock()==s.getBlock();
    }
    static String transform(FleetMachine m,boolean rotate){
        var plan=m.options.getList("plan",10);
        if(plan.isEmpty())return "请先载入蓝图";
        if(m.options.getBoolean("work"))return "请先停止建造";
        var now=m.getLevel().getGameTime();
        if(now<m.plant.nextTransform)return "请稍后再调整";
        m.plant.nextTransform=now+4;
        var size=size(m);var out=new ListTag();
        var converted=new HashMap<BlockState,CompoundTag>();
        for(var tag:plan){
            var entry=(CompoundTag)tag;var q=offset(entry);
            var next=rotate?new BlockPos(size.getZ()-1-q.getZ(),q.getY(),q.getX()):
                    new BlockPos(size.getX()-1-q.getX(),q.getY(),q.getZ());
            var current=state(entry);
            if(current.isAir())return "蓝图包含未注册的方块，请检查模组";
            var data=converted.computeIfAbsent(current,b->{
                var changed=rotate?b.rotate(Rotation.CLOCKWISE_90):b.mirror(Mirror.FRONT_BACK);
                var props=NbtUtils.writeBlockState(changed).getCompound("Properties");
                var result=new CompoundTag();result.putString("block",BuiltInRegistries.BLOCK.getKey(changed.getBlock()).toString());
                for(String k:KEYS)if(props.contains(k,8)&&!props.getString(k).equals("double"))result.putString(k,props.getString(k));
                return result;
            }).copy();
            data.putLong("at",next.asLong());out.add(data);
        }
        replace(m,out);m.plant.survey=new BlueprintSurvey(m);
        return rotate?"已顺时针旋转 90° · 重新检查中":"已沿东西方向镜像 · 重新检查中";
    }
    // Old builders use a six-bit X/Z encoding. Never let a modern plan collapse onto offset zero.
    static ListTag legacy(ListTag plan){
        var result=new ListTag();
        for(var tag:plan){
            var entry=(CompoundTag)tag;var q=offset(entry);
            if(q.getX()<0||q.getY()<0||q.getZ()<0||q.getX()>=64||q.getY()>=64||q.getZ()>=64||plan.size()>4096)return null;
            var next=entry.copy();next.putInt("offset",q.getX()+64*q.getZ()+4096*q.getY());result.add(next);
        }
        return result;
    }
    static String build(ServerLevel l,Plant plant,FleetMachine control,BlockPos base,int w,int d,int speed){
        var list=control.options.getList("plan",10);
        if(list.isEmpty())return "请导入蓝图";
        var dim=size(control);
        if(dim.getX()>w||dim.getZ()>d){control.supply.cancel();return "蓝图超出四角范围";}
        base=base.below(dim.getY()-1);
        var tracker=control.plant;
        for(int i=0;i<speed*4;i++){
            if(control.scan>=list.size()){
                control.scan=0;control.options.putBoolean("work",false);control.setChanged();control.supply.cancel();
                tracker.buildResult=tracker.skipped==0?"建造完成":"扫描结束 · 跳过 "+tracker.skipped+" 格，检查后可重试";
                tracker.skipped=0;return tracker.buildResult;
            }
            var e=list.getCompound(control.scan);var pos=base.offset(offset(e));
            if(control.kind.equals("terraformer")){
                var operator=l.getServer().getPlayerList().getPlayer(control.options.getUUID("operator"));
                if(operator==null||!l.mayInteract(operator,pos))return "作业位置受保护";
            }
            if(!AreaWork.available(l,pos,control)){control.supply.cancel();return "区块或领地不可用 "+pos.toShortString();}
            var s=state(e);var old=l.getBlockState(pos);
            if(!old.isAir()||!placeable(l,pos,s)||!s.canSurvive(l,pos)){
                if(s.isAir()||!matches(e,s,old))tracker.skipped++;
                control.scan++;continue;
            }
            var key=AEItemKey.of(s.getBlock().asItem());
            if(!plant.available(key,1)){
                if(control.options.getBoolean("autoBuild")&&plant.grid()!=null){
                    int batch=1;
                    for(int j=control.scan+1;j<Math.min(list.size(),control.scan+256);j++){
                        var next=list.getCompound(j);
                        if(!next.getString("block").equals(e.getString("block")))continue;
                        var at=base.offset(offset(next));
                        if(AreaWork.available(l,at,control)&&l.isEmptyBlock(at))batch++;
                    }
                    return control.supply.construction(plant.m,key,batch);
                }
                control.supply.cancel();return "缺 "+key.getDisplayName().getString();
            }
            control.supply.cancel();
            if(!plant.spend(20))return "等待供电";
            if(!plant.take(key,1))return "缺 "+key.getDisplayName().getString();
            if(!l.setBlockAndUpdate(pos,s)){plant.m.vault.insertInternal(key,1);tracker.skipped++;}
            else if(l.getBlockEntity(pos) instanceof com.flytech.blockentity.OwnedMachine machine){
                var player=l.getServer().getPlayerList().getPlayer(control.owner());
                if(player!=null)machine.placedBy(player);
            }
            control.scan++;
        }
        return control.scan+"/"+list.size();
    }
}
