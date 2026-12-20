package com.flytech.logic;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.saveddata.SavedData;
import com.flytech.blockentity.FleetMachine;
import appeng.api.networking.IGrid;

/** Fleet charts live in overworld saved data. Only the requested page goes to a client. */
final class FlightLog extends SavedData {
    record Point(long id,String name,String dimension,BlockPos pos) {
        ServerLevel level(ServerLevel here) {
            return here.getServer().getLevel(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(dimension)));
        }
        CompoundTag save() {
            var t=new CompoundTag();
            t.putLong("id",id); t.putString("name",name); t.putString("dim",dimension); t.putLong("pos",pos.asLong());
            return t;
        }
        static Point read(CompoundTag t) {
            return new Point(t.getLong("id"),t.getString("name"),t.getString("dim"),BlockPos.of(t.getLong("pos")));
        }
    }
    private long next=1;
    private final Map<Integer,LinkedHashMap<Long,Point>> charts=new HashMap<>();
    private FlightLog() {}
    static FlightLog get(ServerLevel l) {
        return l.getServer().overworld().getDataStorage().computeIfAbsent(
            new Factory<>(FlightLog::new,(tag,regs)->load(tag)),"flytech_waypoints");
    }
    static FlightLog load(CompoundTag tag) {
        var log=new FlightLog(); log.next=Math.max(1,tag.getLong("next"));
        for(var entry:tag.getList("points",10)) {
            var t=(CompoundTag)entry;
            var point=Point.read(t);
            log.chart(t.getInt("fleet")).put(point.id,point);
            log.next=Math.max(log.next,point.id+1);
        }
        return log;
    }
    Map<Long,Point> chart(int id) { return charts.computeIfAbsent(id,k->new LinkedHashMap<>()); }
    Point add(int fleet,String name,ServerLevel l,BlockPos pos) {
        var point=new Point(next++,name,l.dimension().location().toString(),pos.immutable());
        chart(fleet).put(point.id,point); setDirty(); return point;
    }
    boolean update(int fleet,long id,String name) {
        var list=chart(fleet); var old=list.get(id);
        if (old==null) return false;
        if (name==null) list.remove(id);
        else list.put(id,new Point(id,name,old.dimension,old.pos));
        setDirty(); return true;
    }
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider regs) {
        var points=new ListTag();
        charts.forEach((id,chart)->chart.values().forEach(point->{
            var t=point.save(); t.putInt("fleet",id); points.add(t);
        }));
        tag.put("points",points); tag.putLong("next",next);
        return tag;
    }

    // Persistent identity prevents a replacement block at the same position inheriting a link.
    static CompoundTag link(FleetMachine m) {
        if (!m.options.hasUUID("portId")) { m.options.putUUID("portId",UUID.randomUUID()); m.setChanged(); }
        var tag=new Point(0,m.kind,m.getLevel().dimension().location().toString(),m.getBlockPos()).save();
        tag.putUUID("uuid",m.options.getUUID("portId"));
        return tag;
    }
    static IGrid network(ServerLevel l,int fleet,CompoundTag link,boolean keep) {
        var m=port(l,fleet,link,keep);
        return m==null?null:m.gridNode().getGrid();
    }
    static FleetMachine port(ServerLevel l,int fleet,CompoundTag link,boolean keep) {
        if (!link.hasUUID("uuid") || fleet==0) return null;
        var port=Point.read(link); var world=port.level(l);
        if(world==null) return null;
        if (keep) world.getChunkSource().addRegionTicket(TicketType.PORTAL,
                new net.minecraft.world.level.ChunkPos(port.pos),2,port.pos);
        if (!world.isLoaded(port.pos) || !(world.getBlockEntity(port.pos) instanceof FleetMachine m)
                || m.fleet()!=fleet || !m.options.hasUUID("portId") || !m.options.getUUID("portId").equals(link.getUUID("uuid"))
                || !m.enabled() || !m.isOnline()) return null;
        return m;
    }
}
