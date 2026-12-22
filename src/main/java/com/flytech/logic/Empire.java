package com.flytech.logic;

import appeng.api.stacks.*;
import com.flytech.blockentity.FleetMachine;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import java.math.BigInteger;
import java.util.*;

/** Industrial services run only for loaded, owned machines. No chunk generation or remote mining edits. */
final class Empire {
    static boolean ore(Item i){
        if(i==Items.AIR)return false;
        return com.flytech.api.industry.IndustrialAPI.isMineral(BuiltInRegistries.ITEM.getKey(i))||Arrays.asList(Plant.ORES).contains(i)||i.builtInRegistryHolder().tags().anyMatch(t->{
            String k=t.location().toString();return k.equals("c:ores")||k.startsWith("c:ores/")||k.startsWith("c:raw_materials/")||k.startsWith("c:ingots/")||k.startsWith("c:gems/");
        });
    }
    static boolean peer(FleetMachine a,FleetMachine b){
        return a!=b&&a.fleet()>0&&a.fleet()==b.fleet()&&a.owner()!=null&&a.owner().equals(b.owner())&&!b.isRemoved()&&b.enabled();
    }
    static void sun(ServerLevel l,Plant p){
        var m=p.m;var a=m.getBlockPos();
        if(m.options.getBoolean("day")&&l.dimensionType().hasSkyLight()&&l.getDayTime()%24000>=12000)l.setDayTime((l.getDayTime()/24000+1)*24000+1000);
        if(m.options.getBoolean("growth")){
            for(int i=0;i<256;i++){
                int index=Math.floorMod(m.scan++,33*33*17);
                var at=a.offset(index%33-16,index/1089-8,index/33%33-16);
                if(!l.isLoaded(at))continue;
                var state=l.getBlockState(at);
                if(AreaWork.crop(state)&&!state.hasBlockEntity()&&!com.flytech.FlyTechConfig.protectedBlocks().contains(state.getBlock())&&AreaWork.available(l,at,m)&&p.power>=16){state.randomTick(l,at,l.random);p.power-=16;}
            }
        }
        if(m.fleet()>0)for(var d:Fleet.devices)if(d instanceof FleetMachine other&&other.getLevel()==l&&other.plant!=null&&peer(m,other)&&p.power>0)
            p.power-=other.plant.receiveEnergy(Math.min(65536,p.power),false);
    }
    static final BigInteger BUFFER=BigInteger.valueOf(33554432);
    static BigInteger bank(Plant p){
        String s=p.m.options.getString("stellarFE");
        if(s.isEmpty())return BigInteger.ZERO;
        try{return new BigInteger(s).max(BigInteger.ZERO);}
        catch(NumberFormatException invalid){return BigInteger.ZERO;}
    }
    static void reserve(Plant p){
        var stored=bank(p);
        int delta=p.power-BUFFER.intValue();
        if(delta<0)delta=-stored.min(BigInteger.valueOf(-delta)).intValue();
        if(delta!=0){p.m.options.putString("stellarFE",stored.add(BigInteger.valueOf(delta)).toString());p.power-=delta;}
    }
    static void draw(Plant p,int need){
        for(var d:Fleet.devices)if(d instanceof FleetMachine m&&m.kind.equals("dyson_sphere")&&m.active&&peer(p.m,m)&&m.options.getBoolean("relay")){
            var b=bank(m.plant);int n=b.min(BigInteger.valueOf(need)).intValue();
            if(n>0)m.options.putString("stellarFE",b.subtract(BigInteger.valueOf(n)).toString());
            int local=Math.min(m.plant.power,need-n);m.plant.power-=local;p.power+=n+local;m.setChanged();if(n+local>0)p.m.setChanged();need-=n+local;
            if(need==0)break;
        }
    }
    static ServerLevel destination(ServerLevel l,String name){
        var id=ResourceLocation.tryParse(name);return id==null?null:l.getServer().getLevel(ResourceKey.create(Registries.DIMENSION,id));
    }
    static boolean satellite(ServerLevel l,Plant p){
        var target=destination(l,p.m.options.getString("miningDim"));
        if(target==null){p.m.report="等待有效维度 ID";return false;}
        if(!p.spend(8192))return false;
        boolean nether=target.dimension()==Level.NETHER,end=target.dimension()==Level.END;
        Item item=nether?(l.random.nextInt(8)==0?Items.NETHERITE_SCRAP:Items.QUARTZ):end?Items.ENDER_PEARL:p.mineral(l);
        if(!end&&!nether&&target.dimension()!=Level.OVERWORLD){
            var pool=Resources.ores(l).stream().filter(i->BuiltInRegistries.ITEM.getKey(i).getNamespace().equals(target.dimension().location().getNamespace())).toList();
            if(!pool.isEmpty())item=pool.get(l.random.nextInt(pool.size()));
        }
        p.produce(item,64);p.m.report="在轨 · "+p.m.report;return true;
    }
    static String action(ServerPlayer user,Plant p,String key,String arg){
        var o=p.m.options;var l=user.serverLevel();
        switch(key){
            case "boost","growth","relay","mesh","day","orders" -> {
                if(key.equals("boost")&&!p.id.equals("fusion_reactor")||key.equals("relay")&&!p.id.equals("dyson_sphere")||key.equals("growth")&&!p.id.equals("artificial_sun"))return "该设备不支持此操作";
                if(key.equals("day")&&(!user.hasPermissions(2)||!p.id.equals("artificial_sun")))return "全维度白昼需要管理员权限";
                if(key.equals("mesh")&&!p.id.equals("dimension_core"))return "需要维度工业核心";
                o.putBoolean(key,!o.getBoolean(key));p.m.setChanged();return o.getBoolean(key)?"已开启":"已关闭";
            }
            case "miningDim" -> {
                if(!p.id.equals("space_elevator"))return "仅太空电梯支持采矿卫星";
                if(!arg.isBlank()&&destination(l,arg)==null)return "请输入已注册维度 ID";
                o.putString(key,arg);o.putBoolean("orbit",!arg.isBlank());p.m.setChanged();return arg.isBlank()?"已召回卫星":"采矿目标 · "+arg;
            }
            case "mineral" -> {
                if(!p.id.equals("space_elevator")&&!p.id.equals("void_rift"))return "请使用矿产设备";
                var name=ResourceLocation.tryParse(arg);
                if(!arg.isBlank()&&(name==null||!ore(BuiltInRegistries.ITEM.get(name))))return "请指定矿物、粗矿、锭或宝石 ID";
                o.putString("filter",arg);o.putBoolean("orbit",false);p.m.setChanged();return arg.isEmpty()?"随机矿产":"已锁定 "+arg;
            }
        }
        return MegaWorks.action(user,p,key,arg);
    }
    static void snapshot(Plant p,CompoundTag n){
        if(p.id.equals("dyson_sphere"))n.putString("reserve",bank(p).add(BigInteger.valueOf(p.power)).toString());
        MegaWorks.snapshot(p,n);
    }
    static void off(Plant p){MegaWorks.off(p);}
    static boolean special(ServerLevel l,Plant p){return MegaWorks.run(l,p);}
}
