package com.flytech.menu;

import java.util.UUID;

import com.flytech.FlyTech;
import com.flytech.blockentity.MeFlyerBlockEntity;
import com.flytech.logic.FlyerSelection;
import com.flytech.logic.FrameBuilder;
import com.flytech.logic.FlyerRegistry;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;

/**
 * ME 飞行器的「搭建台」GUI：显示框选的两个角与区域尺寸，一个「一键搭建」按钮。
 *
 * <p>没有物品槽；框选数据在服务端 {@link FlyerSelection} 里，通过 {@link ContainerData} 同步给客户端
 * （x1,y1,z1,x2,y2,z2,是否完整,搭建高度,所在层 Y）。</p>
 */
public class FlyerMenu extends AbstractContainerMenu {

    public static final int DATA_SIZE = 9;
    public static final int BUTTON_BUILD = 1;
    public static final int BUTTON_CLEAR = 2;
    public static final int BUTTON_UP_16 = 3;
    public static final int BUTTON_UP_1 = 4;
    public static final int BUTTON_DOWN_1 = 5;
    public static final int BUTTON_DOWN_16 = 6;

    private final BlockPos pos;
    private final MeFlyerBlockEntity be;
    private final UUID owner;
    private final int[] data = new int[DATA_SIZE];

    public FlyerMenu(int id, Inventory inventory, MeFlyerBlockEntity be) {
        this(id, inventory, be.getBlockPos(), be, inventory.player.getUUID());
    }

    private FlyerMenu(int id, Inventory inventory, BlockPos pos) {
        this(id, inventory, pos, find(inventory, pos), null);
    }

    private FlyerMenu(int id, Inventory inventory, BlockPos pos, MeFlyerBlockEntity be, UUID owner) {
        super(FlyTech.FLYER_MENU.get(), id);
        this.pos = pos;
        this.be = be;
        this.owner = owner;
        addDataSlots(new ContainerData() {
            @Override
            public int get(int index) {
                return data[index];
            }

            @Override
            public void set(int index, int value) {
                data[index] = value;
            }

            @Override
            public int getCount() {
                return DATA_SIZE;
            }
        });
        refreshSelection();
    }

    private static MeFlyerBlockEntity find(Inventory inventory, BlockPos pos) {
        return inventory.player.level().getBlockEntity(pos) instanceof MeFlyerBlockEntity flyer ? flyer : null;
    }

    public static FlyerMenu fromNetwork(int id, Inventory inventory, FriendlyByteBuf buf) {
        return new FlyerMenu(id, inventory, buf.readBlockPos());
    }

    @Override
    public void broadcastChanges() {
        refreshSelection();
        super.broadcastChanges();
    }

    /** 服务端把框选写进 data；客户端忽略（owner 为空，data 由网络包写入）。 */
    private void refreshSelection() {
        if (owner == null) {
            return;
        }
        data[8] = be == null ? Integer.MIN_VALUE : be.getLayerY();
        FlyerSelection.Selection sel = FlyerSelection.get(owner);
        if (sel == null) {
            data[6] = 0;
            data[7] = 0;
            return;
        }
        data[0] = sel.a().getX();
        data[1] = sel.a().getY();
        data[2] = sel.a().getZ();
        data[7] = sel.buildY();
        if (!sel.hasB()) {
            data[6] = 2;
            return;
        }
        data[3] = sel.b().getX();
        data[4] = sel.b().getY();
        data[5] = sel.b().getZ();
        data[6] = 1;
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (!(player instanceof ServerPlayer serverPlayer) || !(player.level() instanceof ServerLevel level)) {
            return false;
        }
        if (!stillValid(player)) return false;
        if (id == BUTTON_CLEAR) {
            FlyerSelection.clear(serverPlayer);
            refreshSelection();
            serverPlayer.displayClientMessage(Component.translatable("msg.flytech.selector_cleared"), true);
            return true;
        }
        if (id >= BUTTON_UP_16 && id <= BUTTON_DOWN_16) {
            int delta = switch (id) {
                case BUTTON_UP_16 -> 16;
                case BUTTON_UP_1 -> 1;
                case BUTTON_DOWN_1 -> -1;
                default -> -16;
            };
            int layerY = be == null ? Integer.MIN_VALUE : be.getLayerY();
            if (layerY == Integer.MIN_VALUE) {
                serverPlayer.displayClientMessage(Component.translatable("msg.flytech.no_layer"), true);
                return false;
            }
            if (serverPlayer.blockPosition().distSqr(pos) > 32 * 32) {
                serverPlayer.displayClientMessage(Component.translatable("msg.flytech.build_too_far"), true);
                return false;
            }
            if (FlyerRegistry.shiftLayer(level, layerY, delta, player, be.fleet())) {
                serverPlayer.displayClientMessage(Component.translatable("msg.flytech.layer.moved",
                        Integer.toString(delta)), true);
                return true;
            }
            serverPlayer.displayClientMessage(Component.translatable("msg.flytech.layer.blocked", delta), true);
            return false;
        }
        if (id != BUTTON_BUILD) {
            return false;
        }

        FlyerSelection.Selection sel = FlyerSelection.get(serverPlayer);
        if (sel == null || !sel.hasB()) {
            serverPlayer.displayClientMessage(Component.translatable("msg.flytech.build_noselect"), true);
            return false;
        }
        if (serverPlayer.blockPosition().distSqr(pos) > 32 * 32) {
            serverPlayer.displayClientMessage(Component.translatable("msg.flytech.build_too_far"), true);
            return false;
        }

        int result = FrameBuilder.build(level, sel.a(), sel.b(), sel.buildY(), serverPlayer, be.fleet());
        switch (result) {
            case FrameBuilder.RESULT_BAD_HEIGHT ->
                serverPlayer.displayClientMessage(Component.translatable("msg.flytech.build_bad_height"), true);
            case FrameBuilder.RESULT_TOO_BIG ->
                serverPlayer.displayClientMessage(Component.translatable("msg.flytech.build_too_big"), true);
            case FrameBuilder.RESULT_BLOCKED ->
                serverPlayer.displayClientMessage(Component.translatable("msg.flytech.build_blocked"), true);
            case FrameBuilder.RESULT_DEGENERATE ->
                serverPlayer.displayClientMessage(Component.translatable("msg.flytech.build_degenerate"), true);
            default -> {
                if (result > 0) {
                    FlyerSelection.clear(serverPlayer);
                    refreshSelection();
                    serverPlayer.displayClientMessage(Component.translatable("msg.flytech.build_ok", result), true);
                    return true;
                }
            }
        }
        return false;
    }

    /** 客户端读到的搭建高度（Y）。 */
    public int buildHeight() {
        return data[7];
    }

    /** 这台飞行器所在层的 Y；还没成层时是 {@link Integer#MIN_VALUE}。 */
    public int layerY() {
        return data[8];
    }

    /** 框选是否完整（A、B 都有）。 */
    public boolean hasCompleteSelection() {
        return data[6] == 1;
    }

    public boolean hasFirstCorner() {
        return data[6] != 0;
    }

    public int cornerAX() {
        return data[0];
    }

    public int cornerAY() {
        return data[1];
    }

    public int cornerAZ() {
        return data[2];
    }

    public int cornerBX() {
        return data[3];
    }

    public int cornerBY() {
        return data[4];
    }

    public int cornerBZ() {
        return data[5];
    }

    public MeFlyerBlockEntity blockEntity() {
        return be;
    }

    public BlockPos getBlockPos() {
        return pos;
    }

    @Override
    public boolean stillValid(Player player) {
        return be != null && player.blockPosition().distSqr(pos) <= 32 * 32
                && player.level().getBlockEntity(pos) == be && be.mayOperate(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }
}
