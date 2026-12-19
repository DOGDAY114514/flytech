package com.flytech.client;

import com.flytech.item.FlightCardItem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.List;

import static com.flytech.client.TerminalScreen.*;

/** A read-only NeoForge GUI layer. Screen.onClose returns to the exact inventory underneath. */
final class GuideReferenceScreen extends Screen {
    private final ItemStack stack;
    private final GuideDiagram diagram;
    private final Component purpose, use, tip;
    private final boolean warning;
    private int left, top, w, h, helpY, lineHeight;
    private List<FormattedCharSequence> instructions, notes;

    GuideReferenceScreen(ItemStack stack) {
        super(stack.getHoverName());
        this.stack = stack;
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        diagram = new GuideDiagram(id, stack.getItem() instanceof FlightCardItem upgrade ? upgrade.tier.perRow : 0);
        warning = id.equals("chunk_destroyer") || id.equals("me_flyer");
        if (stack.getItem() instanceof FlightCardItem card) {
            purpose = tr("flight_card.purpose", card.tier.perRow);
            use = tr("flight_card.use", card.tier.name());
            tip = tr("flight_card.tip");
        } else {
            purpose = tr(id + ".purpose");
            use = tr(id + ".use");
            tip = id.startsWith("chip_") ? tr(id + ".tip").copy().append("\n").append(tr("eject")) : tr(id + ".tip");
        }
    }

    static Component tr(String key, Object... args) {
        return Component.translatable("guide.flytech." + key, args);
    }

    @Override
    protected void init() {
        w = Math.min(374, width - 12);
        int textWidth = w - 68;
        instructions = font.split(use, textWidth);
        notes = font.split(tip, textWidth);
        int lines = instructions.size() + notes.size();
        lineHeight = Math.clamp((height - 182) / Math.max(1, lines), 9, 12);
        helpY = 159 + instructions.size() * lineHeight;
        h = helpY + 17 + notes.size() * lineHeight;
        left = (width - w) / 2;
        top = (height - h) / 2;
    }

    @Override public boolean isPauseScreen() { return false; }

    private boolean overBack(double x, double y) {
        return x >= left+w-74 && x < left+w-10 && y >= top+8 && y < top+28;
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && overBack(x, y)) {
            onClose();
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (minecraft.options.keyInventory.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        g.fill(0, 0, width, height, 0xCB03040A);
        g.pose().pushPose();
        g.pose().translate(left, top, 0);
        cut(g, -2, -2, w+4, h+5, INK);
        cut(g, 0, 0, w, h, 0xFF47485B);
        cut(g, 1, 1, w-2, h-2, BLACK);
        g.fillGradient(3, 3, w-3, 43, 0xFF211C32, BLACK);
        rect(g, 12, 0, 44, 2, FLUIX);
        rect(g, 58, 0, 8, 2, FLUIX);
        inset(g, 10, 8, 31, 31);
        GuideDiagram.icon(g, stack, 26, 23, 26);
        fitted(g, title, 48, 11, w-192, TEXT, 1.25f);
        fitted(g, purpose, 48, 28, w-60, MUTED, 1);
        var badge = tr("guide");
        g.drawString(font, badge, w-84-font.width(badge), 13, FLUIX, false);
        boolean hover = overBack(mx, my);
        cut(g, w-74, 8, 64, 18, hover ? ICE : LINE);
        cut(g, w-73, 9, 62, 16, hover ? 0xFF1B3640 : 0xFF151823);
        g.drawCenteredString(font, tr("back"), w-42, 13, hover ? ICE : TEXT);

        g.pose().pushPose();
        g.pose().translate(10, 45, 0);
        diagram.draw(g, font, w-20);
        g.pose().popPose();

        section(g, tr("use"), instructions, 149, ICE);
        rect(g, 13, helpY-7, w-26, 1, LINE);
        section(g, tr(warning ? "warning" : "tip"), notes, helpY+2, warning ? AMBER : FLUIX);
        g.pose().popPose();
    }

    private void section(GuiGraphics g, Component label, List<FormattedCharSequence> lines, int y, int color) {
        rect(g, 13, y, 2, 9, color);
        fitted(g, label, 20, y, 29, color, 1);
        for (var line : lines) {
            g.drawString(font, line, 54, y, TEXT, false);
            y += lineHeight;
        }
    }

    private void fitted(GuiGraphics g, Component text, int x, int y, int maxWidth, int color, float maxScale) {
        float scale = Math.min(maxScale, maxWidth / (float) Math.max(1, font.width(text)));
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, text, 0, 0, color, false);
        g.pose().popPose();
    }
}
