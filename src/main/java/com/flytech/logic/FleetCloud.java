package com.flytech.logic;

import appeng.api.networking.IGrid;
import appeng.api.stacks.AEKey;
import appeng.api.storage.IStorageProvider;
import com.flytech.blockentity.FleetMachine;
import com.flytech.storage.InfiniteStorage;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

/** One ledger per fleet, one mount per grid, even if several ports share the same cable. */
final class FleetCloud extends SavedData {
    private final Map<Integer,InfiniteStorage> stores=new HashMap<>();
    private final Map<Integer,Set<UUID>> ports=new HashMap<>();
    private record Mount(int fleet,IGrid grid) {}
    private final Map<Mount,IStorageProvider> active=new HashMap<>();
    private final ListTag unresolved=new ListTag();

    static FleetCloud get(ServerLevel l) {
        return l.getServer().overworld().getDataStorage().computeIfAbsent(
                new Factory<>(FleetCloud::new,FleetCloud::load),"flytech_cloud");
    }
    InfiniteStorage store(int id) {
        return stores.computeIfAbsent(id,k->new InfiniteStorage(Component.literal("舰队云仓 #"+id),s->{
            setDirty();
            for(var mount:active.keySet()) if(mount.fleet==id) mount.grid.getStorageService().invalidateCache();
        },true,true));
    }
    boolean linked(int id,CompoundTag port) {
        return port.hasUUID("uuid") && ports.getOrDefault(id,Set.of()).contains(port.getUUID("uuid"));
    }
    String toggle(int id,CompoundTag port) {
        var links=ports.computeIfAbsent(id,k->new HashSet<>());
        var uuid=port.getUUID("uuid");
        boolean add=links.add(uuid);
        if(!add) links.remove(uuid);
        setDirty();
        reconcile();
        return add?"已授权该端口所在网络读写舰队云仓":"已撤销此端口授权 · 云仓物资保留";
    }
    void reconcile() {
        if(active.isEmpty() && ports.isEmpty()) return;
        Set<Mount> wanted=new HashSet<>();
        for(var d:Fleet.devices) if(d instanceof FleetMachine m && !m.isRemoved() && m.enabled()
                && m.options.hasUUID("portId") && ports.getOrDefault(m.fleet(),Set.of()).contains(m.options.getUUID("portId"))
                && m.isOnline()) wanted.add(new Mount(m.fleet(),m.gridNode().getGrid()));
        active.entrySet().removeIf(e->{
            if(wanted.contains(e.getKey())) return false;
            e.getKey().grid.getStorageService().removeGlobalStorageProvider(e.getValue());
            return true;
        });
        for(var mount:wanted) active.computeIfAbsent(mount,k->{
            var ledger=store(k.fleet);
            IStorageProvider provider=mounts->mounts.mount(ledger,100);
            k.grid.getStorageService().addGlobalStorageProvider(provider);
            return provider;
        });
    }
    static FleetCloud load(CompoundTag tag,HolderLookup.Provider regs) {
        var cloud=new FleetCloud();
        for(var el:tag.getList("entries",10)) {
            var e=(CompoundTag)el;
            int id=e.getInt("id");
            if(e.hasUUID("port")) cloud.ports.computeIfAbsent(id,k->new HashSet<>()).add(e.getUUID("port"));
            else {
                var key=AEKey.fromTagGeneric(regs,e.getCompound("key"));
                if(key==null) cloud.unresolved.add(e.copy());
                else cloud.store(id).insertInternal(key,e.getLong("n"));
            }
        }
        return cloud;
    }
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider regs) {
        var list=unresolved.copy();
        ports.forEach((id,links)->links.forEach(port->{
            var e=new CompoundTag(); e.putInt("id",id); e.putUUID("port",port); list.add(e);
        }));
        stores.forEach((id,inv)->inv.view().forEach((key,count)->{
            var e=new CompoundTag(); e.putInt("id",id); e.put("key",key.toTagGeneric(regs)); e.putLong("n",count); list.add(e);
        }));
        tag.put("entries",list);
        return tag;
    }
}
