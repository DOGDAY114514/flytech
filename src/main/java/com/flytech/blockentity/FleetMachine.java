package com.flytech.blockentity;

import com.flytech.FlyTech;
import com.flytech.block.FleetBlock;
import com.flytech.storage.InfiniteStorage;
import appeng.api.networking.*;
import appeng.api.storage.*;
import appeng.api.stacks.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;

public class FleetMachine extends AeFlyerBlockEntity implements IStorageProvider {
    public final String kind;
    public final InfiniteStorage vault;
    public String report = "";
    public int scan;
    public FleetMachine(BlockPos p, BlockState s) {
        super(FlyTech.MODULE_BE.get(), p, s);
        kind = ((FleetBlock)s.getBlock()).id;
        vault = new InfiniteStorage(s.getBlock().getName(), ignored -> setChanged(),true);
    }
    @Override protected double idlePower() { return kind.equals("graphite_cable") ? 0.1 : 2; }
    @Override protected Item icon() { return getBlockState().getBlock().asItem(); }
    @Override protected void configure(IManagedGridNode n) {
        switch (kind) {
            case "graphite_cable", "quantum", "spatial", "wireless" -> n.setFlags(GridFlags.DENSE_CAPACITY);
            case "graphite_storage" -> {
                n.setFlags(GridFlags.REQUIRE_CHANNEL);
                n.addService(IStorageProvider.class, this);
            }
            default -> n.setFlags(GridFlags.REQUIRE_CHANNEL);
        }
    }
    @Override public void mountInventories(IStorageMounts mounts) { mounts.mount(vault, 0); }
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider regs) {
        super.saveAdditional(tag, regs);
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
        vault.view().clear();
        for (var el : tag.getList("vault", 10)) {
            var e = (CompoundTag)el;
            vault.insertInternal(AEKey.fromTagGeneric(regs, e.getCompound("key")), e.getLong("n"));
        }
    }
}
