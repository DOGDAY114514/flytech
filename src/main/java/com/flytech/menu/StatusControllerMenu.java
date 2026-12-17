package com.flytech.menu;

import com.flytech.FlyTech;
import com.flytech.blockentity.StatusControllerBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** 飞行器状态控制器 GUI：5 个升级卡槽 + 玩家物品栏。 */
public class StatusControllerMenu extends AbstractContainerMenu {

    public static final int CARD_SLOTS = StatusControllerBlockEntity.CARD_SLOTS;

    private final BlockPos pos;
    private final StatusControllerBlockEntity be;
    private final Container container;

    public StatusControllerMenu(int id, Inventory playerInventory, StatusControllerBlockEntity be) {
        super(FlyTech.STATUS_MENU.get(), id);
        this.pos = be.getBlockPos();
        this.be = be;
        this.container = be;
        init(playerInventory);
    }

    private StatusControllerMenu(int id, Inventory playerInventory, BlockPos pos) {
        super(FlyTech.STATUS_MENU.get(), id);
        this.pos = pos;
        if (playerInventory.player.level().getBlockEntity(pos) instanceof StatusControllerBlockEntity s) {
            this.be = s;
            this.container = s;
        } else {
            this.be = null;
            this.container = new SimpleContainer(CARD_SLOTS);
        }
        init(playerInventory);
    }

    public static StatusControllerMenu fromNetwork(int id, Inventory inventory, FriendlyByteBuf buf) {
        return new StatusControllerMenu(id, inventory, buf.readBlockPos());
    }

    private void init(Inventory playerInventory) {
        for (int i = 0; i < CARD_SLOTS; i++) {
            addSlot(new Slot(container, i, 202, 83 + i * 27) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return container.canPlaceItem(getContainerSlot(), stack);
                }

                @Override
                public int getMaxStackSize() {
                    return 1;
                }
            });
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(playerInventory, col + row * 9 + 9, 17 + col * 18, 151 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(playerInventory, col, 17 + col * 18, 209));
        }
    }

    /** GUI 按钮：0=升高 16，1=升高 1，2=降低 1，3=降低 16（状态控制器按 Y 管一层，直接控高度）。 */
    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (!stillValid(player) || id < 0 || id > 3) {
            return false;
        }
        int delta = switch (id) {
            case 0 -> 16;
            case 1 -> 1;
            case 2 -> -1;
            default -> -16;
        };
        return be.shiftBy(player, delta);
    }

    /** GUI 发自定义升降包时需要它来定位是哪台状态控制器。 */
    public BlockPos getBlockPos() {
        return pos;
    }

    public StatusControllerBlockEntity blockEntity() {
        return be;
    }

    @Override
    public boolean stillValid(Player player) {
        return be != null && be.stillValid(player) && be.mayOperate(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (slot == null || !slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        if (index < CARD_SLOTS) {
            if (!moveItemStackTo(stack, CARD_SLOTS, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (!moveItemStackTo(stack, 0, CARD_SLOTS, false)) {
                return ItemStack.EMPTY;
            }
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }
}
