package com.flytech.client;

import com.flytech.FlyTech;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

/** 客户端接线：状态控制器 GUI + 悬浮飞行器渲染。 */
@EventBusSubscriber(modid = FlyTech.MOD_ID, value = Dist.CLIENT)
public final class FlyTechClient {

    private FlyTechClient() {
    }

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(UsageTooltip.GUIDE);
        event.register(FlightInput.PANEL);
        event.register(FlightInput.EXIT);
        event.register(FlightInput.SORTIE);
        event.register(FlightInput.FASTER);
        event.register(FlightInput.SLOWER);
        event.register(FlightInput.COAST);
    }

    @SubscribeEvent
    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(FlyTech.DESTROYER_MENU.get(), DestroyerScreen::new);
        event.register(FlyTech.STATUS_MENU.get(), StatusControllerScreen::new);
        event.register(FlyTech.FLYER_MENU.get(), FlyerScreen::new);
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(com.flytech.block.StarGlass.LENS.get(),ctx -> new IndustryEffects.StarLens());
        event.registerBlockEntityRenderer(FlyTech.FLY_CONTROLLER_BE.get(),ctx -> FlightEffects::controller);
        event.registerEntityRenderer(FlyTech.INTERCEPTOR.get(),FlagshipRenderer.Aircraft::new);
        event.registerEntityRenderer(FlyTech.FLAGSHIP.get(),FlagshipRenderer::new);
        event.registerEntityRenderer(FlyTech.SCOUT.get(), ScoutRenderer::new);
        event.registerBlockEntityRenderer(FlyTech.MODULE_BE.get(),
                ctx -> new HoverFlyerRenderer<>(ctx, 0x96ECFF, false));
        event.registerBlockEntityRenderer(FlyTech.STATUS_CONTROLLER_BE.get(), ctx -> new Projection());
        event.registerBlockEntityRenderer(FlyTech.ME_FLYER_BE.get(),
                context -> new HoverFlyerRenderer<>(context, 0xD2ADFF, true));
        event.registerBlockEntityRenderer(FlyTech.POWER_FLYER_BE.get(),
                context -> new HoverFlyerRenderer<>(context, 0xFFD575, false));
    }
}
