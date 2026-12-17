package com.flytech.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

/** Shared graphite chassis, recessed displays and illuminated keys. All panel coordinates are local. */
abstract class TerminalScreen<M extends AbstractContainerMenu> extends AbstractContainerScreen<M> {
    static final int INK = 0xFF05060A, BLACK = 0xFF0B0D13, LINE = 0xFF333747;
    static final int TEXT = 0xFFF0F4FF, MUTED = 0xFFA9B3CA, DIM = 0xFF717E98;
    static final int FLUIX = 0xFFC294FF, ICE = 0xFF6CE4FF, AMBER = 0xFFFFC165;
    static final int GREEN = 0xFF6CF2BD, RED = 0xFFFF827A;
    final int accent;
    private final ItemStack icon;

    TerminalScreen(M menu, Inventory inventory, Component title, ItemLike item, int accent, int height) {
        super(menu, inventory, title);
        imageWidth = 236;
        imageHeight = height;
        this.accent = accent;
        icon = new ItemStack(item);
    }

    static Component msg(String key, Object... args) {
        return Component.translatable("gui.flytech." + key, args);
    }

    static void rect(GuiGraphics g, int x, int y, int w, int h, int color) {
        if (w > 0 && h > 0) g.fill(x, y, x + w, y + h, color);
    }

    static void cut(GuiGraphics g, int x, int y, int w, int h, int color) {
        rect(g, x + 2, y, w - 4, h, color);
        rect(g, x + 1, y + 1, w - 2, h - 2, color);
        rect(g, x, y + 2, w, h - 4, color);
    }

    static void inset(GuiGraphics g, int x, int y, int w, int h) {
        cut(g, x, y, w, h, 0xFF424656);
        cut(g, x, y, w, h - 1, INK);
        g.fillGradient(x + 2, y + 2, x + w - 2, y + h - 2, 0xFF090B11, 0xFF121620);
    }

    void label(GuiGraphics g, Component text, int x, int y, int color, int max) {
        float scale = Math.min(1f, max / (float) Math.max(1, font.width(text)));
        g.pose().pushPose();
        g.pose().translate(x, y + (1 - scale) * 4, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, text, 0, 0, color, false);
        g.pose().popPose();
    }

    void value(GuiGraphics g, String text, int x, int y, int color) {
        g.drawString(font, text, x, y, color, false);
    }

    void right(GuiGraphics g, Component text, int x, int y, int color) {
        g.drawString(font, text, x - font.width(text), y, color, false);
    }

    void signal(GuiGraphics g, Component text, int color) {
        int x = imageWidth - 15;
        right(g, text, x, 12, color);
        x -= font.width(text) + 10;
        rect(g, x - 1, 12, 7, 7, INK);
        rect(g, x, 13, 5, 5, color);
        rect(g, x + 1, 14, 2, 1, TEXT);
    }

    void meter(GuiGraphics g, int x, int y, int w, double fraction, int color) {
        rect(g, x, y, w, 7, INK);
        rect(g, x + 1, y + 1, w - 2, 5, 0xFF2A3040);
        int fill = (int) Math.round(Math.clamp(fraction, 0, 1) * (w - 2));
        rect(g, x + 1, y + 1, fill, 5, color);
        rect(g, x + 1, y + 1, fill, 1, 0x70FFFFFF);
        for (int i = 7; i < w - 2; i += 7) rect(g, x + i, y + 1, 1, 5, BLACK);
    }

    void field(GuiGraphics g, EditBox edit) {
        int x = edit.getX() - leftPos, y = edit.getY() - topPos;
        rect(g, x - 4, y - 5, edit.getWidth() + 8, 19, edit.isFocused() ? accent : 0xFF4A5267);
        rect(g, x - 3, y - 4, edit.getWidth() + 6, 17, INK);
    }

    EditBox input(int x, int y, int width, String key, String initial, boolean signed) {
        EditBox edit = new EditBox(font, leftPos + x + 4, topPos + y + 5, width - 8, 11, msg(key));
        edit.setBordered(false);
        edit.setMaxLength(signed ? 4 : 3);
        edit.setFilter(s -> s.matches(signed ? "-?[0-9]{0,3}" : "[0-9]{0,3}"));
        edit.setTextColor(TEXT);
        edit.setValue(initial);
        return addRenderableWidget(edit);
    }

    Button key(int x, int y, int w, Component text, int tint, Runnable run) {
        return addRenderableWidget(new TerminalKey(leftPos + x, topPos + y, w, text, tint, run));
    }

    private static final class TerminalKey extends Button {
        private final int tint;

        TerminalKey(int x, int y, int width, Component text, int tint, Runnable run) {
            super(x, y, width, 19, text, b -> run.run(), DEFAULT_NARRATION);
            this.tint = tint;
        }

        @Override
        public void renderWidget(GuiGraphics g, int mx, int my, float tick) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            boolean hover = active && isHoveredOrFocused();
            int light = !active ? DIM : tint;
            cut(g, x, y, w, h, hover ? light : INK);
            cut(g, x + 1, y + 1, w - 2, h - 2, active ? 0xFF424859 : 0xFF212431);
            g.fillGradient(x + 2, y + 2, x + w - 2, y + h - 2, 0xFF292E3D, 0xFF181B26);
            int alpha = !active ? 0 : hover ? 0x48000000 : tint == TEXT ? 0 : 0x20000000;
            rect(g, x + 2, y + 2, w - 4, h - 4, (light & 0xFFFFFF) | alpha);
            rect(g, x + 3, y + 1, w - 6, 1, hover ? TEXT : active ? 0xFF606A81 : LINE);
            if (tint != TEXT && active) rect(g, x + 4, y + h - 3, w - 8, 1, tint);
            var font = Minecraft.getInstance().font;
            g.drawString(font, getMessage(), x + (w - font.width(getMessage())) / 2,
                    y + 5, hover ? TEXT : light, false);
        }
    }

    @Override
    protected final void renderBg(GuiGraphics g, float partial, int mx, int my) {
        g.pose().pushPose();
        g.pose().translate(leftPos, topPos, 0);
        int w = imageWidth, h = imageHeight;
        cut(g, 1, 3, w, h, 0x85000000);
        cut(g, 0, 0, w, h, INK);
        cut(g, 1, 1, w - 2, h - 2, 0xFF4A5063);
        cut(g, 2, 2, w - 4, h - 5, 0xFF151822);
        rect(g, 4, 2, w - 8, 1, 0xFF777F94);
        rect(g, 4, h - 4, w - 8, 1, BLACK);
        g.fillGradient(5, 5, w - 5, 27, 0xFF2C303F, 0xFF1B1E28);
        rect(g, 6, 27, w - 12, 1, INK);
        rect(g, 8, 27, 33, 1, accent);
        for (int i = 0; i < 3; i++) rect(g, 44 + i * 4, 27, 2, 1, accent);
        for (int x : new int[]{3,w - 6}) {
            for (int y : new int[]{4,h - 8}) {
                rect(g, x, y, 3, 3, INK);
                rect(g, x + 1, y, 1, 2, DIM);
            }
            rect(g, x, 36, 2, 14, INK);
            rect(g, x, 38, 1, 10, accent);
        }
        g.renderItem(icon, 10, 8);
        label(g, title, 31, 12, TEXT, 125);
        panel(g);
        g.pose().popPose();
    }

    abstract void panel(GuiGraphics g);

    @Override
    protected final void renderLabels(GuiGraphics g, int mx, int my) {}

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        renderTooltip(g, mx, my);
    }
}
