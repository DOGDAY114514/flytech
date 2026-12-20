package com.flytech.logic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.flytech.FlyTech;
import com.flytech.block.FlyControllerBlock;
import com.flytech.blockentity.MeFlyerBlockEntity;
import com.flytech.blockentity.PowerFlyerBlockEntity;
import com.flytech.blockentity.StatusControllerBlockEntity;

import appeng.api.AECapabilities;
import appeng.api.networking.GridHelper;
import appeng.api.networking.IGridConnection;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IInWorldGridNodeHost;
import appeng.blockentity.networking.ControllerBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * 带飞拓扑管理器。
 *
 * <p>每 10 tick 重算一次：把<b>同一维度、同一 Y 高度</b>的飞行器不限水平距离连成一层，
 * 确定每台飞行器的锚点控制器（正下方）与<b>挂载柱</b>（锚点正下方、竖直连续、数量受等级上限），
 * 然后<b>用 AE2 的虚拟连线把这批控制器的锚点接进同一张网格</b>。AE2 的频道寻路不会穿过
 * "控制器→控制器"的连接，所以每台控制器天然是独立的频道根，最终频道就是逐台累加
 * （每台最多 6×32=192）。</p>
 *
 * <p><b>只有"连在飞行器下面"的控制器属于带飞网络</b>：锚点 + 它下面的竖直挂载柱。
 * 飞行器围出来的平面里、其它位置的控制器<b>不归我们管</b>，它们各自成网，按原版 AE2 规则判定
 * （形状不合法就变红）。因此这里不再扫描平面区域，开销只和飞行器数量、挂载柱长度有关。</p>
 *
 * <p>高度就是层的身份：不同 Y 的飞行器属于不同的层（不同的控制器组），互不并网；玩家想叠多层，
 * 把飞行器放在不同高度即可。</p>
 *
 * <p>控制器在 AE2 里本来要求"同一张网格的控制器必须连成一个 ≤7³ 的方块"，多台远距离控制器
 * 会判 CONTROLLER_CONFLICT 让网络停机，因此 {@code ControllerValidatorMixin} 会在检测到
 * 这张网格里的控制器全是飞行控制器、且全部被飞行器托管时，把它们视为同一台控制器直接放行。</p>
 */
public final class FlyerRegistry {

    /**
     * 状态控制器的绑层高度容差：状态控制器"也按 Y 分层"，只驱动高度上离它最近的一层，
     * 距离超过这个值就不绑（避免隔了几十层还被它管）。
     */
    public static final int LAYER_BIND_RANGE = 32;
    /** 单次升降的最大格数（自定义步长的服务端上限）。 */
    public static final int MAX_SHIFT = 512;
    /** 保护罩从层高向下延伸的格数。 */
    public static final int SHIELD_DEPTH = 64;

    private static final int RESCAN_TICKS = 10;

    public record NodeKey(ResourceKey<Level> dim, BlockPos pos) {
    }

    private record PairKey(ResourceKey<Level> dim, BlockPos a, BlockPos b) {
    }

    /**
     * 一个"飞行层"：同一维度、同一 Y 的飞行器不限水平距离连成一组。
     * 不同 Y 是不同层（= 不同的控制器组），互不并网。
     */
    private record Group(List<MeFlyerBlockEntity> flyers, FlyerTier tier, Set<BlockPos> anchors,
            List<BlockPos> anchorPositions, List<double[]> hull, int y) {
    }

    private static final Map<ResourceKey<Level>, Map<BlockPos, MeFlyerBlockEntity>> FLYERS = new HashMap<>();
    private static final Map<ResourceKey<Level>, Map<BlockPos, StatusControllerBlockEntity>> STATUS = new HashMap<>();
    private static final Map<ResourceKey<Level>, Set<NodeKey>> MANAGED = new HashMap<>();
    private static final Map<ResourceKey<Level>, Set<PairKey>> LINKS = new HashMap<>();
    /** 已经播过"成型"特效的层（维度@Y），避免每轮重扫重复播放。 */
    private static final Set<String> FORMED_LAYERS = new HashSet<>();
    /** 各维度当前生效的保护罩矩形（只有成型层才有）。 */
    private static final Map<ResourceKey<Level>, List<ShieldRect>> SHIELDS = new HashMap<>();

    /** 成型层的保护罩：四条边围成的水平矩形 + 层高。 */
    public record ShieldRect(int minX, int minZ, int maxX, int maxZ, int topY, int fleet) {
    }

    private static int ticks;

    private FlyerRegistry() {
    }

    // ------------------------------------------------------------------ 注册

    public static void register(MeFlyerBlockEntity be) {
        Level level = be.getLevel();
        if (level == null || level.isClientSide()) {
            return;
        }
        FLYERS.computeIfAbsent(level.dimension(), k -> new HashMap<>()).put(be.getBlockPos(), be);
    }

    public static void unregister(MeFlyerBlockEntity be) {
        Level level = be.getLevel();
        if (level == null || level.isClientSide()) {
            return;
        }
        Map<BlockPos, MeFlyerBlockEntity> map = FLYERS.get(level.dimension());
        if (map != null) {
            map.remove(be.getBlockPos(), be);
        }
    }

    public static void registerStatus(StatusControllerBlockEntity be) {
        Level level = be.getLevel();
        if (level == null || level.isClientSide()) {
            return;
        }
        STATUS.computeIfAbsent(level.dimension(), k -> new HashMap<>()).put(be.getBlockPos(), be);
    }

    public static void unregisterStatus(StatusControllerBlockEntity be) {
        Level level = be.getLevel();
        if (level == null || level.isClientSide()) {
            return;
        }
        Map<BlockPos, StatusControllerBlockEntity> map = STATUS.get(level.dimension());
        if (map != null) {
            map.remove(be.getBlockPos(), be);
        }
    }

    /** 该控制器是否被飞行器托管（mixin 用；只对飞行控制器有意义的判断）。 */
    public static boolean isManaged(ResourceKey<Level> dim, BlockPos pos) {
        Set<NodeKey> set = MANAGED.get(dim);
        return set != null && set.contains(new NodeKey(dim, pos));
    }

    /**
     * mixin：这批控制器全部是飞行控制器、且全部由飞行器托管时，跳过 AE2 的 7³ 连通性/十字检查。
     *
     * <p>只要混进任意一台原版控制器或其它附属的控制器，就返回 false 交回原版校验，
     * 保证我们的放宽不会影响别人的控制器。
     */
    public static boolean areAllManaged(java.util.Collection<ControllerBlockEntity> controllers) {
        if (controllers == null || controllers.isEmpty()) {
            return false;
        }
        for (ControllerBlockEntity c : controllers) {
            Level level = c.getLevel();
            if (!(level instanceof ServerLevel)) {
                return false;
            }
            if (!(c.getBlockState().getBlock() instanceof FlyControllerBlock)) {
                return false;
            }
            if (!isManaged(level.dimension(), c.getBlockPos())) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ 每 10 tick

    /** 供自测/调试调用：立刻对所有维度做一次拓扑重整。 */
    public static void forceReconcile(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            if (LayerMover.isMoving(level)) continue;
            try {
                reconcile(level);
            } catch (Exception e) {
                com.flytech.FlyTech.LOGGER.error("FlyTech forced reconcile failed in {}", level.dimension(), e);
            }
        }
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        LayerMover.tick(event.getServer());
        if (++ticks % RESCAN_TICKS != 0) {
            return;
        }
        for (ServerLevel level : event.getServer().getAllLevels()) {
            if (LayerMover.isMoving(level)) {
                continue;
            }
            try {
                reconcile(level);
            } catch (Exception e) {
                com.flytech.FlyTech.LOGGER.error("FlyTech topology reconcile failed in {}", level.dimension(), e);
            }
        }
        Fleet.tick(event.getServer(), ticks);
    }

    /** 调试命令用：列出该维度每一层的高度、飞行器数量与最高等级。 */
    public static java.util.List<String> layerSummary(ServerLevel level) {
        java.util.List<String> out = new java.util.ArrayList<>();
        Map<BlockPos, MeFlyerBlockEntity> map = FLYERS.get(level.dimension());
        if (map == null || map.isEmpty()) {
            return out;
        }
        java.util.TreeMap<Integer, Integer> counts = new java.util.TreeMap<>();
        java.util.TreeMap<Integer, FlyerTier> tiers = new java.util.TreeMap<>();
        for (MeFlyerBlockEntity flyer : map.values()) {
            int y = flyer.getBlockPos().getY() * 10000 + flyer.fleet();
            counts.merge(y, 1, Integer::sum);
            FlyerTier old = tiers.get(y);
            if (old == null || flyer.getTier().perRow > old.perRow) {
                tiers.put(y, flyer.getTier());
            }
        }
        for (var entry : counts.entrySet()) {
            out.add("#" + Math.floorMod(entry.getKey(), 10000) + " Y=" + Math.floorDiv(entry.getKey(), 10000) + "  飞行器=" + entry.getValue()
                    + "  等级=" + tiers.get(entry.getKey()).displayName());
        }
        return out;
    }
    public static int flyerCount(ServerLevel level) {
        Map<BlockPos, MeFlyerBlockEntity> map = FLYERS.get(level.dimension());
        return map == null ? 0 : map.size();
    }

    public static void onServerStopping() {
        FLYERS.clear();
        STATUS.clear();
        MANAGED.clear();
        LINKS.clear();
        FORMED_LAYERS.clear();
        SHIELDS.clear();
        LayerMover.clear();
        ticks = 0;
        autoTakeoff = true;
    }

    /**
     * 坐标是否落在某个成型层的保护罩里：水平在四条边围成的矩形内，
     * 垂直在 {@code [topY - SHIELD_DEPTH, topY]} 之间。
     */
    public static boolean isShielded(ServerLevel level, double x, double y, double z) {
        List<ShieldRect> rects = SHIELDS.get(level.dimension());
        if (rects == null || rects.isEmpty()) {
            return false;
        }
        for (ShieldRect r : rects) {
            if (x >= r.minX() && x <= r.maxX() + 1 && z >= r.minZ() && z <= r.maxZ() + 1
                    && y >= r.topY() - SHIELD_DEPTH && y <= r.topY() + 1) {
                return true;
            }
        }
        return false;
    }

    private static void reconcile(ServerLevel level) {
        ResourceKey<Level> dim = level.dimension();
        // 每轮重算保护罩（层消失/移位后旧矩形必须失效）
        Fleet.reset(level);
        SHIELDS.put(dim, new ArrayList<>());
        Map<BlockPos, MeFlyerBlockEntity> flyers = FLYERS.get(dim);
        Map<BlockPos, StatusControllerBlockEntity> status = STATUS.get(dim);

        if (flyers != null) {
            flyers.entrySet().removeIf(e -> e.getValue().isRemoved() || e.getValue().getLevel() != level);
        }
        if (status != null) {
            status.entrySet().removeIf(e -> e.getValue().isRemoved() || e.getValue().getLevel() != level);
        }
        if (flyers == null || flyers.isEmpty()) {
            if (status != null) status.values().forEach(StatusControllerBlockEntity::clearBinding);
            FORMED_LAYERS.removeIf(key -> key.startsWith(dim.location() + "@"));
            clearDimLinks(level);
            MANAGED.remove(dim);
            return;
        }

        Map<Integer, List<MeFlyerBlockEntity>> rawGroups = new HashMap<>();
        for (MeFlyerBlockEntity flyer : flyers.values()) {
            rawGroups.computeIfAbsent(flyer.getBlockPos().getY() * 10000 + flyer.fleet(), k -> new ArrayList<>()).add(flyer);
        }
        String prefix = dim.location() + "@";
        FORMED_LAYERS.removeIf(key -> key.startsWith(prefix)
                && !rawGroups.containsKey(Integer.parseInt(key.substring(prefix.length()))));

        List<Group> groups = new ArrayList<>();
        for (List<MeFlyerBlockEntity> flyersInGroup : rawGroups.values()) {
            Set<BlockPos> anchors = new HashSet<>();
            List<BlockPos> anchorPositions = new ArrayList<>();
            for (MeFlyerBlockEntity f : flyersInGroup) {
                anchorPositions.add(f.getBlockPos());
                BlockPos below = f.getBlockPos().below();
                if (isController(level, below)) {
                    anchors.add(below);
                }
            }
            List<double[]> hull = anchorPositions.size() >= 2 ? convexHull(anchorPositions) : null;
            groups.add(new Group(flyersInGroup, FlyerTier.I, anchors, anchorPositions, hull,
                    anchorPositions.get(0).getY()));
        }

        // 1b) 状态控制器"也按 Y 分层"：只驱动高度上离它最近的那一层（不同高度 = 不同控制器组）。
        //     同一层上有多台状态控制器时，取最高的一张卡。
        Map<StatusControllerBlockEntity, Integer> layerOfStatus = new HashMap<>();
        FlyerTier[] groupTiers = new FlyerTier[groups.size()];
        for (int i = 0; i < groupTiers.length; i++) {
            groupTiers[i] = FlyerTier.I;
        }
        if (status != null) {
            for (StatusControllerBlockEntity sc : status.values()) {
                int idx = statusLayerIndex(groups, sc);
                if (idx < 0) {
                    sc.clearBinding();
                    continue;
                }
                layerOfStatus.put(sc, idx);
                FlyerTier t = sc.currentTier();
                if (t.level > groupTiers[idx].level) {
                    groupTiers[idx] = t;
                }
            }
        }
        for (int i = 0; i < groups.size(); i++) {
            Group g = groups.get(i);
            groups.set(i, new Group(g.flyers(), groupTiers[i], g.anchors(), g.anchorPositions(), g.hull(), g.y()));
        }

        Set<PairKey> allLinks = LINKS.computeIfAbsent(dim, k -> new HashSet<>());
        Set<NodeKey> managed = new HashSet<>();
        Set<PairKey> wanted = new HashSet<>();

        for (int gi = 0; gi < groups.size(); gi++) {
            Group g = groups.get(gi);
            List<MeFlyerBlockEntity> group = g.flyers();
            FlyerTier tier = g.tier();
            Set<BlockPos> anchors = g.anchors();

            // 2) 带飞范围：只认"连接在飞行器下面"的控制器——每台飞行器正下方竖直连续的挂载柱
            //    （深度上限 = 该等级每行数）。飞行器围出来的区域里的控制器不归我们管，它们自成一张网。
            List<BlockPos> carried = new ArrayList<>();
            List<BlockPos> powerPositions = new ArrayList<>();
            for (MeFlyerBlockEntity f : group) {
                List<BlockPos> column = holdColumn(level, f, tier);
                carried.addAll(column);
                BlockPos power = mountedPower(level, f, column);
                if (power != null) powerPositions.add(power);
                f.setSummary(anchors.contains(f.getBlockPos().below()), column.size(), tier);
                f.setGroupSize(group.size());
                f.setLayerY(g.y());
            }
            int carriedCount = carried.size();
            int anchorCount = anchors.size();

            // 4.5) 四台以上且有面积（不是一条直线）时算"成型"：播一次多方块成型特效
            String formationKey = dim.location() + "@" + (g.y() * 10000 + group.getFirst().fleet());
            boolean formed = group.size() >= 4 && hullArea(g.hull()) > 0.5;
            if (formed) {
                if (FORMED_LAYERS.add(formationKey)) {
                    playFormationEffect(level, group, g.y());
                    FlyTech.LOGGER.info("[flytech] layer formed at y={} with {} flyers", g.y(), group.size());
                }
            } else {
                FORMED_LAYERS.remove(formationKey);
            }

            // 4.6) 成型层的四条边向下生成保护罩：同步给每台飞行器（客户端渲染），并登记矩形（服务端禁刷怪）
            int minBX = Integer.MAX_VALUE;
            int minBZ = Integer.MAX_VALUE;
            int maxBX = Integer.MIN_VALUE;
            int maxBZ = Integer.MIN_VALUE;
            for (MeFlyerBlockEntity f : group) {
                BlockPos p = f.getBlockPos();
                minBX = Math.min(minBX, p.getX());
                minBZ = Math.min(minBZ, p.getZ());
                maxBX = Math.max(maxBX, p.getX());
                maxBZ = Math.max(maxBZ, p.getZ());
            }
            var first = group.stream().min(Comparator
                    .comparingInt((MeFlyerBlockEntity f) -> f.getBlockPos().getX())
                    .thenComparingInt(f -> f.getBlockPos().getZ())).orElseThrow();
            for (MeFlyerBlockEntity f : group) {
                boolean leader = formed && f == first;
                f.setShield(formed, minBX, minBZ, maxBX, maxBZ);
                f.setShieldLeader(leader);
            }
            if (formed) {
                List<ShieldRect> rects = SHIELDS.computeIfAbsent(dim, k -> new ArrayList<>());
                rects.add(new ShieldRect(minBX, minBZ, maxBX, maxBZ, g.y(), first.fleet()));
            }

            // 5) 节点集合 = 锚点 + 被带飞控制器，全部登记为"托管"
            List<BlockPos> nodes = new ArrayList<>();
            for (BlockPos p : anchors) {
                nodes.add(p);
                managed.add(new NodeKey(dim, p));
            }
            for (BlockPos p : carried) {
                nodes.add(p);
                managed.add(new NodeKey(dim, p));
            }
            for (BlockPos p : powerPositions) {
                nodes.add(p);
                managed.add(new NodeKey(dim, p));
            }
            // 6) 星形连线：排序后把第一个与其余全部相连（频道寻路不穿控制器连接，拓扑只影响并网）
            nodes.sort((a, b) -> {
                int c = Integer.compare(a.getX(), b.getX());
                if (c != 0) {
                    return c;
                }
                c = Integer.compare(a.getY(), b.getY());
                return c != 0 ? c : Integer.compare(a.getZ(), b.getZ());
            });
            BlockPos hub = nodes.isEmpty() ? null : nodes.get(0);
            for (int i = 1; i < nodes.size(); i++) {
                wanted.add(new PairKey(dim, hub, nodes.get(i)));
            }

            // 7) 状态控制器显示同步：可用 = 每台控制器 6 个面 × 每面频道（默认 6×32=192）；
            //    已用 = 该网格实际占用的频道（控制器本身不消耗频道，不能按节点累加）
            int maxChannels = 0;
            int usedChannels = 0;
            boolean anyOnline = false;
            IGridNode sample = null;
            for (BlockPos p : nodes) {
                IGridNode node = nodeAt(level, p);
                if (node == null) {
                    continue;
                }
                anyOnline |= node.isOnline();
                if (sample == null) {
                    sample = node;
                }
            }
            if (sample != null) {
                var grid = sample.getGrid();
                if (grid != null) {
                    var pathing = grid.getPathingService();
                    usedChannels = pathing.getUsedChannels();
                    // Controller nodes are channel roots. Their own pass-through limit is zero.
                    var mode = pathing.getChannelMode();
                    maxChannels = mode == appeng.api.networking.pathing.ChannelMode.INFINITE ? -1
                            : (anchorCount + carriedCount) * 6 * 32 * mode.getCableCapacityFactor();
                }
            }
            Fleet.publish(level, group, sample, usedChannels, maxChannels, formed, minBX, minBZ, maxBX, maxBZ, nodes);
            if (status != null) {
                String dimension = dim.location().toString();
                for (Map.Entry<StatusControllerBlockEntity, Integer> e : layerOfStatus.entrySet()) {
                    if (e.getValue() != gi) {
                        continue;
                    }
                    e.getKey().setGroupInfo(anchorCount, carriedCount, nodes.size(), tier,
                            maxChannels, usedChannels, anyOnline, g.y(), dimension);
                }
            }
        }

        // Bind the status controllers and populate the shield list before capturing motion.
        for (Group group : groups) {
            if (group.flyers().getFirst().hasShield()) maybeTakeOff(level, group.flyers());
        }
        MANAGED.put(dim, managed);

        // 8) 差异应用
        Set<PairKey> stale = new HashSet<>(allLinks);
        stale.removeAll(wanted);
        for (PairKey pk : stale) {
            destroyLink(level, pk);
            allLinks.remove(pk);
        }
        for (PairKey pk : wanted) {
            if (allLinks.contains(pk)) {
                var a = nodeAt(level, pk.a());
                var b = nodeAt(level, pk.b());
                if (a != null && b != null && hasConnection(b, a)) continue;
                allLinks.remove(pk);
            }
            if (!allLinks.contains(pk)) {
                if (createLink(level, pk)) {
                    allLinks.add(pk);
                }
            }
        }
    }

    // ------------------------------------------------------------------ 连线

    static IGridNode nodeAt(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return null;
        }
        // AE2 的机器（含控制器）用主节点最可靠；getGridNode(null) 对部分实现会返回 null。
        if (level.getBlockEntity(pos) instanceof appeng.me.helpers.IGridConnectedBlockEntity connected) {
            return connected.getMainNode().getNode();
        }
        IInWorldGridNodeHost host = level.getCapability(AECapabilities.IN_WORLD_GRID_NODE_HOST, pos, null);
        if (host == null && level.getBlockEntity(pos) instanceof IInWorldGridNodeHost direct) {
            host = direct;
        }
        return host == null ? null : host.getGridNode(null);
    }

    private static boolean createLink(ServerLevel level, PairKey pk) {
        IGridNode a = nodeAt(level, pk.a());
        IGridNode b = nodeAt(level, pk.b());
        if (a == null || b == null || a == b) {
            return false;
        }
        try {
            if (hasConnection(a, b)) {
                return false;
            }
            GridHelper.createConnection(a, b);
            return true;
        } catch (Exception e) {
            com.flytech.FlyTech.LOGGER.warn("FlyTech failed to link {} <-> {}: {}", pk.a(), pk.b(), e.toString());
            return false;
        }
    }

    private static void destroyLink(ServerLevel level, PairKey pk) {
        IGridNode a = nodeAt(level, pk.a());
        IGridNode b = nodeAt(level, pk.b());
        if (a == null || b == null) {
            return;
        }
        try {
            for (IGridConnection c : a.getConnections()) {
                if (!c.isInWorld() && (c.a() == b || c.b() == b)) {
                    c.destroy();
                    return;
                }
            }
        } catch (Exception e) {
            com.flytech.FlyTech.LOGGER.warn("FlyTech failed to unlink {} <-> {}: {}", pk.a(), pk.b(), e.toString());
        }
    }

    private static boolean hasConnection(IGridNode a, IGridNode b) {
        for (IGridConnection c : a.getConnections()) {
            if (c.a() == b || c.b() == b) {
                return true;
            }
        }
        return false;
    }

    private static void clearDimLinks(ServerLevel level) {
        Set<PairKey> links = LINKS.remove(level.dimension());
        if (links != null) {
            for (PairKey pk : links) {
                destroyLink(level, pk);
            }
        }
    }

    // ------------------------------------------------------------------ 平面拓扑

    /**
     * 飞行器正下方的竖直挂载柱：从飞行器下方第 2 格开始，连续到非控制器或该等级上限。
     *
     * <p>只认"连在飞行器下面"的控制器；飞行器围出来的平面里、其它位置的控制器不算带飞，
     * 它们自成另一张网络（原版 AE2 校验决定它们红不红）。</p>
     */
    static BlockPos mountedPower(ServerLevel level, MeFlyerBlockEntity flyer, List<BlockPos> column) {
        BlockPos end = flyer.getBlockPos().below(column.size() + 2);
        return isController(level, flyer.getBlockPos().below())
                && level.getBlockEntity(end) instanceof PowerFlyerBlockEntity ? end : null;
    }

    static List<BlockPos> holdColumn(ServerLevel level, MeFlyerBlockEntity flyer, FlyerTier tier) {
        List<BlockPos> out = new ArrayList<>();
        if (!isController(level, flyer.getBlockPos().below())) return out;
        BlockPos p = flyer.getBlockPos().below(2);
        for (int i = 0; i < Math.min(256,tier.perRow*flyer.cards.speed()); i++, p = p.below()) {
            if (!isController(level, p)) {
                break;
            }
            out.add(p);
        }
        return out;
    }

    /**
     * 状态控制器绑定的层：只看高度，离哪层 Y 近就绑哪层（同距取低层），超过
     * {@link #LAYER_BIND_RANGE} 不绑。这样"状态控制器也按 Y 分层管理"，
     * 想管哪一层就把状态控制器放到那一层的高度上。
     */
    private static int nearestLayerIndex(List<Group> groups, BlockPos pos, int fleet) {
        int best = -1;
        int bestDy = Integer.MAX_VALUE;
        for (int i = 0; i < groups.size(); i++) {
            Group g = groups.get(i);
            if (g.flyers().getFirst().fleet() != fleet) continue;
            int dy = Math.abs(pos.getY() - g.y());
            if (dy > LAYER_BIND_RANGE || dy > bestDy) {
                continue;
            }
            if (best < 0 || dy < bestDy || (dy == bestDy && g.y() < groups.get(best).y())) {
                best = i;
                bestDy = dy;
            }
        }
        return best;
    }

    /**
     * 状态控制器绑定的层（带"粘性"）：如果它已经记着某一层（{@code getLayerY()} 正好是某个现存层的 Y），
     * 就继续管那一层——这样整层升降、甚至升到超出绑定距离之后，遥控台仍然跟着原来的层；
     * 否则按高度就近绑定（{@link #nearestLayerIndex}）。
     */
    private static int statusLayerIndex(List<Group> groups, StatusControllerBlockEntity sc) {
        int hint = sc.getLayerY();
        if (hint != Integer.MIN_VALUE) {
            for (int i = 0; i < groups.size(); i++) {
                if (groups.get(i).y() == hint && groups.get(i).flyers().getFirst().fleet() == sc.fleet()) {
                    return i;
                }
            }
        }
        return nearestLayerIndex(groups, sc.getBlockPos(), sc.fleet());
    }

    // ------------------------------------------------------------------ 高度控制

    /**
     * 状态控制器的"高度控制"：把某一层整体升降 {@code delta} 格——飞行器与它正下方的锚点控制器
     * 及其挂载柱一起搬。
     *
     * @return 是否真的搬了（目标位置被占用、或这一层没有飞行器时返回 false）
     */
    public static boolean shiftLayer(ServerLevel level, int layerY, int delta) {
        return shiftLayer(level, layerY, delta, null, 0);
    }

    public static boolean shiftLayer(ServerLevel level, int layerY, int delta,
            net.minecraft.world.entity.player.Player player, int fleet) {
        if (layerY == Integer.MIN_VALUE || delta < -MAX_SHIFT || delta > MAX_SHIFT || delta == 0) return false;
        int targetY = layerY + delta;
        if (targetY < level.getMinBuildHeight() + 2 || targetY > level.getMaxBuildHeight() - 2) {
            return false;
        }
        Map<BlockPos, MeFlyerBlockEntity> flyers = FLYERS.get(level.dimension());
        if (flyers == null || flyers.isEmpty()) {
            return false;
        }
        List<MeFlyerBlockEntity> group = new ArrayList<>();
        for (Map.Entry<BlockPos, MeFlyerBlockEntity> e : flyers.entrySet()) {
            BlockPos fp = e.getKey();
            if (fp.getY() == layerY && e.getValue().fleet() == fleet && level.isLoaded(fp)) {
                if (player != null && !e.getValue().checkAccess(player)) return false;
                group.add(e.getValue());
            }
        }
        return !group.isEmpty() && LayerMover.start(level, group, delta);
    }

    /** Capture once so crossing another layer does not steal its controllers or shield. */
    static java.util.function.IntConsumer followLayer(ServerLevel level, int fromY, int fleet) {
        var bound = STATUS.getOrDefault(level.dimension(), Map.of()).values().stream()
                .filter(sc -> sc.getLayerY() == fromY && sc.fleet() == fleet).toList();
        var shields = SHIELDS.getOrDefault(level.dimension(), List.of());
        int index = -1;
        for (int i = 0; i < shields.size(); i++) {
            if (shields.get(i).topY() == fromY && shields.get(i).fleet() == fleet) index = i;
        }
        final int moving = index;
        return y -> {
            for (var sc : bound) {
                if (!sc.isRemoved()) sc.setLayerHint(y);
            }
            if (moving >= 0) {
                var r = shields.get(moving);
                shields.set(moving, new ShieldRect(r.minX(), r.minZ(), r.maxX(), r.maxZ(), y, fleet));
            }
        };
    }

    /** 连方块实体一起搬：先存 NBT，旧位置清空，新位置放方块再把 NBT 灌回去。 */
    static void moveBlock(ServerLevel level, BlockPos from, BlockPos to) {
        BlockState state = level.getBlockState(from);
        BlockEntity be = level.getBlockEntity(from);
        CompoundTag tag = be == null ? null : be.saveWithFullMetadata(level.registryAccess());
        if (tag != null) {
            tag.remove("x");
            tag.remove("y");
            tag.remove("z");
        }
        level.setBlock(from, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(to, state, 3);
        if (tag != null && level.getBlockEntity(to) instanceof BlockEntity moved) {
            moved.loadWithComponents(tag, level.registryAccess());
            moved.setChanged();
            if (moved instanceof MeFlyerBlockEntity flyer) register(flyer);
        }
    }

    /** 单调链凸包，返回逆时针顶点（不含重复的收尾点）。 */
    private static List<double[]> convexHull(List<BlockPos> pts) {
        List<double[]> sorted = new ArrayList<>();
        for (BlockPos p : pts) {
            sorted.add(new double[] { p.getX() + 0.5, p.getZ() + 0.5 });
        }
        sorted.sort(Comparator.<double[]>comparingDouble(a -> a[0]).thenComparingDouble(a -> a[1]));

        List<double[]> unique = new ArrayList<>();
        for (double[] p : sorted) {
            if (unique.isEmpty()) {
                unique.add(p);
                continue;
            }
            double[] last = unique.get(unique.size() - 1);
            if (Math.abs(last[0] - p[0]) > 1e-9 || Math.abs(last[1] - p[1]) > 1e-9) {
                unique.add(p);
            }
        }
        if (unique.size() <= 2) {
            return unique;
        }

        List<double[]> hull = new ArrayList<>();
        for (double[] p : unique) {
            while (hull.size() >= 2 && cross(hull.get(hull.size() - 2), hull.get(hull.size() - 1), p) <= 0) {
                hull.remove(hull.size() - 1);
            }
            hull.add(p);
        }
        int lower = hull.size();
        for (int i = unique.size() - 2; i >= 0; i--) {
            double[] p = unique.get(i);
            while (hull.size() > lower && cross(hull.get(hull.size() - 2), hull.get(hull.size() - 1), p) <= 0) {
                hull.remove(hull.size() - 1);
            }
            hull.add(p);
        }
        hull.remove(hull.size() - 1);
        return hull;
    }

    private static double cross(double[] o, double[] a, double[] b) {
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0]);
    }

    /** 凸包面积（鞋带公式）：用来判断 4 台是"围成面"还是"排成一条线"。 */
    private static double hullArea(List<double[]> hull) {
        if (hull.size() < 3) {
            return 0.0;
        }
        double sum = 0.0;
        for (int i = 0; i < hull.size(); i++) {
            double[] a = hull.get(i);
            double[] b = hull.get((i + 1) % hull.size());
            sum += a[0] * b[1] - b[0] * a[1];
        }
        return Math.abs(sum) * 0.5;
    }

    /** 4 台连成方时的「多方块成型」特效：每台冒光柱、质心一圈光环粒子 + 音效。 */
    private static void playFormationEffect(ServerLevel level, List<MeFlyerBlockEntity> flyers, int y) {
        double cx = 0.0;
        double cz = 0.0;
        for (MeFlyerBlockEntity f : flyers) {
            BlockPos p = f.getBlockPos();
            cx += p.getX() + 0.5;
            cz += p.getZ() + 0.5;
            level.sendParticles(ParticleTypes.END_ROD, p.getX() + 0.5, p.getY() + 0.9, p.getZ() + 0.5,
                    18, 0.12, 0.45, 0.12, 0.02);
            level.sendParticles(ParticleTypes.ENCHANT, p.getX() + 0.5, p.getY() + 1.1, p.getZ() + 0.5,
                    12, 0.4, 0.3, 0.4, 0.4);
        }
        cx /= flyers.size();
        cz /= flyers.size();
        for (int i = 0; i < 48; i++) {
            double angle = i / 48.0 * Math.PI * 2.0;
            level.sendParticles(ParticleTypes.END_ROD, cx + Math.cos(angle) * 3.0, y + 1.0,
                    cz + Math.sin(angle) * 3.0, 1, 0.0, 0.02, 0.0, 0.0);
        }
        level.playSound(null, cx, y + 0.5, cz, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.7f, 1.35f);
    }

    // ------------------------------------------------------------------ 带飞动作

    private static boolean autoTakeoff = true;

    /** 自测用：关掉"成型自动起飞"，避免测试里已有的层被抬起来。 */
    public static void setAutoTakeoff(boolean value) {
        autoTakeoff = value;
    }

    /**
     * 这一层第一次成型时，整组抬升 {@link LayerMover#HOVER_LIFT} 格，让控制器离地悬停。
     * 全组已经 airborne 就不动；只有部分 airborne（比如后补了一台）就只补标记，不再整组抬。
     */
    private static void maybeTakeOff(ServerLevel level, List<MeFlyerBlockEntity> group) {
        if (!autoTakeoff) {
            return;
        }
        if (group.size() < 4 || LayerMover.isMoving(level)) {
            return;
        }
        boolean any = false;
        boolean all = true;
        for (MeFlyerBlockEntity f : group) {
            if (f.isAirborne()) {
                any = true;
            } else {
                all = false;
            }
        }
        if (all) {
            return;
        }
        if (any) {
            for (MeFlyerBlockEntity f : group) {
                f.setAirborne(true);
            }
            return;
        }
        if (!LayerMover.start(level, group, LayerMover.HOVER_LIFT)) {
            // 头顶被挡住起不来：标记掉，免得每轮都撞一次；玩家把上方清空后可以手动按 GUI 的升降再来一次
            for (MeFlyerBlockEntity f : group) {
                f.setAirborne(true);
            }
        }
    }

    // ------------------------------------------------------------------ 工具

    static boolean isController(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof FlyControllerBlock;
    }

}
