package com.flytech.logic;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.pathing.ControllerState;
import appeng.api.stacks.AEItemKey;
import appeng.blockentity.networking.ControllerBlockEntity;
import com.flytech.FlyTech;
import com.flytech.blockentity.ChunkDestroyerBlockEntity;
import com.flytech.blockentity.MeFlyerBlockEntity;
import com.flytech.blockentity.PowerFlyerBlockEntity;
import com.flytech.blockentity.StatusControllerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 开发期自测：当 run/ 目录下存在 selftest.flag 时，在服务器跑满 100 tick 后搭一个三层场景，验证：
 *
 * <ol>
 *   <li>同一 Y、不限水平距离的飞行器连成一层（层 C 的两台相隔 100 格）</li>
 *   <li>层内平面范围（水平凸包）里、任意高度的控制器都被带飞并并网</li>
 *   <li>不同 Y 是两个层（不同控制器组），互不并网</li>
 *   <li>同一 XZ 上下都有层时，控制器归高度上最近的那一层</li>
 *   <li>层外控制器不会被误抓；合并后的控制器状态是 CONTROLLER_ONLINE</li>
 *   <li>状态控制器按 Y 绑层（显示维度/层高度），并能通过 shiftLayer 整体升降这一层</li>
 * </ol>
 *
 * 发布前删掉 flag 即可完全关闭。
 */
public final class FlyTechSelfTest {

    private static int ticks;
    private static int phase;
    private static boolean pass1;
    private static boolean shifted;
    private static boolean pass2;
    private static boolean movedAgain;
    private static boolean pass3;
    private static boolean pass4;
    private static boolean pass5;
    private static boolean pass6;
    private static boolean downShift;
    private static boolean manual;
    private static boolean powered;
    private static boolean longFlight;
    private static final BlockPos RECEIVER = new BlockPos(6, 157, 6);
    private static final BlockPos POWER = new BlockPos(0, 157, 0);
    private static boolean active;
    private static boolean automated;

    public static void reset() {
        active = false;
        manual = false;
        automated = false;
        ticks = 0;
        phase = 0;
    }

    private FlyTechSelfTest() {
    }

    /** 层 A（y=100）、层 B（y=160）：四角平面，XZ 完全重叠，用来测"不同高度=不同控制器组"。 */
    private static final int[][] CORNERS_XZ = { { 0, 0 }, { 10, 0 }, { 10, 10 }, { 0, 10 } };
    private static final int LAYER_A_Y = 100;
    private static final int LAYER_B_Y = 160;
    private static final int LAYER_C_Y = 40;
    /** 层 C（y=40）：两台飞行器相隔 100 格，测"同一高度不限距离"。 */
    private static final BlockPos C1 = new BlockPos(0, LAYER_C_Y, 0);
    private static final BlockPos C2 = new BlockPos(100, LAYER_C_Y, 0);

    /** 平面内低处（离 A 40 格）。 */
    private static final BlockPos INSIDE_LOW = new BlockPos(5, 60, 5);
    /** 平面内高处（离 A 20 格）。 */
    private static final BlockPos INSIDE_HIGH = new BlockPos(5, 120, 5);
    /** 夹在 A/B 之间（离 B 20 格、离 A 40 格），应归 B。 */
    private static final BlockPos BETWEEN_LAYERS = new BlockPos(5, 140, 5);
    /** 平面外。 */
    private static final BlockPos OUTSIDE = new BlockPos(20, 100, 5);
    /** 层 C 的连线下方（离 C 10 格），应归 C。 */
    private static final BlockPos ON_LINE_C = new BlockPos(50, 30, 0);
    /** 状态控制器：放在层 A 的高度上，应绑定 A 层并显示 overworld。 */
    private static final BlockPos STATUS_POS = new BlockPos(5, LAYER_A_Y, 5);
    /** 破坏器：单独测试「预览 → 确认」与保护跳过（下方放基岩 + 石头）。 */
    private static final BlockPos DESTROYER_POS = new BlockPos(0, 80, 0);

    /** 调试命令 /flytech selftest 用：在下一个 tick 开始跑一遍自测。 */
    public static void requestRun(MinecraftServer server) {
        manual = true;
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (!active) {
            if (!manual && (ticks != 0 || !Files.exists(Path.of("selftest.flag")))) return;
            automated = !manual;
            active = true;
            manual = false;
            ticks = 0;
            phase = 0;
            pass1 = false;
            pass2 = false;
            pass3 = false;
            pass4 = false;
            pass5 = false;
            pass6 = false;
            powered = !automated;
            longFlight = !automated;
            downShift = false;
            shifted = false;
            movedAgain = false;
        }
        if (++ticks < 100) {
            return;
        }
        if (ticks == 100) {
            place(event.getServer());
            return;
        }
        if (ticks == 260) {
            try {
                pass1 = run(event.getServer());
                if (pass1) {
                    shifted = FlyerRegistry.shiftLayer(event.getServer().overworld(), LAYER_A_Y, 16);
                }
                FlyTech.LOGGER.info("[flytech-selftest] shiftLayer(+16) -> {} (now expect layer A at y={})",
                        shifted, LAYER_A_Y + 16);
            } catch (Throwable t) {
                FlyTech.LOGGER.error("[flytech-selftest] phase 1 crashed", t);
            }
            phase = 2;
            return;
        }
        if (ticks == 330 && automated) {
            var level = event.getServer().overworld();
            var destroyer = (ChunkDestroyerBlockEntity) level.getBlockEntity(DESTROYER_POS);
            boolean mined = destroyer != null && destroyer.getMined() == 1
                    && level.getBlockState(DESTROYER_POS.below(2)).isAir()
                    && level.getBlockState(DESTROYER_POS.below()).is(Blocks.BEDROCK)
                    && level.getBlockState(DESTROYER_POS.below().east()).is(Blocks.CHEST)
                    && destroyer.storage().view().getLong(AEItemKey.of(Blocks.STONE.asItem())) == 6;
            var pf = (PowerFlyerBlockEntity) level.getBlockEntity(POWER);
            boolean relay = pf != null && pf.getLastTransfer() > 0 && pf.getLastTransfer() <= 400
                    && pf.getLastTargets() == 1;
            long extracted = destroyer == null ? 0 : destroyer.gridNode().getGrid().getStorageService()
                    .getInventory().extract(AEItemKey.of(Blocks.STONE.asItem()), 6,
                            appeng.api.config.Actionable.MODULATE, appeng.api.networking.security.IActionSource.empty());
            FlyTech.LOGGER.info("[flytech-selftest] extractedThroughGrid={} (expect 6)", extracted);
            powered = mined && relay && extracted == 6;
            FlyTech.LOGGER.info("[flytech-selftest] poweredMining={} online={} cursor={} sent={} targets={} relay={}",
                    mined, destroyer != null && destroyer.isOnline(), destroyer == null ? -1 : destroyer.getCursor(),
                    pf == null ? -1 : pf.getLastTransfer(), pf == null ? -1 : pf.getLastTargets(), relay);
        }
        if (ticks >= 340 && phase == 2) {
            phase = 3;
            try {
                pass2 = runPhase2(event.getServer());
                if (pass2) {
                    // 自定义步长：从 116 再升 34 格 → 150（等价于 GUI 里"目标高度 150"）
                    movedAgain = FlyerRegistry.shiftLayer(event.getServer().overworld(), LAYER_A_Y + 16, 34);
                }
                FlyTech.LOGGER.info("[flytech-selftest] shiftTo(150) -> {} (delta 34 from y={})",
                        movedAgain, LAYER_A_Y + 16);
            } catch (Throwable t) {
                FlyTech.LOGGER.error("[flytech-selftest] phase 2 crashed", t);
            }
            return;
        }
        if (ticks >= 420 && phase == 3) {
            phase = 4;
            try {
                pass3 = runPhase3(event.getServer());
                // 一键搭建 + 保护罩：直接建一个 11×11 的方，四角自动放飞行器，再检查成型与禁刷范围
                pass4 = runFrameTest(event.getServer());
            } catch (Throwable t) {
                FlyTech.LOGGER.error("[flytech-selftest] phase 3 crashed", t);
            }
            return;
        }
        if (ticks >= 500 && phase == 4) {
            phase = 5;
            try {
                pass5 = runPhase5(event.getServer());
                // 再验证向下动画：整层从 y=44 降 2 格
                downShift = pass5 && FlyerRegistry.shiftLayer(event.getServer().overworld(), 44, -2);
            } catch (Throwable t) {
                FlyTech.LOGGER.error("[flytech-selftest] phase 5 crashed", t);
            }
            return;
        }
        if (ticks >= 570 && phase == 5) {
            try {
                pass6 = runPhase6(event.getServer());
            } catch (Throwable t) {
                FlyTech.LOGGER.error("[flytech-selftest] phase 6 crashed", t);
            }
            phase = 6;
            if (automated) {
                longFlight = FlyerRegistry.shiftLayer(event.getServer().overworld(), LAYER_B_Y, 129);
                return;
            }
        }
        if (ticks == 850 && automated) {
            var level = event.getServer().overworld();
            longFlight &= level.getBlockEntity(POWER.above(129)) instanceof PowerFlyerBlockEntity
                    && level.getBlockEntity(POWER.above(132)) instanceof MeFlyerBlockEntity
                    && level.getBlockEntity(POWER.above(130)) instanceof ControllerBlockEntity
                    && level.getBlockEntity(POWER.above(131)) instanceof ControllerBlockEntity
                    && !LayerMover.isMoving(level);
            FlyTech.LOGGER.info("[flytech-selftest] shift129WithPower={}", longFlight);
            longFlight &= FlyerRegistry.shiftLayer(level, 289, 4);
            level.setBlockAndUpdate(POWER.above(134), Blocks.STONE.defaultBlockState());
        }
        if (automated && ticks==865) CarrierTest.setup(event.getServer().overworld());
        if (automated && ticks==977) longFlight &= CarrierTest.first(event.getServer().overworld());
        if (automated && ticks==1037) longFlight &= CarrierTest.second(event.getServer().overworld());
        if (automated && ticks==1067) CarrierTest.engage(event.getServer().overworld());
        if (automated && ticks==1091) longFlight &= CarrierTest.disengage(event.getServer().overworld());
        if (automated && ticks==1106 && Files.exists(Path.of("ship-api-test.flag")))
            longFlight &= CarrierTest.adapterChecks(event.getServer().overworld());
        if (automated && ticks==1107) longFlight &= CarrierTest.move(event.getServer().overworld());
        if (automated && ticks==865) FleetTest.setup(event.getServer().overworld());
        if (automated && ticks==1010) longFlight &= FleetTest.check(event.getServer().overworld());
        if (automated && ticks==1120) longFlight &= CarrierTest.crafted(event.getServer().overworld());
        if (automated && ticks==1120) longFlight &= FleetTest.cleanup(event.getServer().overworld());
        if (phase == 6 && (!automated || ticks >= 1120)) {
            if (automated && Files.exists(Path.of("ship-api-test.flag"))) {
                if (ticks<1180) return;
                longFlight &= CarrierTest.adapterRollback(event.getServer().overworld());
            }
            if (automated) {
                var level = event.getServer().overworld();
                boolean stopped = level.getBlockEntity(POWER.above(133)) instanceof MeFlyerBlockEntity
                        && level.getBlockState(POWER.above(134)).is(Blocks.STONE) && !LayerMover.isMoving(level);
                FlyTech.LOGGER.info("[flytech-selftest] stoppedBeforeNewObstacle={}", stopped);
                longFlight &= stopped;
            }
            FlyTech.LOGGER.info("[flytech-selftest] RESULT {}",
                    longFlight && powered && pass1 && shifted && pass2 && movedAgain && pass3 && pass4 && pass5 && downShift && pass6
                            ? "PASS" : "FAIL");
            // 自测完自动关服，方便脚本化反复跑
            active = false;
            FlyerRegistry.setAutoTakeoff(true);
            if (automated) event.getServer().halt(false);
        }
    }

    private static BlockPos anchorAt(int x, int y, int z) {
        return new BlockPos(x, y - 1, z);
    }

    private static void place(MinecraftServer server) {
        ServerLevel level = server.overworld();
        // 自测里已有的层不希望被"成型自动起飞"抬起来，后面单独用 shiftLayer 验证动画
        FlyerRegistry.setAutoTakeoff(false);
        Block controller = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("flytech:fly_controller"));
        Block meFlyer = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("flytech:me_flyer"));
        Block status = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("flytech:status_controller"));

        for (int[] xz : CORNERS_XZ) {
            for (int y : new int[] { LAYER_A_Y, LAYER_B_Y }) {
                BlockPos flyer = new BlockPos(xz[0], y, xz[1]);
                level.setBlock(anchorAt(xz[0], y, xz[1]), controller.defaultBlockState(), Block.UPDATE_ALL);
                level.setBlock(flyer, meFlyer.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
        for (BlockPos p : new BlockPos[] { C1, C2 }) {
            level.setBlock(p.below(), controller.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(p, meFlyer.defaultBlockState(), Block.UPDATE_ALL);
        }
        for (BlockPos p : new BlockPos[] { INSIDE_LOW, INSIDE_HIGH, BETWEEN_LAYERS, OUTSIDE, ON_LINE_C }) {
            level.setBlock(p, controller.defaultBlockState(), Block.UPDATE_ALL);
        }
        // 层 B 的 0 号飞行器下方"挂"一台控制器：只有连在飞行器下面的才算带飞，围出来的区域不算
        level.setBlock(new BlockPos(0, LAYER_B_Y - 2, 0), controller.defaultBlockState(), Block.UPDATE_ALL);
        // 再往下挂一台电源飞行器：验证它会被自动并进本层电网（否则它自己没有电可送）
        level.setBlock(new BlockPos(0, LAYER_B_Y - 3, 0), FlyTech.POWER_FLYER.get().defaultBlockState(),
                Block.UPDATE_ALL);
        level.setBlock(STATUS_POS, status.defaultBlockState(), Block.UPDATE_ALL);

        // 破坏器：下方两层放基岩（受保护）与石头（可挖），用来验证预览统计与保护跳过。
        level.setBlock(DESTROYER_POS.below(), Blocks.BEDROCK.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(DESTROYER_POS.below(2), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(DESTROYER_POS, FlyTech.CHUNK_DESTROYER.get().defaultBlockState(), Block.UPDATE_ALL);
        if (automated) {
            var source = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("ae2:creative_energy_cell"));
            var cell = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("ae2:energy_cell"));
            level.setBlockAndUpdate(DESTROYER_POS.above(), source.defaultBlockState());
            level.setBlockAndUpdate(DESTROYER_POS.below().east(), Blocks.CHEST.defaultBlockState());
            level.setBlockAndUpdate(POWER.east(), source.defaultBlockState());
            level.setBlockAndUpdate(RECEIVER, cell.defaultBlockState());
        }
        // 专用服务器没有玩家，远处区块不会 ticking（AE2 节点要靠 block entity ticking 才会创建），
        // 这里把测试用到的区块强制加载，让"100 格远"也能真正参与 tick。
        for (int[] xz : CORNERS_XZ) {
            level.setChunkForced(xz[0] >> 4, xz[1] >> 4, true);
        }
        for (BlockPos p : new BlockPos[] { C2, ON_LINE_C, OUTSIDE }) {
            level.setChunkForced(p.getX() >> 4, p.getZ() >> 4, true);
        }
        level.setChunkForced(0, 0, true);
        FlyTech.LOGGER.info("[flytech-selftest] placed layers A(y={}) B(y={}) C(y={}, 100 blocks apart)",
                LAYER_A_Y, LAYER_B_Y, LAYER_C_Y);
    }

    private static boolean run(MinecraftServer server) {
        ServerLevel level = server.overworld();
        FlyerRegistry.forceReconcile(server);

        for (BlockPos p : new BlockPos[] { ON_LINE_C, OUTSIDE }) {
            FlyTech.LOGGER.info("[flytech-selftest] probe {} state={} be={} ticking={}",
                    p, level.getBlockState(p), level.getBlockEntity(p),
                    level.getChunkSource().isPositionTicking(ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4)));
        }

        int carriedA = 0;
        int carriedB = 0;
        int carriedC = 0;
        for (int[] xz : CORNERS_XZ) {
            carriedA += carried(level, new BlockPos(xz[0], LAYER_A_Y, xz[1]));
            carriedB += carried(level, new BlockPos(xz[0], LAYER_B_Y, xz[1]));
        }
        carriedC += carried(level, C1) + carried(level, C2);

        IGridNode nodeA = gridNode(level, anchorAt(0, LAYER_A_Y, 0));
        IGridNode nodeB = gridNode(level, anchorAt(0, LAYER_B_Y, 0));
        IGridNode nodeC = gridNode(level, C1.below());
        IGridNode nLow = gridNode(level, INSIDE_LOW);
        IGridNode nHigh = gridNode(level, INSIDE_HIGH);
        IGridNode nBetween = gridNode(level, BETWEEN_LAYERS);
        IGridNode nLineC = gridNode(level, ON_LINE_C);
        IGridNode nOutside = gridNode(level, OUTSIDE);
        if (nodeA == null || nodeB == null || nodeC == null || nLow == null || nHigh == null
                || nBetween == null || nLineC == null || nOutside == null) {
            FlyTech.LOGGER.error("[flytech-selftest] FAIL: missing nodes A={} B={} C={} low={} high={} between={} lineC={} outside={}",
                    nodeA, nodeB, nodeC, nLow, nHigh, nBetween, nLineC, nOutside);
            return false;
        }

        IGrid gridA = nodeA.getGrid();
        IGrid gridB = nodeB.getGrid();
        IGrid gridC = nodeC.getGrid();
        boolean layersSeparate = gridA != gridB && gridA != gridC && gridB != gridC;
        // 飞行器"围出来"的控制器不再算带飞：它们必须各自独立成网，而不是并进 A/B/C
        boolean enclosedSeparate = nLow.getGrid() != gridA && nHigh.getGrid() != gridA
                && nBetween.getGrid() != gridA && nOutside.getGrid() != gridA
                && nLineC.getGrid() != gridC;

        int machinesA = gridA.getMachines(ControllerBlockEntity.class).size();
        int machinesB = gridB.getMachines(ControllerBlockEntity.class).size();
        int machinesC = gridC.getMachines(ControllerBlockEntity.class).size();
        ControllerState stateA = gridA.getPathingService().getControllerState();
        ControllerState stateB = gridB.getPathingService().getControllerState();

        StatusControllerBlockEntity status = status(level);
        boolean statusBound = status != null && status.getLayerY() == LAYER_A_Y
                && "minecraft:overworld".equals(status.getDimension());

        FlyTech.LOGGER.info("[flytech-selftest] carriedA={} (expect 0) carriedB={} (expect 1) carriedC={} (expect 0)",
                carriedA, carriedB, carriedC);
        FlyTech.LOGGER.info("[flytech-selftest] layersSeparate={} enclosedSeparate={}", layersSeparate, enclosedSeparate);
        FlyTech.LOGGER.info("[flytech-selftest] machinesA={} (expect 4) machinesB={} (expect 5) machinesC={} (expect 2)",
                machinesA, machinesB, machinesC);
        FlyTech.LOGGER.info("[flytech-selftest] stateA={} stateB={} statusBound={} (dim={} layerY={})",
                stateA, stateB, statusBound,
                status == null ? "-" : status.getDimension(), status == null ? "-" : status.getLayerY());

        boolean destroyerOk = false;
        boolean dropKeepsContents = false;
        if (level.getBlockEntity(DESTROYER_POS) instanceof ChunkDestroyerBlockEntity destroyer) {
            var fakePlayer = FakePlayerFactory.getMinecraft(level);
            destroyer.beginPreview(fakePlayer);
            boolean previewing = destroyer.isPreviewing();
            long previewBlocks = destroyer.getPreviewBlocks();
            long previewSkipped = destroyer.getPreviewSkipped();
            destroyer.confirm(fakePlayer);

            // 掉落保护：内部存储里有东西时，拆下来的方块物品要带上这些内容
            destroyer.storage().insertInternal(AEItemKey.of(Blocks.STONE.asItem()), 5);
            var lootParams = new LootParams.Builder(level)
                    .withParameter(LootContextParams.ORIGIN,
                            new Vec3(DESTROYER_POS.getX() + 0.5, DESTROYER_POS.getY() + 0.5,
                                    DESTROYER_POS.getZ() + 0.5))
                    .withParameter(LootContextParams.TOOL, ItemStack.EMPTY)
                    .withOptionalParameter(LootContextParams.BLOCK_ENTITY, destroyer);
            var drops = level.getBlockState(DESTROYER_POS).getDrops(lootParams);
            dropKeepsContents = drops.size() == 1
                    && drops.get(0).get(DataComponents.BLOCK_ENTITY_DATA) != null
                    && drops.get(0).get(DataComponents.BLOCK_ENTITY_DATA).copyTag().contains("contents");

            var data = drops.getFirst().get(DataComponents.BLOCK_ENTITY_DATA).copyTag();
            var restored = new ChunkDestroyerBlockEntity(DESTROYER_POS, destroyer.getBlockState());
            restored.loadWithComponents(data, level.registryAccess());
            dropKeepsContents &= data.contains("id") && !restored.isRunning()
                    && restored.storage().view().getLong(AEItemKey.of(Blocks.STONE.asItem())) == 5;
            if (automated) {
                var target = DESTROYER_POS.east(4);
                level.setBlockAndUpdate(target, FlyTech.CHUNK_DESTROYER.get().defaultBlockState());
                dropKeepsContents &= net.minecraft.world.item.BlockItem.updateCustomBlockEntityTag(
                        level, fakePlayer, target, drops.getFirst())
                        && level.getBlockEntity(target) instanceof ChunkDestroyerBlockEntity copy
                        && !copy.isRunning() && copy.storage().view().getLong(AEItemKey.of(Blocks.STONE.asItem())) == 5;
                level.removeBlock(target, false);
            }
            destroyerOk = previewing && destroyer.isRunning() && previewBlocks >= 1 && previewSkipped >= 1
                    && dropKeepsContents;
            FlyTech.LOGGER.info(
                    "[flytech-selftest] destroyer previewing={} blocks~{} skipped~{} confirmed={} dropKeepsContents={} ok={}",
                    previewing, previewBlocks, previewSkipped, destroyer.isRunning(), dropKeepsContents, destroyerOk);
        } else {
            FlyTech.LOGGER.error("[flytech-selftest] destroyer missing at {}", DESTROYER_POS);
        }

        // 电源飞行器：挂在层 B 的挂载柱里，应该被并进层 B 的电网（有电可送的前提）
        BlockPos powerPos = new BlockPos(0, LAYER_B_Y - 3, 0);
        boolean powerLinked = level.getBlockEntity(powerPos) instanceof PowerFlyerBlockEntity pf
                && pf.gridNode() != null && pf.gridNode().getGrid() == gridB;
        FlyTech.LOGGER.info("[flytech-selftest] power flyer linkedToLayerB={} (expect true) node={}", powerLinked,
                level.getBlockEntity(powerPos) instanceof PowerFlyerBlockEntity pf2 ? pf2.gridNode() : null);

        var card2 = new ItemStack(FlyTech.CARD_II.get());
        var card3 = new ItemStack(FlyTech.CARD_III.get());
        boolean ordered = status != null && !status.canPlaceItem(1, card3) && status.canPlaceItem(0, card2);
        if (ordered) {
            status.setItem(0, card2);
            ordered = status.canPlaceItem(1, card3) && status.currentTier() == FlyerTier.II;
            status.clearContent();
        }
        FlyTech.LOGGER.info("[flytech-selftest] orderedCards={} channels={}", ordered,
                status == null ? -1 : status.getMaxChannels());
        return ordered && status.getMaxChannels() == 768 && carriedA == 0 && carriedB == 1 && carriedC == 0
                && layersSeparate && enclosedSeparate
                && machinesA == 4 && machinesB == 5 && machinesC == 2
                && stateA == ControllerState.CONTROLLER_ONLINE
                && stateB == ControllerState.CONTROLLER_ONLINE
                && statusBound && destroyerOk && powerLinked;
    }

    /** 整体升高 16 格之后：层 A 的飞行器/锚点都应该到 y+16，带飞关系、并网、维度显示都还在。 */
    private static boolean runPhase2(MinecraftServer server) {
        ServerLevel level = server.overworld();
        FlyerRegistry.forceReconcile(server);
        int newY = LAYER_A_Y + 16;

        int carriedA = 0;
        boolean flyersMoved = true;
        for (int[] xz : CORNERS_XZ) {
            BlockPos flyer = new BlockPos(xz[0], newY, xz[1]);
            if (!(level.getBlockEntity(flyer) instanceof MeFlyerBlockEntity)) {
                flyersMoved = false;
                continue;
            }
            carriedA += carried(level, flyer);
            if (!(level.getBlockEntity(anchorAt(xz[0], newY, xz[1])) instanceof ControllerBlockEntity)) {
                flyersMoved = false;
            }
        }

        IGridNode nodeA = gridNode(level, anchorAt(0, newY, 0));
        IGridNode nodeB = gridNode(level, anchorAt(0, LAYER_B_Y, 0));
        boolean layersSeparate = nodeA != null && nodeB != null && nodeA.getGrid() != nodeB.getGrid();
        int machinesA = nodeA == null ? -1 : nodeA.getGrid().getMachines(ControllerBlockEntity.class).size();
        ControllerState stateA = nodeA == null ? null : nodeA.getGrid().getPathingService().getControllerState();

        StatusControllerBlockEntity status = status(level);
        boolean statusMoved = status != null && status.getLayerY() == newY
                && "minecraft:overworld".equals(status.getDimension());

        FlyTech.LOGGER.info("[flytech-selftest] after shift: flyersMoved={} carriedA={} (expect 0) machinesA={} (expect 4) stateA={}",
                flyersMoved, carriedA, machinesA, stateA);
        FlyTech.LOGGER.info("[flytech-selftest] after shift: layersSeparate={} statusLayerY={} statusDim={} statusMoved={}",
                layersSeparate, status == null ? "-" : status.getLayerY(),
                status == null ? "-" : status.getDimension(), statusMoved);

        return flyersMoved && carriedA == 0 && machinesA == 4
                && stateA == ControllerState.CONTROLLER_ONLINE
                && layersSeparate && statusMoved;
    }

    /** 再用 34 格（自定义步长）把层 A 升到 y=150：并网/带飞/状态控制器"粘"在新高度上。 */
    private static boolean runPhase3(MinecraftServer server) {
        ServerLevel level = server.overworld();
        FlyerRegistry.forceReconcile(server);
        int y = LAYER_A_Y + 50;

        int carriedA = 0;
        boolean flyersMoved = true;
        for (int[] xz : CORNERS_XZ) {
            BlockPos flyer = new BlockPos(xz[0], y, xz[1]);
            if (!(level.getBlockEntity(flyer) instanceof MeFlyerBlockEntity)) {
                flyersMoved = false;
                continue;
            }
            carriedA += carried(level, flyer);
            if (!(level.getBlockEntity(anchorAt(xz[0], y, xz[1])) instanceof ControllerBlockEntity)) {
                flyersMoved = false;
            }
        }

        IGridNode nodeA = gridNode(level, anchorAt(0, y, 0));
        IGridNode nodeB = gridNode(level, anchorAt(0, LAYER_B_Y, 0));
        boolean layersSeparate = nodeA != null && nodeB != null && nodeA.getGrid() != nodeB.getGrid();
        int machinesA = nodeA == null ? -1 : nodeA.getGrid().getMachines(ControllerBlockEntity.class).size();
        ControllerState stateA = nodeA == null ? null : nodeA.getGrid().getPathingService().getControllerState();

        StatusControllerBlockEntity status = status(level);
        boolean statusMoved = status != null && status.getLayerY() == y
                && "minecraft:overworld".equals(status.getDimension());

        FlyTech.LOGGER.info("[flytech-selftest] targetY=150: flyersMoved={} carriedA={} (expect 0) machinesA={} (expect 4) stateA={}",
                flyersMoved, carriedA, machinesA, stateA);
        FlyTech.LOGGER.info("[flytech-selftest] targetY=150: layersSeparate={} statusLayerY={} statusMoved={}",
                layersSeparate, status == null ? "-" : status.getLayerY(), statusMoved);

        return flyersMoved && carriedA == 0 && machinesA == 4
                && stateA == ControllerState.CONTROLLER_ONLINE
                && layersSeparate && statusMoved;
    }

    private static int carried(ServerLevel level, BlockPos flyerPos) {
        return level.getBlockEntity(flyerPos) instanceof MeFlyerBlockEntity f ? f.getCarried() : -1;
    }

    /**
     * 一键搭建 + 独立高度：点选的两个点都在 Y=20，但搭建高度给 40，
     * 所以四角飞行控制器应该出现在 Y=40、飞行器在 Y=41。
     * 四台同层成型后，保护罩应覆盖内部 (305,30,305)、不覆盖上方 (305,60,305) 与外部 (400,30,400)。
     */
    private static boolean runFrameTest(MinecraftServer server) {
        ServerLevel level = server.overworld();
        for (int x : new int[] {300, 310}) {
            for (int z : new int[] {300, 310}) {
                level.setChunkForced(x >> 4, z >> 4, true);
                level.getChunk(x >> 4, z >> 4);
            }
        }
        BlockPos a = new BlockPos(300, 20, 300);
        BlockPos b = new BlockPos(310, 20, 310);
        if (automated) {
            for (int[] xz : CORNERS_XZ) {
                if (level.getBlockEntity(new BlockPos(xz[0], LAYER_B_Y, xz[1])) instanceof MeFlyerBlockEntity f) {
                    f.setAirborne(true);
                }
            }
            FlyerRegistry.setAutoTakeoff(true);
        }
        int built = FrameBuilder.build(level, a, b, 40);
        FlyerRegistry.forceReconcile(server);

        BlockPos flyerPos = new BlockPos(a.getX(), 41, a.getZ());
        boolean flyerThere = level.getBlockEntity(flyerPos) instanceof MeFlyerBlockEntity;
        int groupSize = level.getBlockEntity(flyerPos) instanceof MeFlyerBlockEntity f ? f.getGroupSize() : -1;
        boolean shieldInside = FlyerRegistry.isShielded(level, 305.5, 30.0, 305.5);
        boolean shieldAbove = FlyerRegistry.isShielded(level, 305.5, 60.0, 305.5);
        boolean shieldOutside = FlyerRegistry.isShielded(level, 400.5, 30.0, 400.5);

        FlyTech.LOGGER.info(
                "[flytech-selftest] frame built={} (expect 4) flyerThere={} group={} (expect 4) shieldInside={} shieldAbove={} shieldOutside={} flyers={}",
                built, flyerThere, groupSize, shieldInside, shieldAbove, shieldOutside,
                FlyerRegistry.flyerCount(level));
        // 手动触发"带飞动作"：整层从 y=41 抬升 3 格（与自动起飞同一条 LayerMover 路径）
        boolean lift = automated ? LayerMover.isMoving(level) : FlyerRegistry.shiftLayer(level, 41, 3);
        FlyTech.LOGGER.info("[flytech-selftest] hover lift(+3) started={} (expect true)", lift);
        return built == 4 && flyerThere && groupSize >= 4 && shieldInside && !shieldAbove && !shieldOutside && lift;
    }

    /** 起飞动作完成后：飞行器应该在 buildY+4=44、airborne=true、层高同步成 44，保护罩跟着上移。 */
    private static boolean runPhase5(MinecraftServer server) {
        ServerLevel level = server.overworld();
        FlyerRegistry.forceReconcile(server);
        BlockPos flyerPos = new BlockPos(300, 44, 300);
        MeFlyerBlockEntity f = level.getBlockEntity(flyerPos) instanceof MeFlyerBlockEntity b ? b : null;
        boolean atTop = f != null;
        boolean airborne = f != null && f.isAirborne();
        boolean layerOk = f != null && f.getLayerY() == 44;
        boolean moving = LayerMover.isMoving(level);
        boolean shieldInside = FlyerRegistry.isShielded(level, 305.5, 40.0, 305.5);
        boolean shieldAbove = FlyerRegistry.isShielded(level, 305.5, 80.0, 305.5);

        FlyTech.LOGGER.info(
                "[flytech-selftest] airborne: flyerAtY44={} airborne={} layerY={} moving={} shieldInside40={} shieldAbove80={}",
                atTop, airborne, f == null ? "-" : f.getLayerY(), moving, shieldInside, shieldAbove);
        return atTop && airborne && layerOk && !moving && shieldInside && !shieldAbove;
    }

    /** 再向下 2 格：飞行器回到 y=42，airborne 保持，层高与保护罩跟着更新。 */
    private static boolean runPhase6(MinecraftServer server) {
        ServerLevel level = server.overworld();
        FlyerRegistry.forceReconcile(server);
        BlockPos flyerPos = new BlockPos(300, 42, 300);
        MeFlyerBlockEntity f = level.getBlockEntity(flyerPos) instanceof MeFlyerBlockEntity b ? b : null;
        boolean there = f != null;
        boolean airborne = f != null && f.isAirborne();
        boolean layerOk = f != null && f.getLayerY() == 42;
        boolean shieldInside = FlyerRegistry.isShielded(level, 305.5, 20.0, 305.5);

        FlyTech.LOGGER.info("[flytech-selftest] shift down: flyerAtY42={} airborne={} layerY={} shieldInside20={}",
                there, airborne, f == null ? "-" : f.getLayerY(), shieldInside);
        return there && airborne && layerOk && shieldInside;
    }

    private static StatusControllerBlockEntity status(ServerLevel level) {
        return level.getBlockEntity(STATUS_POS) instanceof StatusControllerBlockEntity s ? s : null;
    }

    private static IGridNode gridNode(ServerLevel level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof ControllerBlockEntity controller) {
            return controller.getMainNode().getNode();
        }
        return null;
    }
}
