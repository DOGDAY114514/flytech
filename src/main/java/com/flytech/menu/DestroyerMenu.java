package com.flytech.menu;

import com.flytech.FlyTech;
import com.flytech.blockentity.ChunkDestroyerBlockEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;

public final class DestroyerMenu extends AbstractContainerMenu {
    public static final int RADIUS = 0, PREVIEW = 1, CANCEL = 2, STOP = 3;
    private final ChunkDestroyerBlockEntity machine;
    private final SimpleContainerData data = new SimpleContainerData(10);

    public DestroyerMenu(int id, ChunkDestroyerBlockEntity machine) {
        super(FlyTech.DESTROYER_MENU.get(), id);
        this.machine = machine;
        refresh();
        addDataSlots(data);
    }

    public static DestroyerMenu fromNetwork(int id, Inventory inventory, FriendlyByteBuf buf) {
        buf.readBlockPos();
        return new DestroyerMenu(id, null);
    }

    private void refresh() {
        if (machine == null) return;
        data.set(9, machine.depth());
        data.set(0, machine.getRadius());
        data.set(1, machine.isRunning() ? 2 : machine.isPreviewing() ? 1 : 0);
        data.set(2, machine.isOnline() ? 1 : 0);
        setCount(3, machine.isPreviewing() ? machine.getPreviewBlocks() : machine.getMined());
        setCount(5, machine.isPreviewing() ? machine.getPreviewSkipped() : machine.getProtectedSkipped());
        setCount(7, machine.getCursor());
    }

    private void setCount(int slot, long value) {
        data.set(slot, (int) value & 65535);
        data.set(slot + 1, (int) (value >>> 16));
    }

    private int count(int slot) {
        return (data.get(slot) & 65535) | (data.get(slot + 1) << 16);
    }

    public int depth() { return data.get(9); }
    public int radius() { return data.get(0); }
    public int mode() { return data.get(1); }
    public boolean online() { return data.get(2) != 0; }
    public int blocks() { return count(3); }
    public int skipped() { return count(5); }
    public int scanned() { return count(7); }

    @Override
    public void broadcastChanges() {
        refresh();
        super.broadcastChanges();
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (!stillValid(player)) return false;
        switch (id) {
            case RADIUS -> machine.cycleRadius();
            case PREVIEW -> machine.beginPreview(player);
            case CANCEL -> machine.cancelPreview(player);
            case STOP -> machine.stop(player);
            default -> { return false; }
        }
        broadcastChanges();
        return true;
    }

    @Override
    public boolean stillValid(Player player) {
        return machine != null && Container.stillValidBlockEntity(machine, player) && machine.mayOperate(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }
}
