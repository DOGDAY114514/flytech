package com.flytech.blockentity;

import com.flytech.FlyTech;
import com.flytech.block.FleetBlock;
import com.flytech.storage.InfiniteStorage;
import com.flytech.logic.FlyingStorage;
import appeng.api.networking.*;
import appeng.api.storage.*;
import appeng.api.stacks.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;

public class FleetMachine extends AeFlyerBlockEntity implements IStorageProvider {
    public final String kind;
    public final com.flytech.logic.DeckProvider deck=new com.flytech.logic.DeckProvider(this);
    public final InfiniteStorage vault;
    public final FlyingStorage bus;
    public final com.flytech.logic.Plant plant;
    public String report = "";
    public int scan;
    public final java.util.List<com.flytech.logic.Scout> flights=new java.util.ArrayList<>();
    public final com.flytech.logic.Supply supply = new com.flytech.logic.Supply();
    public boolean active;
    public int load, docked=4, chargeBars;
    public int[] hologram = new int[0];
    public void syncVisual(boolean working, int[] shape) {
        int resting=4-flights.size(),bars=options.getInt("charge")/256;
        int intensity=working&&plant!=null?Math.min(6,rate()+(options.getBoolean("boost")?3:0)+(options.getBoolean("work")?1:0)):0;
        if (load==intensity && working==active && java.util.Arrays.equals(shape,hologram) && docked==resting && chargeBars==bars) return;
        load=intensity; docked=resting; chargeBars=bars;
        boolean remount=active!=working&&kind.equals("infinite_core");
        active=working; hologram=shape;
        if(remount&&gridNode()!=null)appeng.api.storage.IStorageProvider.requestUpdate(mainNode());
        level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),2);
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider regs) {
        var t=new CompoundTag();
        t.putInt("docked",docked); t.putInt("bars",chargeBars);
        t.putBoolean("active",active);t.putInt("intensity",load);
        t.putIntArray("shape",hologram);
        return t;
    }
    @Override public void handleUpdateTag(CompoundTag t, HolderLookup.Provider regs) {
        docked=t.getInt("docked"); chargeBars=t.getInt("bars");
        active=t.getBoolean("active");load=t.getInt("intensity");
        hologram=t.getIntArray("shape");
    }
    @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }
    @Override public void onDataPacket(net.minecraft.network.Connection c,
            net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket packet,HolderLookup.Provider regs) {
        handleUpdateTag(packet.getTag(),regs);
    }
    @Override public void setRemoved() { supply.cancel(); if(plant!=null) plant.close(); super.setRemoved(); }
    public FleetMachine(BlockPos p, BlockState s) {
        super(FlyTech.MODULE_BE.get(), p, s);
        kind = ((FleetBlock)s.getBlock()).id;
        plant = com.flytech.logic.Plant.supports(kind) ? new com.flytech.logic.Plant(this) : null;
        bus = kind.equals("flying_storage_bus") || kind.startsWith("area_") ? new FlyingStorage(this) : null;
        vault = new InfiniteStorage(s.getBlock().getName(), ignored -> setChanged(),true,kind.equals("area_pattern")||kind.equals("infinite_core"));
    }
    @Override protected double idlePower() { return kind.equals("graphite_cable") ? 0.1 : 2; }
    @Override protected Item icon() { return getBlockState().getBlock().asItem(); }
    @Override protected void configure(IManagedGridNode n) {
        n.addService(appeng.api.networking.crafting.ICraftingProvider.class,deck);
        switch (kind) {
            case "graphite_cable", "quantum", "spatial", "wireless" -> n.setFlags(GridFlags.DENSE_CAPACITY);
            case "graphite_storage", "flying_storage_bus", "infinite_core" -> {
                n.setFlags(GridFlags.REQUIRE_CHANNEL);
                n.addService(IStorageProvider.class, this);
            }
            default -> n.setFlags(GridFlags.REQUIRE_CHANNEL);
        }
    }
    @Override public void mountInventories(IStorageMounts mounts) { if(!kind.equals("infinite_core")||active)mounts.mount(bus == null ? vault : bus, 0); }
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider regs) {
        deck.saveMatrix();
        super.saveAdditional(tag, regs);
        if(plant!=null) plant.save(tag,regs);
        ListTag list = new ListTag();
        vault.view().forEach((key,count) -> {
            var entry = new CompoundTag();
            entry.put("key", key.toTagGeneric(regs));
            entry.putLong("n", count);
            list.add(entry);
        });
        if (!list.isEmpty()) tag.put("vault", list);
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider regs) {
        super.loadAdditional(tag, regs);
        if(plant!=null) plant.load(tag,regs);
        vault.view().clear();
        for (var el : tag.getList("vault", 10)) {
            var e = (CompoundTag)el;
            vault.insertInternal(AEKey.fromTagGeneric(regs, e.getCompound("key")), e.getLong("n"));
        }
    }
}
