package com.flytech.logic;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;

/**
 * 服务端内存里的"框选"状态：一个玩家同时只保存一对角点 + 一个<b>搭建高度</b>。
 *
 * <p>三步操作：第一次右键 = 角 A；第二次右键 = 角 B（X/Z 决定方形大小）；之后每次右键
 * = 调整搭建高度（方块所在的 Y），也可以在飞行器 GUI 里直接输入。</p>
 *
 * <p>不落盘：下线/重启后要重新框。界面和「一键搭建」都在服务端读这里的数据，
 * 客户端只看到同步过去的坐标与高度。</p>
 */
public final class FlyerSelection {

    public static final int RESULT_A = 0;
    public static final int RESULT_B = 1;
    public static final int RESULT_HEIGHT = 2;

    /** 一次框选：两个角点（B 可能还没选）+ 搭建高度。 */
    public static final class Selection {
        private final BlockPos a;
        private BlockPos b;
        private int buildY;

        private Selection(BlockPos a) {
            this.a = a;
            this.buildY = a.getY();
        }

        public BlockPos a() {
            return a;
        }

        public BlockPos b() {
            return b;
        }

        public boolean hasB() {
            return b != null;
        }

        public int buildY() {
            return buildY;
        }
    }

    private static final Map<UUID, Selection> SELECTIONS = new HashMap<>();

    private FlyerSelection() {
    }

    /**
     * @return {@link #RESULT_A} 选中 A、{@link #RESULT_B} 选中 B、{@link #RESULT_HEIGHT} 调整了高度
     */
    public static int select(Player player, BlockPos pos) {
        Selection s = SELECTIONS.get(player.getUUID());
        if (s == null) {
            SELECTIONS.put(player.getUUID(), new Selection(pos.immutable()));
            sync(player);
            return RESULT_A;
        }
        if (s.b == null) {
            s.b = pos.immutable();
            // 默认搭建高度取两点里更高的那个；随后可以再右键 / GUI 里改
            s.buildY = Math.max(s.a.getY(), pos.getY());
            sync(player);
            return RESULT_B;
        }
        s.buildY = pos.getY();
        sync(player);
        return RESULT_HEIGHT;
    }

    /** 直接设置搭建高度（GUI 输入框 / Shift+滚轮用）。没框选过返回 false。 */
    public static boolean setHeight(Player player, int y) {
        Selection s = SELECTIONS.get(player.getUUID());
        if (s == null) {
            return false;
        }
        s.buildY = y;
        sync(player);
        return true;
    }

    /** 把当前框选同步给客户端画虚线框。 */
    private static void sync(Player player) {
        if (!(player instanceof net.minecraft.server.level.ServerPlayer serverPlayer)) {
            return;
        }
        Selection s = SELECTIONS.get(serverPlayer.getUUID());
        if (s == null) {
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(serverPlayer,
                    new com.flytech.net.SelectionSyncPayload(false, BlockPos.ZERO, false, BlockPos.ZERO, 0));
            return;
        }
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(serverPlayer,
                new com.flytech.net.SelectionSyncPayload(true, s.a, s.hasB(), s.hasB() ? s.b : BlockPos.ZERO, s.buildY));
    }

    public static Selection get(Player player) {
        return SELECTIONS.get(player.getUUID());
    }

    public static Selection get(UUID id) {
        return SELECTIONS.get(id);
    }

    public static void clear(Player player) {
        SELECTIONS.remove(player.getUUID());
        sync(player);
    }

    public static void clear(UUID id) {
        SELECTIONS.remove(id);
    }

    public static void clearAll() {
        SELECTIONS.clear();
    }
}
