package com.flytech;

import com.flytech.block.ChunkDestroyerBlock;
import com.flytech.block.FleetBlock;
import com.flytech.blockentity.FleetMachine;
import com.flytech.logic.Fleet;
import com.flytech.item.FleetTool;
import com.flytech.net.FleetPacket;
import com.flytech.block.FlyControllerBlock;
import com.flytech.block.MeFlyerBlock;
import com.flytech.block.PowerFlyerBlock;
import com.flytech.block.StatusControllerBlock;
import com.flytech.blockentity.ChunkDestroyerBlockEntity;
import com.flytech.blockentity.MeFlyerBlockEntity;
import com.flytech.blockentity.PowerFlyerBlockEntity;
import com.flytech.blockentity.StatusControllerBlockEntity;
import com.flytech.item.FlightCardItem;
import com.flytech.item.FrameSelectorItem;
import com.flytech.logic.FlyerRegistry;
import com.flytech.logic.FlyTechSelfTest;
import com.flytech.logic.FlyerTier;
import com.flytech.logic.ShieldProtection;
import com.flytech.menu.FlyerMenu;
import com.flytech.menu.DestroyerMenu;
import com.flytech.menu.StatusControllerMenu;
import com.flytech.net.StatusShiftPayload;

import appeng.api.AECapabilities;
import appeng.blockentity.ClientTickingBlockEntity;
import appeng.blockentity.ServerTickingBlockEntity;
import appeng.blockentity.networking.ControllerBlockEntity;

import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.common.NeoForge;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 飞天科技：AE2 附属。
 *
 * <p>核心机制见 {@link FlyerRegistry}：ME 飞行器把 ME 控制器"带飞"，被带飞控制器在服务端被
 * 虚拟连线和飞行器下的控制器接入同一张 AE 网格，频道由 AE2 自己按控制器面累加（每台 6×32）。</p>
 */
@Mod(FlyTech.MOD_ID)
public class FlyTech {

    public static final String MOD_ID = "flytech";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MOD_ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MOD_ID);
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, MOD_ID);
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);

    public static final DeferredBlock<FlyControllerBlock> FLY_CONTROLLER =
            BLOCKS.register("fly_controller", () -> new FlyControllerBlock());
    public static final DeferredBlock<MeFlyerBlock> ME_FLYER =
            BLOCKS.register("me_flyer", () -> new MeFlyerBlock());
    public static final DeferredBlock<PowerFlyerBlock> POWER_FLYER =
            BLOCKS.register("power_flyer", () -> new PowerFlyerBlock());
    public static final DeferredBlock<StatusControllerBlock> STATUS_CONTROLLER =
            BLOCKS.register("status_controller", () -> new StatusControllerBlock());
    public static final DeferredBlock<ChunkDestroyerBlock> CHUNK_DESTROYER =
            BLOCKS.register("chunk_destroyer", () -> new ChunkDestroyerBlock());

    public static final DeferredItem<BlockItem> FLY_CONTROLLER_ITEM = ITEMS.registerSimpleBlockItem(FLY_CONTROLLER);
    public static final DeferredItem<BlockItem> ME_FLYER_ITEM = ITEMS.registerSimpleBlockItem(ME_FLYER);
    public static final DeferredItem<BlockItem> POWER_FLYER_ITEM = ITEMS.registerSimpleBlockItem(POWER_FLYER);
    public static final DeferredItem<BlockItem> STATUS_CONTROLLER_ITEM = ITEMS.registerSimpleBlockItem(STATUS_CONTROLLER);
    public static final DeferredItem<BlockItem> CHUNK_DESTROYER_ITEM = ITEMS.registerSimpleBlockItem(CHUNK_DESTROYER);

    private static final net.neoforged.neoforge.registries.DeferredRegister<net.minecraft.world.entity.EntityType<?>> ENTITIES =
            net.neoforged.neoforge.registries.DeferredRegister.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, MOD_ID);
    public static final DeferredHolder<net.minecraft.world.entity.EntityType<?>, net.minecraft.world.entity.EntityType<com.flytech.logic.Scout>> SCOUT =
            ENTITIES.register("scout", () -> net.minecraft.world.entity.EntityType.Builder.<com.flytech.logic.Scout>of(
                    com.flytech.logic.Scout::new, net.minecraft.world.entity.MobCategory.MISC).sized(.6f,.4f)
                    .noSave().fireImmune().clientTrackingRange(8).updateInterval(1).build("flytech:scout"));

    public static final DeferredHolder<net.minecraft.world.entity.EntityType<?>, net.minecraft.world.entity.EntityType<com.flytech.logic.Flagship>> FLAGSHIP =
            ENTITIES.register("flagship", () -> net.minecraft.world.entity.EntityType.Builder.<com.flytech.logic.Flagship>of(
                    com.flytech.logic.Flagship::new, net.minecraft.world.entity.MobCategory.MISC)
                    .sized(11f,3.2f).fireImmune().clientTrackingRange(32).updateInterval(1).build("flytech:flagship"));
    public static final DeferredHolder<net.minecraft.world.entity.EntityType<?>, net.minecraft.world.entity.EntityType<com.flytech.logic.Interceptor>> INTERCEPTOR =
            ENTITIES.register("interceptor", () -> net.minecraft.world.entity.EntityType.Builder.<com.flytech.logic.Interceptor>of(
                    com.flytech.logic.Interceptor::new, net.minecraft.world.entity.MobCategory.MISC)
                    .sized(3f,2.4f).noSave().fireImmune().clientTrackingRange(16).updateInterval(1).build("flytech:interceptor"));
    public static final DeferredItem<com.flytech.item.NavMarker> NAV_MARKER = ITEMS.register("nav_marker", com.flytech.item.NavMarker::new);

    public static final java.util.Map<String, DeferredBlock<FleetBlock>> MODULES = new java.util.LinkedHashMap<>();
    public static final java.util.Map<String, DeferredItem<FleetTool>> CHIPS = new java.util.LinkedHashMap<>();
    public static final DeferredItem<FleetTool> REMOTE = ITEMS.register("remote", () -> new FleetTool(""));
    public static final DeferredBlock<com.flytech.block.FieldBlock> FIELD = BLOCKS.register("energy_floor", com.flytech.block.FieldBlock::new);
    public static final java.util.Map<String, DeferredItem<Item>> INDUSTRY = new java.util.LinkedHashMap<>();
    static {
        for (String id : "pure_starglass superconducting_starglass quantum_starglass void_starglass eternal_starglass stellar_starglass singularity_starglass genesis_starglass industrial_singularity quantum_armor void_pack genesis_wand matter_gun crystal_wings quantum_porter omni_tool".split(" "))
            INDUSTRY.put(id, ITEMS.register(id, () -> com.flytech.logic.Equipment.create(id)));
        for (String id : "area_import area_export area_power area_pattern area_tick area_repair area_builder area_demolisher area_farm area_balance crystal_garden crystal_refinery reconstructor singularity_press resonator industry_hub quantum_matrix fusion_reactor void_rift space_elevator artificial_sun dimension_core dyson_sphere quantum_copier universal_factory black_hole infinite_core star_dock terraformer star_gate ship_mine ship_replicator ship_collector ship_production ship_transport ship_satellite ship_hangar flying_storage_bus logistics builder harvester spatial quantum weather wireless graphite_cable graphite_terminal graphite_storage hangar mothership projector portal wireless_interface fabricator stock_keeper recycler".split(" ")) {
            var block = BLOCKS.register(id, () -> new FleetBlock(id));
            MODULES.put(id, block);
            ITEMS.registerSimpleBlockItem(block);
        }
        for (String id : "speed efficiency range wireless filter dimension loader silk fortune repair redstone".split(" "))
            CHIPS.put(id, ITEMS.register("chip_" + id, () -> new FleetTool(id)));
    }
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FleetMachine>> MODULE_BE =
            BLOCK_ENTITIES.register("module", () -> BlockEntityType.Builder.of(FleetMachine::new,
                    MODULES.values().stream().map(h -> h.get()).toArray(Block[]::new)).build(null));

    public static final DeferredItem<Item> FLIGHT_FRAME = ITEMS.registerSimpleItem("flight_frame");
    /** 框选器：两个点选出一个方，飞行器 GUI 里一键在四角搭好。 */
    public static final DeferredItem<FrameSelectorItem> FRAME_SELECTOR =
            ITEMS.register("frame_selector", () -> new FrameSelectorItem(new Item.Properties()));
    public static final DeferredItem<FlightCardItem> CARD_II = ITEMS.register("flight_card_ii", () -> new FlightCardItem(FlyerTier.II));
    public static final DeferredItem<FlightCardItem> CARD_III = ITEMS.register("flight_card_iii", () -> new FlightCardItem(FlyerTier.III));
    public static final DeferredItem<FlightCardItem> CARD_IV = ITEMS.register("flight_card_iv", () -> new FlightCardItem(FlyerTier.IV));
    public static final DeferredItem<FlightCardItem> CARD_V = ITEMS.register("flight_card_v", () -> new FlightCardItem(FlyerTier.V));
    public static final DeferredItem<FlightCardItem> CARD_VI = ITEMS.register("flight_card_vi", () -> new FlightCardItem(FlyerTier.VI));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MeFlyerBlockEntity>> ME_FLYER_BE =
            BLOCK_ENTITIES.register("me_flyer", () -> BlockEntityType.Builder
                    .of(MeFlyerBlockEntity::new, ME_FLYER.get()).build(null));

    /**
     * 飞行控制器的方块实体：必须就是 AE2 的 {@link ControllerBlockEntity}（AE2 的网格机器表按精确类
     * Key，子类不会被当作控制器），所以这里用"注册时回调绑定"的方式给它接上我们自己的方块与类型。
     */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ControllerBlockEntity>> FLY_CONTROLLER_BE =
            BLOCK_ENTITIES.register("fly_controller", () -> {
                AtomicReference<BlockEntityType<ControllerBlockEntity>> self = new AtomicReference<>();
                BlockEntityType<ControllerBlockEntity> type = BlockEntityType.Builder
                        .of((pos, state) -> new ControllerBlockEntity(self.get(), pos, state),
                                FLY_CONTROLLER.get())
                        .build(null);
                self.set(type);
                FLY_CONTROLLER.get().setBlockEntity(ControllerBlockEntity.class, type,
                        (level, pos, state, be) -> {
                            if (be instanceof ServerTickingBlockEntity ticking) {
                                ticking.serverTick();
                            }
                        },
                        (level, pos, state, be) -> {
                            if (be instanceof ClientTickingBlockEntity ticking) {
                                ticking.clientTick();
                            }
                        });
                return type;
            });

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PowerFlyerBlockEntity>> POWER_FLYER_BE =
            BLOCK_ENTITIES.register("power_flyer", () -> BlockEntityType.Builder
                    .of(PowerFlyerBlockEntity::new, POWER_FLYER.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<StatusControllerBlockEntity>> STATUS_CONTROLLER_BE =
            BLOCK_ENTITIES.register("status_controller", () -> BlockEntityType.Builder
                    .of(StatusControllerBlockEntity::new, STATUS_CONTROLLER.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ChunkDestroyerBlockEntity>> CHUNK_DESTROYER_BE =
            BLOCK_ENTITIES.register("chunk_destroyer", () -> BlockEntityType.Builder
                    .of(ChunkDestroyerBlockEntity::new, CHUNK_DESTROYER.get()).build(null));

    public static final DeferredHolder<MenuType<?>, MenuType<DestroyerMenu>> DESTROYER_MENU =
            MENUS.register("chunk_destroyer", () -> IMenuTypeExtension.create(DestroyerMenu::fromNetwork));

    public static final DeferredHolder<MenuType<?>, MenuType<StatusControllerMenu>> STATUS_MENU =
            MENUS.register("status_controller", () -> IMenuTypeExtension.create(StatusControllerMenu::fromNetwork));
    /** ME 飞行器的搭建台 GUI（框选尺寸 + 一键搭建）。 */
    public static final DeferredHolder<MenuType<?>, MenuType<FlyerMenu>> FLYER_MENU =
            MENUS.register("me_flyer", () -> IMenuTypeExtension.create(FlyerMenu::fromNetwork));

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.flytech"))
                    .icon(() -> new ItemStack(ME_FLYER_ITEM.get()))
                    .displayItems((params, output) -> {
                        output.accept(FLY_CONTROLLER_ITEM.get());
                        output.accept(ME_FLYER_ITEM.get());
                        output.accept(POWER_FLYER_ITEM.get());
                        output.accept(STATUS_CONTROLLER_ITEM.get());
                        output.accept(CHUNK_DESTROYER_ITEM.get());
                        output.accept(FRAME_SELECTOR.get());
                        output.accept(FLIGHT_FRAME.get());
                        output.accept(CARD_II.get());
                        output.accept(CARD_III.get());
                        output.accept(CARD_IV.get());
                        output.accept(CARD_V.get());
                        output.accept(CARD_VI.get());
                        output.accept(REMOTE.get());
                        output.accept(NAV_MARKER.get());
                        com.flytech.block.StarGlass.display(output);
                        MODULES.values().forEach(b -> output.accept(b.get()));
                        INDUSTRY.values().forEach(i -> output.accept(i.get()));
                        CHIPS.values().forEach(c -> output.accept(c.get()));
                    })
                    .build());

    public FlyTech(IEventBus modBus, ModContainer container) {
        com.flytech.block.StarGlass.register(modBus);
        ENTITIES.register(modBus);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(com.flytech.logic.Defence::explosion);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(com.flytech.logic.Defence::projectile);
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        MENUS.register(modBus);
        TABS.register(modBus);
        container.registerConfig(ModConfig.Type.COMMON, FlyTechConfig.SPEC);
        NeoForge.EVENT_BUS.addListener(com.flytech.logic.Cards::use);
        NeoForge.EVENT_BUS.addListener(com.flytech.logic.Equipment::tick);
        modBus.addListener(this::registerCapabilities);
        modBus.addListener(FlyTech::registerPayloads);
        modBus.addListener((net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent e) -> e.register(Fleet.TICKETS));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof net.minecraft.server.level.ServerPlayer p) Fleet.logout(p);
        });
        NeoForge.EVENT_BUS.addListener(FlyerRegistry::onServerTick);
        NeoForge.EVENT_BUS.addListener(FlyTechSelfTest::onServerTick);
        NeoForge.EVENT_BUS.addListener(ShieldProtection::onPositionCheck);
        NeoForge.EVENT_BUS.addListener(com.flytech.logic.FlyTechCommand::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(this::onServerStopping);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) ->
                com.flytech.logic.FlyerSelection.clear(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent e) -> {
            com.flytech.logic.FlyerSelection.clear(e.getEntity());
            if (e.getEntity() instanceof net.minecraft.server.level.ServerPlayer p) Fleet.resetPlayer(p);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerRespawnEvent e) -> {
            if (e.getEntity() instanceof net.minecraft.server.level.ServerPlayer p) Fleet.resetPlayer(p);
        });
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("2");
        registrar.playToServer(FleetPacket.Request.TYPE, FleetPacket.Request.CODEC, FleetPacket.Request::handle);
        registrar.playToClient(FleetPacket.TYPE, FleetPacket.CODEC, FleetPacket::handle);
        registrar.playToServer(StatusShiftPayload.TYPE, StatusShiftPayload.STREAM_CODEC, StatusShiftPayload::handle);
        registrar.playToServer(com.flytech.net.FrameHeightPayload.TYPE, com.flytech.net.FrameHeightPayload.STREAM_CODEC,
                com.flytech.net.FrameHeightPayload::handle);
        registrar.playToServer(com.flytech.net.FrameHeightDeltaPayload.TYPE,
                com.flytech.net.FrameHeightDeltaPayload.STREAM_CODEC,
                com.flytech.net.FrameHeightDeltaPayload::handle);
        registrar.playToClient(com.flytech.net.SelectionSyncPayload.TYPE,
                com.flytech.net.SelectionSyncPayload.STREAM_CODEC,
                com.flytech.net.SelectionSyncPayload::handle);
        registrar.playToClient(com.flytech.net.DestroyerPreviewPayload.TYPE,
                com.flytech.net.DestroyerPreviewPayload.STREAM_CODEC,
                com.flytech.net.DestroyerPreviewPayload::handle);
    }

    private void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(AECapabilities.IN_WORLD_GRID_NODE_HOST,
                FLY_CONTROLLER_BE.get(), (be, side) -> be);
        event.registerBlockEntity(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK,
                MODULE_BE.get(), (m, side) -> m.plant);
        event.registerBlockEntity(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK,
                MODULE_BE.get(), (m, side) -> m.plant);
        event.registerBlockEntity(AECapabilities.IN_WORLD_GRID_NODE_HOST, MODULE_BE.get(), (be, side) -> be);
        event.registerBlockEntity(AECapabilities.IN_WORLD_GRID_NODE_HOST,
                POWER_FLYER_BE.get(), (be, side) -> be);
        event.registerBlockEntity(AECapabilities.IN_WORLD_GRID_NODE_HOST,
                STATUS_CONTROLLER_BE.get(), (be, side) -> be);
        event.registerBlockEntity(AECapabilities.IN_WORLD_GRID_NODE_HOST,
                CHUNK_DESTROYER_BE.get(), (be, side) -> be);
    }

    private void onServerStopping(ServerStoppingEvent event) {
        Fleet.stop(event.getServer());
        FlyTechSelfTest.reset();
        FlyerRegistry.onServerStopping();
        com.flytech.logic.FlyerSelection.clearAll();
    }

}
