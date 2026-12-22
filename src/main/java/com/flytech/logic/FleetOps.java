package com.flytech.logic;

import appeng.api.stacks.AEItemKey;
import appeng.api.config.Actionable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;

final class FleetOps {
    static boolean match(Plant p,Flagship s){return s.isAlive()&&s.fleet>0&&s.fleet==p.m.fleet()&&Objects.equals(s.owner,p.m.owner());}
    static void snapshot(Plant p,CompoundTag n){
        var l=(ServerLevel)p.m.getLevel();var list=new ListTag();var o=p.m.options;
        for(var entity:l.getAllEntities())if(entity instanceof Flagship s&&match(p,s)){
            var t=new CompoundTag();t.putString("uuid",s.getStringUUID());t.putLong("rel",s.blockPosition().subtract(p.m.getBlockPos()).asLong());
            t.putBoolean("selected",o.hasUUID("selectedShip")&&o.getUUID("selectedShip").equals(s.getUUID()));
            var tag=s.getPersistentData();t.putString("role",tag.hasUUID("ftEscort")?"护航":o.hasUUID("leader")&&o.getUUID("leader").equals(s.getUUID())?"旗舰":"母舰");
            t.putInt("energy",s.energy());list.add(t);if(list.size()>=32)break;
        }
        n.put("ships",list);
    }
    static void tick(ServerLevel l,Plant p){
        var m=p.m;var o=m.options;
        if(!m.isOnline()||m.fleet()==0){m.report="等待 ME 和非零集群";return;}
        if(o.getInt("drones")>0)Scout.dispatch(l,m);
        if(o.contains("buildAt"))m.report="舰体组装完成 · 点火中";
        else if(!o.getBoolean("work"))m.report="无人机 "+o.getInt("drones")+" / 12 · 机库 "+(o.getBoolean("fighters")?"已扩容":"标准");
    }
    static String action(ServerPlayer user,Plant p,String key,String arg){
        if(!Set.of("launchCarrier","makeDrone","makeWing","patrol","blueprintFleet","patchFleet","buildFleet","haltFleet","selectShip","lead","escort","relocate","miner","recall","barrage","mountCore").contains(key))return null;
        var m=p.m;var o=m.options;var l=user.serverLevel();
        if(!user.getUUID().equals(m.owner())||m.fleet()==0||!FleetData.owner(FleetData.profile(l,m.fleet()),user)||!user.mayBuild())return "需舰主绑定非零集群";
        if(key.equals("haltFleet")){
            o.putBoolean("work",false);m.setChanged();return "无人机已召回";
        }
        if(!key.equals("recall")&&(!m.enabled()||!m.isOnline()||!Structure.formed(l,m)))return "请先搭建船厂并接入 ME";
        switch(key){
            case "launchCarrier" -> {o.put("uplink",FlightLog.link(m));return Airframe.assemble(user,m);}
            case "makeDrone","makeWing" -> {
                boolean wing=key.equals("makeWing");if(wing?o.getBoolean("fighters"):o.getInt("drones")>=12)return "已达上限";
                var k=AEItemKey.of(Plant.item("quantum_starglass"));int cost=wing?16:1;
                if(!p.available(k,cost)||!p.spend(8192*cost)||!p.take(k,cost))return "需要量子星璃 ×"+cost+" 和电力";
                if(wing)o.putBoolean("fighters",true);else o.putInt("drones",o.getInt("drones")+1);
                return wing?"同网母舰已增配战机":"无人机已入库";
            }
            case "blueprintFleet" -> {return Blueprints.load(m,arg);}
            case "patrol","patchFleet","buildFleet" -> {
                if(o.getInt("drones")==0)return "请先制造无人机";
                int role=key.equals("patrol")?3:key.equals("patchFleet")?2:1;
                if(role!=3&&o.getList("plan",10).isEmpty())return "请先导入蓝图";
                if(role==2){var area=FlyerSelection.get(user);if(area==null)return "请用框选器选择修复原点";o.putLong("origin",area.a().subtract(m.getBlockPos()).asLong());}
                o.putInt("role",role);o.putBoolean("work",true);m.scan=0;return "无人机已出动";
            }
            case "selectShip" -> {
                if(!(l.getEntity(UUID.fromString(arg)) instanceof Flagship s)||!match(p,s))return "舰船已离开";
                o.putUUID("selectedShip",s.getUUID());return "选中 "+s.blockPosition().toShortString();
            }
        }
        if(!o.hasUUID("selectedShip")||!(l.getEntity(o.getUUID("selectedShip")) instanceof Flagship s)||!match(p,s))return "请点击地图选舰";
        var tag=s.getPersistentData();
        if(key.equals("lead")){o.putUUID("leader",s.getUUID());tag.remove("ftEscort");return "已设旗舰";}
        if(key.equals("escort")){
            if(!o.hasUUID("leader")||!(l.getEntity(o.getUUID("leader")) instanceof Flagship leader)||leader==s||!match(p,leader)||leader.getPersistentData().hasUUID("ftEscort"))return "请先选另一艘旗舰";
            tag.putUUID("ftEscort",leader.getUUID());return "无人驾驶时随旗舰编队";
        }
        if(key.equals("recall")){tag.remove("ftEscort");s.industry.cancelMining();return "停止跟随和远程采矿";}
        if(key.equals("mountCore")){
            if(arg.startsWith("flytech:"))arg=arg.substring(8);
            if(!Set.of("void_rift","artificial_sun","dyson_sphere").contains(arg))return "请输入 void_rift、artificial_sun 或 dyson_sphere";
            if(tag.getBoolean("ft_"+arg)){
                if(m.vault.insertInternal(AEItemKey.of(Plant.item(arg)),1)!=1)return "无回收空间";
                tag.remove("ft_"+arg);return "核心已卸回船厂";
            }
            if(!p.take(AEItemKey.of(Plant.item(arg)),1))return "缺少对应空白控制器";
            tag.putBoolean("ft_"+arg,true);return "已装入舰载工业区";
        }
        var mark=FlightLog.get(l).chart(m.fleet()).get(Long.parseLong(arg));if(mark==null)return "无此航点";
        if(key.equals("relocate"))return s.travel(user,mark,false);
        if(key.equals("miner")){
            if(mark.level(l)==null)return "目标维度不可用";
            if(s.network(false)==null)return "请先为母舰绑定 ME";
            s.industry.bind(mark);return s.industry.action(s,user,"remote");
        }
        var target=mark.level(l);var at=mark.pos();
        if(target!=l||!AreaWork.available(l,at,m)||!l.mayInteract(user,at)||s.energy()<8192||s.distanceToSqr(at.getCenter())>4096*4096)return "需同维度已加载航点、4096 格内和 8192 舰载能量";
        s.charge(s.energy()-8192);int hits=0;
        for(var e:l.getEntitiesOfClass(LivingEntity.class,new AABB(at).inflate(16),e->e instanceof Enemy&&e.isAlive()&&Claims.allowed(l,e.blockPosition(),m)&&l.mayInteract(user,e.blockPosition())))
            if(e.hurt(l.damageSources().magic(),10000))hits++;
        Industry.effect(l,at.getCenter(),at.getCenter().add(0,160,0),0);return "轨道炮命中 "+hits+" 个敌对目标";
    }
    static void ship(Flagship s,ServerLevel l){
        var tag=s.getPersistentData();
        if(s.tickCount%20==0){
            boolean dyson=tag.getBoolean("ft_dyson_sphere");
            if(dyson||tag.getBoolean("ft_artificial_sun"))s.charge(s.energy()+(dyson?65536:4096));
            if(tag.getBoolean("ft_void_rift")&&s.energy()>=512){
                var g=s.network(false);if(g!=null&&g.getStorageService().getInventory().insert(AEItemKey.of(Plant.ORES[l.random.nextInt(Plant.ORES.length)]),64,Actionable.MODULATE,Automation.SOURCE)>0)s.charge(s.energy()-512);
            }
        }
        if(tag.hasUUID("ftEscort")&&s.tickCount%20==0&&!s.isVehicle()&&s.energy()<Flagship.CAPACITY-128){var grid=s.network(false);if(grid!=null&&Fleet.pay(grid,128))s.charge(s.energy()+128);}
        if(!tag.hasUUID("ftEscort")||s.tickCount%5!=0||s.isVehicle()||s.busy()||s.energy()<16)return;
        if(!(l.getEntity(tag.getUUID("ftEscort")) instanceof Flagship leader)||!Objects.equals(leader.owner,s.owner)||leader.fleet!=s.fleet||leader.getPersistentData().hasUUID("ftEscort"))return;
        var dest=leader.position().add(new Vec3((s.getUUID().hashCode()%2==0?1:-1)*(170+Math.floorMod(s.getUUID().hashCode(),3)*125),0,0).yRot(-leader.getYRot()*.01745329f));
        var diff=dest.subtract(s.position());if(diff.length()<4||diff.length()>2048)return;
        var delta=diff.normalize().scale(Math.min(10,diff.length()));
        if(s.clear(l,s.extent(s.getYRot()).expandTowards(delta),false)){s.setPos(s.position().add(delta));s.charge(s.energy()-16);}
    }
}
