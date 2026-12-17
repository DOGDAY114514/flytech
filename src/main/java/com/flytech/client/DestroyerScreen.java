package com.flytech.client;

import com.flytech.FlyTech;
import com.flytech.menu.DestroyerMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Confirmation stays in-world, where the player can inspect the actual footprint. */
public class DestroyerScreen extends TerminalScreen<DestroyerMenu> {
    private Button radius, action;

    public DestroyerScreen(DestroyerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, FlyTech.CHUNK_DESTROYER_ITEM.get(), AMBER, 199);
    }

    private void send(int id) {
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
    }

    @Override
    protected void init() {
        super.init();
        radius = key(12, 168, 103, Component.empty(), TEXT, () -> send(DestroyerMenu.RADIUS));
        action = key(120, 168, 104, Component.empty(), AMBER, () -> send(switch (menu.mode()) {
            case 1 -> DestroyerMenu.CANCEL;
            case 2 -> DestroyerMenu.STOP;
            default -> DestroyerMenu.PREVIEW;
        }));
        updateButtons();
    }

    private void updateButtons() {
        radius.active = menu.mode() == 0;
        radius.setMessage(msg("destroyer.radius", menu.radius()));
        action.setMessage(msg(switch (menu.mode()) {
            case 1 -> "destroyer.cancel";
            case 2 -> "destroyer.stop";
            default -> "destroyer.preview";
        }));
    }

    @Override
    public void containerTick() {
        super.containerTick();
        updateButtons();
    }

    @Override
    void panel(GuiGraphics g) {
        int width = menu.radius() * 32 + 1;
        int total = width * width * menu.depth();
        boolean preview = menu.mode() == 1;
        double progress = preview ? 0 : (double) menu.scanned() / total;
        signal(g, msg(menu.online() ? "destroyer.online" : "destroyer.offline"), menu.online() ? GREEN : RED);
        inset(g, 11, 33, 214, 64);
        int color = preview ? AMBER : menu.mode() == 2 ? (menu.online() ? GREEN : RED) : MUTED;
        String state = preview ? "ready" : menu.mode() != 2 ? "wait" : menu.online() ? "busy" : "paused";
        value(g, width + " × " + width + " × " + menu.depth(), 18, 41, TEXT);
        right(g, msg("destroyer." + state), 217, 41, color);
        rect(g, 18, 55, 199, 1, LINE);
        stat(g, 18, "total", total, TEXT);
        stat(g, 87, preview ? "available" : "blocks", menu.blocks(), ICE);
        stat(g, 156, preview ? "protected" : "skip", menu.skipped(), AMBER);
        label(g, msg("destroyer.scan"), 13, 104, MUTED, 110);
        right(g, Component.literal((int) (100 * progress) + "%"), 223, 104, AMBER);
        meter(g, 12, 117, 212, progress, AMBER);
        rect(g, 12, 134, 2, 23, color);
        g.drawWordWrap(font, msg(preview ? "destroyer.confirm" :
                menu.mode() == 2 ? "destroyer.running" : "destroyer.hint"), 21, 136, 202, TEXT);
    }

    private void stat(GuiGraphics g, int x, String key, int n, int color) {
        label(g, msg("destroyer." + key), x, 62, MUTED, 61);
        value(g, Integer.toString(n), x, 78, color);
    }
}
