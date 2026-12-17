package com.flytech.client;

import com.flytech.menu.FlyerMenu;
import com.flytech.net.FrameHeightPayload;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;

public class FlyerScreen extends TerminalScreen<FlyerMenu> {
    private EditBox heightBox;
    private Button build;
    private int lastHeight = Integer.MIN_VALUE;

    public FlyerScreen(FlyerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, com.flytech.FlyTech.ME_FLYER_ITEM.get(), FLUIX, 216);
    }

    @Override
    protected void init() {
        super.init();
        heightBox = input(54, 95, 46, "flyer.height", Integer.toString(menu.buildHeight()), true);
        key(104, 95, 24, Component.literal("▲"), TEXT, () -> stepHeight(1));
        key(130, 95, 24, Component.literal("▼"), TEXT, () -> stepHeight(-1));
        key(158, 95, 66, msg("flyer.apply"), ICE, this::applyHeight);
        build = key(12, 122, 131, msg("flyer.build"), FLUIX, () -> {
            if (parseHeight(menu.buildHeight()) != menu.buildHeight()) applyHeight();
            send(FlyerMenu.BUTTON_BUILD);
        });
        build.active = menu.hasCompleteSelection();
        key(147, 122, 77, msg("flyer.clear"), TEXT, () -> send(FlyerMenu.BUTTON_CLEAR));

        int[] ids = {FlyerMenu.BUTTON_DOWN_16, FlyerMenu.BUTTON_DOWN_1,
                FlyerMenu.BUTTON_UP_1, FlyerMenu.BUTTON_UP_16};
        String[] labels = {"-16", "-1", "+1", "+16"};
        for (int i = 0; i < ids.length; i++) {
            int action = ids[i];
            key(12 + i * 54, 186, 50, Component.literal(labels[i]), TEXT, () -> send(action));
        }
    }

    private void send(int action) {
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, action);
    }

    private void stepHeight(int dy) {
        int current = parseHeight(menu.buildHeight());
        heightBox.setValue(Integer.toString(Mth.clamp(current + dy,
                minecraft.level.getMinBuildHeight() + 2, minecraft.level.getMaxBuildHeight() - 2)));
        applyHeight();
    }

    private void applyHeight() {
        int y = parseHeight(menu.buildHeight());
        PacketDistributor.sendToServer(new FrameHeightPayload(menu.getBlockPos(), y));
    }

    private int parseHeight(int fallback) {
        try {
            return Integer.parseInt(heightBox.getValue().trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    @Override
    public void containerTick() {
        super.containerTick();
        build.active = menu.hasCompleteSelection();
        if (heightBox != null && !heightBox.isFocused() && lastHeight != menu.buildHeight()) {
            lastHeight = menu.buildHeight();
            String expected = Integer.toString(menu.buildHeight());
            if (!heightBox.getValue().equals(expected)) {
                heightBox.setValue(expected);
            }
        }
    }

    @Override
    void panel(GuiGraphics g) {
        var be = menu.blockEntity();
        boolean anchored = be != null && be.isAnchored();
        signal(g, msg(anchored ? "flyer.linked" : "flyer.free"), anchored ? GREEN : MUTED);
        inset(g, 11, 33, 214, 56);
        int width = Math.abs(menu.cornerBX() - menu.cornerAX()) + 1;
        int depth = Math.abs(menu.cornerBZ() - menu.cornerAZ()) + 1;
        blueprint(g, width, depth);
        if (menu.hasCompleteSelection()) {
            label(g, msg("flyer.corner_a", menu.cornerAX(), menu.cornerAY(), menu.cornerAZ()), 82, 41, TEXT, 136);
            label(g, msg("flyer.corner_b", menu.cornerBX(), menu.cornerBY(), menu.cornerBZ()), 82, 56, TEXT, 136);
            label(g, msg("flyer.area", width, depth, menu.buildHeight()), 82, 72, FLUIX, 136);
        } else {
            g.drawWordWrap(font, msg(menu.hasFirstCorner() ? "flyer.need_b" : "flyer.no_selection"),
                    82, 48, 133, MUTED);
        }
        label(g, msg("flyer.height"), 13, 100, MUTED, 40);
        field(g, heightBox);
        label(g, msg("flyer.hint_shield"), 13, 147, MUTED, 211);
        rect(g, 12, 162, 212, 1, LINE);
        label(g, msg("flyer.shift"), 13, 170, TEXT, 103);
        right(g, Component.literal("Y  " + menu.getBlockPos().getY()), 223, 170, ICE);
    }

    private void blueprint(GuiGraphics g, int w, int d) {
        for (int i = 0; i < 10; i++) rect(g, 19 + i * 6, 39, 1, 43, 0xFF1C2130);
        for (int i = 0; i < 8; i++) rect(g, 19, 39 + i * 6, 55, 1, 0xFF1C2130);
        if (!menu.hasCompleteSelection()) {
            rect(g, 41, 60, 11, 1, DIM);
            rect(g, 46, 55, 1, 11, DIM);
            return;
        }
        double scale = Math.min(46.0 / w, 34.0 / d);
        int dx = Math.max(6, (int) (w * scale)), dz = Math.max(6, (int) (d * scale));
        int x = 46 - dx / 2, z = 60 - dz / 2;
        rect(g, x, z, dx, dz, 0x303F2488);
        for (int i = 0; i <= dx; i += 4) {
            rect(g, x + i, z, 2, 1, FLUIX);
            rect(g, x + i, z + dz, 2, 1, FLUIX);
        }
        for (int i = 0; i <= dz; i += 4) {
            rect(g, x, z + i, 1, 2, FLUIX);
            rect(g, x + dx, z + i, 1, 2, FLUIX);
        }
        for (int u : new int[]{x, x + dx}) for (int v : new int[]{z, z + dz}) {
            rect(g, u - 2, v - 2, 5, 5, ICE);
            rect(g, u - 1, v - 1, 3, 3, BLACK);
            rect(g, u, v, 1, 1, TEXT);
        }
    }
}
