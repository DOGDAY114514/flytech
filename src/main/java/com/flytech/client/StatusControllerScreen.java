package com.flytech.client;

import com.flytech.blockentity.StatusControllerBlockEntity;
import com.flytech.menu.StatusControllerMenu;
import com.flytech.net.StatusShiftPayload;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;

public class StatusControllerScreen extends TerminalScreen<StatusControllerMenu> {
    private static final int[] COLORS = {ICE, GREEN, FLUIX, AMBER, RED};
    private EditBox stepBox, targetBox;
    private int lastY = Integer.MIN_VALUE;

    public StatusControllerScreen(StatusControllerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, com.flytech.FlyTech.STATUS_CONTROLLER_ITEM.get(), ICE, 236);
    }

    @Override
    protected void init() {
        super.init();
        stepBox = input(13, 111, 36, "status.step", "16", false);
        targetBox = input(103, 111, 40, "status.target", Integer.toString(defaultTarget()), true);
        key(51, 111, 21, Component.literal("↑"), TEXT, () -> step(1));
        key(74, 111, 21, Component.literal("↓"), TEXT, () -> step(-1));
        key(146, 111, 35, msg("status.go"), ICE, this::goToHeight);
    }

    @Override
    public void containerTick() {
        super.containerTick();
        var be = menu.blockEntity();
        if (!targetBox.isFocused() && be != null && be.getLayerY() != lastY) {
            lastY = be.getLayerY();
            if (lastY != Integer.MIN_VALUE) targetBox.setValue(Integer.toString(lastY));
        }
    }

    private int defaultTarget() {
        StatusControllerBlockEntity be = menu.blockEntity();
        if (be != null && be.getLayerY() != Integer.MIN_VALUE) {
            return be.getLayerY();
        }
        return minecraft != null && minecraft.level != null && minecraft.player != null
                ? minecraft.player.getBlockY()
                : 100;
    }

    private void step(int sign) {
        int value = parse(stepBox, 0);
        if (value == 0) {
            return;
        }
        PacketDistributor.sendToServer(new StatusShiftPayload(
                menu.getBlockPos(), sign * clampStep(value), Integer.MIN_VALUE));
    }

    private void goToHeight() {
        int target = parse(targetBox, Integer.MIN_VALUE);
        if (target == Integer.MIN_VALUE) {
            return;
        }
        PacketDistributor.sendToServer(new StatusShiftPayload(menu.getBlockPos(), 0, target));
    }

    private static int parse(EditBox box, int fallback) {
        try {
            return Integer.parseInt(box.getValue().trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int clampStep(int value) {
        return Math.max(-StatusShiftPayload.MAX_STEP, Math.min(StatusShiftPayload.MAX_STEP, value));
    }

    @Override
    void panel(GuiGraphics g) {
        var be = menu.blockEntity();
        if (be == null) return;
        boolean online = be.isLayerOnline();
        signal(g, msg(online ? "destroyer.online" : "destroyer.offline"), online ? GREEN : RED);
        inset(g, 11, 33, 172, 62);
        String dim = be.getDimension().isEmpty() ? "—" : be.getDimension();
        String y = be.getLayerY() == Integer.MIN_VALUE ? "—" : Integer.toString(be.getLayerY());
        label(g, Component.literal(dim), 17, 39, ICE, 111);
        right(g, Component.literal("Y  " + y), 176, 39, TEXT);
        rect(g, 17, 51, 159, 1, LINE);
        stat(g, "anchor", 17, be.getAnchorCount());
        stat(g, "load", 71, be.getCarriedCount());
        stat(g, "node", 125, be.getNodeCount());
        label(g, msg("status.net"), 17, 70, MUTED, 48);
        int max = be.getMaxChannels();
        right(g, Component.literal(be.getUsedChannels() + " / " + (max < 0 ? "∞" : max)), 176, 70, ICE);
        meter(g, 17, 82, 159, max > 0 ? (double) be.getUsedChannels() / max : 0, ICE);

        label(g, msg("status.step"), 14, 99, MUTED, 80);
        label(g, msg("status.target"), 104, 99, MUTED, 76);
        field(g, stepBox);
        field(g, targetBox);
        label(g, playerInventoryTitle, 14, 136, MUTED, 130);
        rect(g, 18 + font.width(playerInventoryTitle), 140, 162 - font.width(playerInventoryTitle), 1, LINE);
        inset(g, 12, 146, 170, 84);
        inset(g, 186, 33, 40, 197);
        var tier = com.flytech.logic.FlyerTier.of(be.getTierLevel());
        Component tierText = tier.displayName();
        label(g, tierText, 206 - Math.min(28, font.width(tierText)) / 2, 41, FLUIX, 28);
        rect(g, 194, 55, 25, 1, LINE);
        var cards = msg("status.upgrades");
        label(g, cards, 206 - Math.min(28, font.width(cards)) / 2, 62, MUTED, 28);
        for (int i = 0; i < menu.slots.size(); i++) {
            var slot = menu.getSlot(i);
            int x = slot.x, sy = slot.y;
            rect(g, x - 1, sy - 1, 18, 18, INK);
            rect(g, x, sy, 16, 16, i < 5 ? 0xFF191927 : 0xFF222634);
            rect(g, x, sy + 15, 16, 1, LINE);
            rect(g, x + 15, sy, 1, 16, LINE);
            if (i < 5) {
                int color = COLORS[i];
                String numeral = com.flytech.logic.FlyerTier.of(i + 2).name();
                label(g, Component.literal(numeral), 189, sy + 4, color, 11);
                rect(g, x + 17, sy + 2, 1, 12, color);
                if (!slot.hasItem()) {
                    rect(g, x + 3, sy + 4, 10, 8, LINE);
                    rect(g, x + 4, sy + 5, 8, 5, BLACK);
                    for (int k = 0; k < 3; k++) rect(g, x + 5 + 2 * k, sy + 11, 1, 2, DIM);
                }
            }
        }
    }

    private void stat(GuiGraphics g, String key, int x, int count) {
        label(g, msg("status." + key), x, 56, MUTED, 29);
        right(g, Component.literal(Integer.toString(count)), x + 49, 56, TEXT);
    }
}
