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
import net.minecraft.world.level.block.state.BlockState;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** File imports are server-owned. Decode positions and palettes only, never entity NBT. */
final class Blueprints {
    static final int MAX=32768;
    private final Map<BlockPos,CompoundTag> blocks=new TreeMap<>();
    private void add(BlockPos at,CompoundTag state){
        if(state.contains("state",10))state=state.getCompound("state");
        var name=ResourceLocation.tryParse(state.getString("Name"));
        if(name==null||!BuiltInRegistries.BLOCK.containsKey(name))return;
        var block=BuiltInRegistries.BLOCK.get(name);
        if(!(block.asItem() instanceof BlockItem item)||item.getBlock()!=block||FlyTechConfig.protectedBlocks().contains(block))return;
        var e=new CompoundTag();e.putString("block",name.toString());
        var props=state.getCompound("Properties");
        for(String k:List.of("facing","axis","half","rotation","horizontal_facing","shape","type")){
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
            int w=Math.abs(sx),h=Math.abs(sy),d=Math.abs(sz);
            if(w<1||h<1||d<1||w>256||h>256||d>256||(budget-=w*h*d)<0)throw new IllegalArgumentException();
            var base=origin.offset(Math.min(0,sx+1),Math.min(0,sy+1),Math.min(0,sz+1));
            long[] words=r.getLongArray("BlockStates");
            int bits=Math.max(2,32-Integer.numberOfLeadingZeros(palette.size()-1));
            for(int i=0;i<w*h*d;i++){
                int off=i*bits,word=off/64,shift=off%64;
                long v=words[word]>>>shift;
                if(shift+bits>64)v|=words[word+1]<<(64-shift);
                int n=(int)(v&((1L<<bits)-1));
                add(base.offset(i%w,i/(w*d),i/w%d),palette.getCompound(n));
            }
        }
    }
    void read(CompoundTag tag){
        if(tag.contains("Regions")){litematic(tag.getCompound("Regions"));return;}
        if(tag.contains("statelist")){
            var palette=tag.getList("blockstatemap",10);
            var start=pos(tag.getCompound("startpos"));var end=pos(tag.getCompound("endpos"));
            int w=Math.abs(end.getX()-start.getX())+1,h=Math.abs(end.getY()-start.getY())+1;
            var indices=tag.getIntArray("statelist");
            if(w<1||h<1||w>256||h>256||indices.length>1048576)throw new IllegalArgumentException();
            for(int i=0;i<indices.length;i++)add(new BlockPos(i%w,i/w%h,i/(w*h)),palette.getCompound(indices[i]));
            return;
        }
        if(tag.contains("data")&&tag.contains("pos")){
            var palette=tag.getList("data",10);
            for(var el:tag.getList("pos",4)){
                long n=((LongTag)el).getAsLong();
                add(new BlockPos((int)(n>>24)&65535,(int)(n>>16)&255,(int)n&65535),palette.getCompound((int)(n>>>40)));
            }
            return;
        }
        var palette=tag.getList("palette",10);
        if(palette.isEmpty())palette=tag.getList("palettes",9).getList(0);
        for(var el:tag.getList("blocks",10)){
            var e=(CompoundTag)el;var p=e.getList("pos",3);
            if(p.size()==3)add(new BlockPos(p.getInt(0),p.getInt(1),p.getInt(2)),palette.getCompound(e.getInt("state")));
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
            m.options.put("plan",list);m.options.putBoolean("work",false);m.scan=0;m.setChanged();
            return "已导入 "+list.size()+" 格 · 从西北角内侧向下定位";
        }catch(Exception ex){return "文件格式异常或超过 32768 格";}
    }
    private static BlockPos offset(CompoundTag e){
        if(e.contains("at"))return BlockPos.of(e.getLong("at"));
        int n=e.getInt("offset");return new BlockPos(n%64,n/4096,n/64%64);
    }
    static String build(ServerLevel l,Plant plant,FleetMachine control,BlockPos base,int w,int d,int speed){
        var list=control.options.getList("plan",10);
        if(list.isEmpty())return "请导入蓝图";
        int height=0;
        if(!control.options.contains("planHeight")||control.scan==0){
            for(var e:list){
                var q=offset((CompoundTag)e);
                if(q.getX()>=w||q.getZ()>=d)return "蓝图超出四角范围";
                height=Math.max(height,q.getY());
            }
            control.options.putInt("planHeight",height);
        }
        base=base.below(control.options.getInt("planHeight"));
        for(int i=0;i<speed*4;i++){
            if(control.scan>=list.size()){
                control.scan=0;control.options.putBoolean("work",false);control.setChanged();return "建造完成";
            }
            var e=list.getCompound(control.scan);var pos=base.offset(offset(e));
            if(!AreaWork.available(l,pos,control))return "区块或领地不可用";
            var s=state(e);
            if(!l.isEmptyBlock(pos)||s.isAir()||s.getDestroySpeed(l,pos)<0||FlyTechConfig.protectedBlocks().contains(s.getBlock())
                ||!(s.getBlock().asItem() instanceof BlockItem bi)||bi.getBlock()!=s.getBlock()||!s.canSurvive(l,pos)){
                control.scan++;continue;
            }
            var key=AEItemKey.of(bi);
            if(!plant.available(key,1))return "缺 "+key.getDisplayName().getString();
            if(!plant.spend(20))return "等待供电";
            if(!plant.take(key,1))return "缺 "+key.getDisplayName().getString();
            if(!l.setBlockAndUpdate(pos,s))plant.m.vault.insertInternal(key,1);
            else if(l.getBlockEntity(pos) instanceof com.flytech.blockentity.OwnedMachine machine){
                var player=l.getServer().getPlayerList().getPlayer(control.owner());
                if(player!=null)machine.placedBy(player);
            }
            control.scan++;
        }
        return control.scan+"/"+list.size();
    }
}
