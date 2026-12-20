package com.flytech.blockentity;

import java.util.UUID;

import com.flytech.FlyTechConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Ownership follows a moving machine. Machines from old worlds may have no owner. */
public abstract class OwnedMachine extends BlockEntity {
    private UUID owner;
    private int fleet;
    public CompoundTag options = new CompoundTag();
    private final java.util.Set<String> chips = new java.util.LinkedHashSet<>();

    public final com.flytech.logic.Cards cards=new com.flytech.logic.Cards();
    public int rate() { return Math.min(32,(chip("speed")?4:1)*cards.speed()); }
    public int fleet() { return fleet; }
    public UUID owner() { return owner; }
    public void bind(int id) { fleet = id; setChanged(); }
    public boolean chip(String id) { return chips.contains(id) || cards.grants(id); }
    public String slots() { return String.join(",", chips); }
    public boolean install(String id) {
        if (!com.flytech.FlyTech.CHIPS.containsKey(id) || chips.size() >= 6 || (id.equals("silk") && chip("fortune")) ||
                (id.equals("fortune") && chip("silk")) || !chips.add(id)) return false;
        setChanged();
        return true;
    }
    public void eject() {
        if (level != null && !level.isClientSide) for (String key : chips)
            net.minecraft.world.level.block.Block.popResource(level, worldPosition,
                    new net.minecraft.world.item.ItemStack(com.flytech.FlyTech.CHIPS.get(key).get()));
        cards.eject(this);
        chips.clear();
        setChanged();
    }
    public boolean enabled() {
        return !options.getBoolean("pause") && (!chip("redstone") || level.hasNeighborSignal(worldPosition));
    }
    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof net.minecraft.server.level.ServerLevel) com.flytech.logic.Fleet.devices.add(this);
    }
    @Override public void setRemoved() {
        if (level instanceof net.minecraft.server.level.ServerLevel) com.flytech.logic.Fleet.devices.remove(this);
        super.setRemoved();
    }

    protected OwnedMachine(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public void placedBy(Player player) {
        owner = player.getUUID();
        setChanged();
    }

    public boolean mayOperate(Player player) {
        if (fleet != 0 && level instanceof net.minecraft.server.level.ServerLevel sl)
            return com.flytech.logic.FleetData.allowed(sl, fleet, player);
        return !player.isSpectator() && (!FlyTechConfig.REQUIRE_OWNER.get() || owner == null
                || owner.equals(player.getUUID()) || player.hasPermissions(2));
    }

    public boolean checkAccess(Player player) {
        if (mayOperate(player)) return true;
        player.displayClientMessage(Component.translatable("msg.flytech.owner_only"), true);
        return false;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        cards.save(tag,registries);
        tag.putInt("fleet", fleet);
        tag.put("options", options.copy());
        tag.putString("chips", slots());
        if (owner != null) tag.putUUID("flytechOwner", owner);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        cards.load(tag,registries);
        fleet = tag.getInt("fleet");
        options = tag.getCompound("options").copy();
        chips.clear();
        for (String chip : tag.getString("chips").split(",")) if (com.flytech.FlyTech.CHIPS.containsKey(chip)) chips.add(chip);
        owner = tag.hasUUID("flytechOwner") ? tag.getUUID("flytechOwner") : null;
    }
}
