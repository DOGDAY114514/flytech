package com.flytech.client;

import com.flytech.FlyTech;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.datafixers.util.Either;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

/** Only change the visible tooltip. Inventory search indexes keep their original text. */
@EventBusSubscriber(modid = FlyTech.MOD_ID, value = Dist.CLIENT)
public final class UsageTooltip {
    static final KeyMapping GUIDE = new KeyMapping("key.flytech.guide", KeyConflictContext.GUI,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, "itemGroup.flytech");
    private static final int HOLD_MS = 350;
    private static final int VIOLET = 0xC49AFF, CYAN = 0x69DFEF, MUTED = 0x9DAABE;
    private static Screen heldIn;
    private static long started;
    private static ItemStack target = ItemStack.EMPTY;

    static java.util.function.Supplier<ItemStack> recipeHover = () -> ItemStack.EMPTY;
    private UsageTooltip() {}

    private static ItemStack hovered(Screen screen) {
        if (screen instanceof AbstractContainerScreen<?> container && container.getMenu().getCarried().isEmpty()) {
            var slot = container.getSlotUnderMouse();
            if (slot != null && slot.hasItem() && BuiltInRegistries.ITEM.getKey(slot.getItem().getItem())
                    .getNamespace().equals(FlyTech.MOD_ID)) return slot.getItem();
        }
        if (screen!=null && !(screen instanceof GuideScreen) && !(screen instanceof GuideReferenceScreen)) {
            var stack=recipeHover.get();
            if (stack!=null && !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals(FlyTech.MOD_ID))
                return stack;
        }
        return ItemStack.EMPTY;
    }

    private static boolean begin(Screen screen, InputConstants.Key key) {
        if (!GUIDE.isActiveAndMatches(key)) return false;
        if (heldIn == screen) return true; // Keyboard auto-repeat must not restart the timer.
        var stack = hovered(screen);
        if (stack.isEmpty()) return false;
        target = stack.copyWithCount(1);
        heldIn = screen;
        started = Util.getMillis();
        return true;
    }

    @SubscribeEvent
    public static void keyDown(ScreenEvent.KeyPressed.Pre event) {
        if (begin(event.getScreen(), InputConstants.getKey(event.getKeyCode(), event.getScanCode())))
            event.setCanceled(true);
    }

    @SubscribeEvent
    public static void keyUp(ScreenEvent.KeyReleased.Pre event) {
        if (GUIDE.matches(event.getKeyCode(), event.getScanCode())) heldIn = null;
    }

    @SubscribeEvent
    public static void mouseDown(ScreenEvent.MouseButtonPressed.Pre event) {
        if (begin(event.getScreen(), InputConstants.Type.MOUSE.getOrCreate(event.getButton())))
            event.setCanceled(true);
    }

    @SubscribeEvent
    public static void mouseUp(ScreenEvent.MouseButtonReleased.Pre event) {
        if (GUIDE.matchesMouse(event.getButton())) heldIn = null;
    }

    @SubscribeEvent
    public static void typed(ScreenEvent.CharacterTyped.Pre event) {
        // GLFW also sends a separate character event to creative inventory search.
        if (heldIn == event.getScreen() && GUIDE.getKey().getType() == InputConstants.Type.KEYSYM
                && Character.toUpperCase(event.getCodePoint()) == GUIDE.getKey().getValue())
            event.setCanceled(true);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (heldIn == null) return;
        var mc = Minecraft.getInstance();
        if (mc.screen != heldIn || !mc.isWindowActive() || !ItemStack.isSameItemSameComponents(target, hovered(heldIn))) {
            heldIn = null;
        } else if (Util.getMillis() - started >= HOLD_MS) {
            heldIn = null;
            // Keep the actual menu open, including its slots and search state, below the guide.
            if (mc.screen instanceof AbstractContainerScreen<?>) mc.pushGuiLayer(new GuideScreen(target));
            // A recipe screen left rendering under a layer can outlive JEI during shutdown.
            else mc.setScreen(new GuideScreen(target,mc.screen));
        }
    }

    @SubscribeEvent
    public static void close(ScreenEvent.Closing event) {
        if (heldIn == event.getScreen()) heldIn = null;
    }

    @SubscribeEvent
    public static void gather(RenderTooltipEvent.GatherComponents event) {
        var screen = Minecraft.getInstance().screen;
        var stack = event.getItemStack();
        if (stack.isEmpty() || GUIDE.isUnbound() || !ItemStack.isSameItemSameComponents(stack, hovered(screen))) return;
        var lines = event.getTooltipElements();
        long elapsed = screen == heldIn ? Util.getMillis() - started : -1;
        var key = Component.literal("[").append(GUIDE.getTranslatedKeyMessage()).append("]").withColor(VIOLET);
        var hint = Component.translatable("guide.flytech.hold", key).withColor(MUTED);
        if (elapsed >= 0) {
            int filled = (int) Math.min(6, elapsed * 6 / HOLD_MS);
            hint.append(Component.literal("  " + "|".repeat(filled)).withColor(CYAN))
                    .append(Component.literal("|".repeat(6 - filled)).withColor(0x48566B));
        }
        lines.add(Either.left(hint));
    }
}
