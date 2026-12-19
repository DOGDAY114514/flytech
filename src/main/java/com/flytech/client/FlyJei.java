package com.flytech.client;

import com.flytech.FlyTech;
import mezz.jei.api.*;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

@JeiPlugin
public final class FlyJei implements IModPlugin {
    @Override public ResourceLocation getPluginUid() { return ResourceLocation.parse("flytech:guides"); }
    @Override public void onRuntimeAvailable(IJeiRuntime runtime) {
        UsageTooltip.recipeHover=()->runtime.getGuiRuntime().getRecipesGui().getIngredientUnderMouse(VanillaTypes.ITEM_STACK)
                .orElseGet(()->runtime.getGuiRuntime().getIngredientListOverlay().getIngredientUnderMouse(VanillaTypes.ITEM_STACK));
    }
    @Override public void onRuntimeUnavailable() { UsageTooltip.recipeHover=()->ItemStack.EMPTY; }
    @Override public void registerRecipes(IRecipeRegistration registration) {
        BuiltInRegistries.ITEM.entrySet().forEach(e->{
            var id=e.getKey().location();
            if (!id.getNamespace().equals(FlyTech.MOD_ID)) return;
            var key=id.getPath().startsWith("flight_card_")?"flight_card":id.getPath();
            var use="guide.flytech."+key+".use";
            var info=key.equals("flight_card") ? Component.translatable(use,id.getPath().substring(12).toUpperCase(java.util.Locale.ROOT))
                    : Component.translatable(use);
            registration.addIngredientInfo(e.getValue(),info,
                    Component.translatable("guide.flytech.hold",UsageTooltip.GUIDE.getTranslatedKeyMessage()));
        });
    }
}
