package com.flytech.blockentity;

import com.flytech.FlyTech;
import com.flytech.FlyTechConfig;
import com.flytech.storage.InfiniteStorage;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.networking.GridFlags;
import appeng.api.networking.IGrid;
import appeng.api.networking.IManagedGridNode;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.storage.IStorageMounts;
import appeng.api.storage.IStorageProvider;

import it.unimi.dsi.fastutil.objects.Object2LongMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 飞行区块破坏器：接入 AE 网络，把下方一块区域逐格瞬间挖掉，无掉落物，
 * 产物以 AEKey 记账进无限内部存储，并作为 MEStorage 挂到网络上（终端可见、可抽、可自动抽取）。 */
public class ChunkDestroyerBlockEntity extends AeFlyerBlockEntity implements IStorageProvider {

    /** 向下挖多少格。 */
    public int depth() {
        return options.contains("bottom") && level!=null ? Math.clamp(worldPosition.getY()-options.getInt("bottom"),1,
                Math.max(1,worldPosition.getY()-level.getMinBuildHeight())) : 32;
    }
    /** 一个区块半径 = 16 格。 */
    private static final int CHUNK = 16;

    /** 预览确认窗口 20 秒。 */
    private static final int PREVIEW_TICKS = 20 * 20;
    /** 预览统计最多采样多少格，避免半径 4 时一次扫 50 万格卡 tick。 */
    private static final long PREVIEW_SAMPLES = 120_000L;

    private final InfiniteStorage storage;
    private boolean running;
    private boolean previewing;
    private long previewEndTick;
    private long previewBlocks;
    private long previewSkipped;
    private long previewVolume;
    private long protectedSkipped;
    private int radius = 1;
    private long cursor;
    private long mined;
    private int syncTimer;
    private java.util.UUID previewOwner;

    public long getCursor() {
        return cursor;
    }

    public boolean canConfirm(Player player) {
        return previewing && player.getUUID().equals(previewOwner)
                && level != null && level.getGameTime() < previewEndTick;
    }

    public ChunkDestroyerBlockEntity(BlockPos pos, BlockState state) {
        super(FlyTech.CHUNK_DESTROYER_BE.get(), pos, state);
        this.storage = new InfiniteStorage(Component.translatable("block.flytech.chunk_destroyer"), s -> setChanged());
    }

    @Override
    protected double idlePower() {
        return 8.0;
    }

    @Override
    protected Item icon() {
        return FlyTech.CHUNK_DESTROYER_ITEM.get();
    }

    @Override
    protected void configure(IManagedGridNode node) {
        node.setFlags(GridFlags.REQUIRE_CHANNEL);
        node.addService(IStorageProvider.class, this);
    }

    @Override
    public void mountInventories(IStorageMounts mounts) {
        mounts.mount(storage, 0);
    }

    public InfiniteStorage storage() {
        return storage;
    }

    // ------------------------------------------------------------------ 运行

    public boolean isRunning() {
        return running;
    }

    public boolean isPreviewing() {
        return previewing;
    }

    public int getRadius() {
        return radius;
    }

    public long getMined() {
        return mined;
    }

    public long getPreviewBlocks() {
        return previewBlocks;
    }

    public long getPreviewSkipped() {
        return previewSkipped;
    }

    public long getPreviewVolume() {
        return previewVolume;
    }

    public long getProtectedSkipped() {
        return protectedSkipped;
    }

    /** 右键且未运行：进入「预览 → 确认」流程，不直接开挖。 */
    public void beginPreview(Player player) {
        if (level == null || level.isClientSide) {
            return;
        }
        if (running || previewing || !checkAccess(player)) {
            return;
        }
        previewOwner = player.getUUID();
        previewing = true;
        cursor = 0;
        previewEndTick = level.getGameTime() + PREVIEW_TICKS;
        previewVolume = volume();
        previewBlocks = 0;
        previewSkipped = 0;
        // 大体积时采样统计，避免一次扫描卡住服务端 tick
        long step = Math.max(1L, (previewVolume + PREVIEW_SAMPLES - 1) / PREVIEW_SAMPLES);
        for (long i = 0; i < previewVolume; i += step) {
            BlockPos target = posAt(i);
            if (!level.isLoaded(target)) {
                previewSkipped++;
                continue;
            }
            BlockState state = level.getBlockState(target);
            if (state.isAir() || state.getBlock() instanceof LiquidBlock) {
                continue;
            }
            if (isProtected(target, state)) {
                previewSkipped++;
                continue;
            }
            previewBlocks++;
        }
        if (step > 1) {
            previewBlocks *= step;
            previewSkipped *= step;
        }
        sync();
        broadcastPreview(true);
        player.displayClientMessage(Component.translatable("msg.flytech.destroyer_preview",
                width(), width(), depth(), previewVolume, previewBlocks, previewSkipped), true);
    }

    public void cancelPreview(Player player) {
        if (!previewing) {
            return;
        }
        previewing = false;
        sync();
        broadcastPreview(false);
        player.displayClientMessage(Component.translatable("msg.flytech.destroyer_preview_cancelled"), true);
    }

    /** 预览中潜行右键：确认开挖。 */
    public void confirm(Player player) {
        if (!canConfirm(player) || !checkAccess(player)) {
            player.displayClientMessage(Component.translatable("msg.flytech.preview_required"), true);
            return;
        }
        previewing = false;
        running = true;
        mined = 0;
        cursor = 0;
        protectedSkipped = 0;
        sync();
        broadcastPreview(false);
        player.displayClientMessage(Component.translatable("msg.flytech.destroyer_confirmed",
                previewBlocks), true);
    }

    public void stop(Player player) {
        if (!running) {
            return;
        }
        running = false;
        sync();
        broadcastPreview(false);
        player.displayClientMessage(Component.translatable("msg.flytech.destroyer_off", mined), true);
    }

    /** 挖不动的、带方块实体的（容器/机器/命令方块等）、传送门类与配置名单里的方块一律跳过。 */
    private boolean isProtected(BlockPos target, BlockState state) {
        if (!com.flytech.logic.Automation.matches(this,state)) return true;
        if (state.getDestroySpeed(level, target) < 0) {
            return true;
        }
        if (state.hasBlockEntity() || state.getBlock().asItem() == Items.AIR
                || !level.getWorldBorder().isWithinBounds(target)) {
            return true;
        }
        return com.flytech.FlyTechConfig.protectedBlocks().contains(state.getBlock())
                || level instanceof ServerLevel sl && !com.flytech.logic.Claims.allowed(sl,target,this);
    }

    public void cycleRadius() {
        if (running || previewing) return;
        radius = radius >= 4 ? 1 : radius + 1;
        running = false;
        previewing = false;
        cursor = 0;
        sync();
    }

    public int width() {
        return radius * CHUNK * 2 + 1;
    }

    public long volume() {
        return (long) width() * width() * depth();
    }

    public void serverTick() {
        if (level == null || level.isClientSide) {
            return;
        }

        if (previewing) {
            if (level.getGameTime() >= previewEndTick) {
                previewing = false;
                sync();
                broadcastPreview(false);
            } else {
                return;
            }
        }
        if (!running) {
            return;
        }
        if (!enabled() || ++syncTimer < (chip("speed") ? 2 : 5)) return;
        syncTimer = 0;
        mainNode();
        if (!isOnline()) {
            return;
        }
        IManagedGridNode n = node;
        if (n == null) {
            return;
        }
        IGrid grid = n.getGrid();
        if (grid == null) {
            return;
        }
        IEnergyService energy = grid.getEnergyService();
        if (energy == null) {
            return;
        }

        double cost = Math.max(1, FlyTechConfig.DESTROYER_ENERGY_PER_BLOCK.get());
        if (chip("efficiency")) cost *= .5;
        int budget = Math.max(1, FlyTechConfig.DESTROYER_BLOCKS_PER_TICK.get());
        // Bound the cost of skipping empty space without charging it as mined blocks.
        int remainingScans = 256;
        while (budget > 0 && remainingScans-- > 0) {
            if (cursor >= volume()) {
                running = false;
                broadcastPreview(false);
                announce(Component.translatable("msg.flytech.destroyer_done", mined, protectedSkipped));
                sync();
                return;
            }
            BlockPos target = posAt(cursor++);
            if (!level.isLoaded(target)) {
                continue;
            }
            BlockState state = level.getBlockState(target);
            if (state.isAir() || state.getBlock() instanceof LiquidBlock) {
                continue;
            }
            if (isProtected(target, state)) {
                protectedSkipped++;
                continue;
            }
            if (energy.extractAEPower(cost, Actionable.SIMULATE, PowerMultiplier.CONFIG) < cost) {
                cursor--;
                break;
            }
            var drops = chip("silk") || chip("fortune") || options.getBoolean("loot")
                    ? com.flytech.logic.Automation.drops((ServerLevel)level,target,state,this)
                    : java.util.List.of(new ItemStack(state.getBlock()));
            boolean fill = options.getBoolean("fill");
            var material = AEItemKey.of(Items.COBBLESTONE);
            var inventory = grid.getStorageService().getInventory();
            var source = appeng.api.networking.security.IActionSource.empty();
            if (fill && inventory.extract(material,1,Actionable.MODULATE,source)!=1) {
                cursor--;
                break;
            }
            if (!level.destroyBlock(target, false)) {
                if (fill) storage.insertInternal(material,1);
                continue;
            }
            if (fill && (!level.isEmptyBlock(target) || !level.setBlockAndUpdate(target,
                    net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState()))) storage.insertInternal(material,1);
            energy.extractAEPower(cost, Actionable.MODULATE, PowerMultiplier.CONFIG);
            for (var drop : drops) if (!drop.isEmpty()) storage.insertInternal(AEItemKey.of(drop),drop.getCount());
            budget--;
            mined++;
            if (level instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.CRIT,
                        target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5,
                        4, 0.3, 0.3, 0.3, 0.02);
            }
        }
        setChanged();
    }

    private BlockPos posAt(long index) {
        int w = width();
        int half = radius * CHUNK;
        long perLayer = (long) w * w;
        int layer = (int) (index / perLayer);
        int rem = (int) (index % perLayer);
        int dx = rem % w - half;
        int dz = rem / w - half;
        return getBlockPos().offset(dx, -1 - layer, dz);
    }

    /** 把预览框发给附近的玩家（客户端画红色虚线框）。 */
    private void broadcastPreview(boolean on) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        int half = radius * CHUNK;
        int x0 = getBlockPos().getX() - half;
        int x1 = getBlockPos().getX() + half;
        int z0 = getBlockPos().getZ() - half;
        int z1 = getBlockPos().getZ() + half;
        int y0 = getBlockPos().getY() - depth();
        int y1 = getBlockPos().getY() - 1;
        com.flytech.net.DestroyerPreviewPayload payload = new com.flytech.net.DestroyerPreviewPayload(
                getBlockPos(), x0, y0, z0, x1, y1, z1, on);
        for (ServerPlayer player : serverLevel.players()) {
            if (player.distanceToSqr(getBlockPos().getX() + 0.5, getBlockPos().getY(),
                    getBlockPos().getZ() + 0.5) < 128.0 * 128.0) {
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, payload);
            }
        }
    }
    private void announce(Component message) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        for (ServerPlayer player : serverLevel.players()) {
            if (player.distanceToSqr(getBlockPos().getX() + 0.5, getBlockPos().getY() + 0.5,
                    getBlockPos().getZ() + 0.5) <= 48.0 * 48.0) {
                player.displayClientMessage(message, true);
            }
        }
    }

    private void sync() {
        if (level != null && !level.isClientSide) {
            setChanged();
            level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    // ------------------------------------------------------------------ NBT

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("running", running);
        tag.putInt("radius", radius);
        tag.putLong("cursor", cursor);
        tag.putLong("skipped", protectedSkipped);
        tag.putLong("mined", mined);
        ListTag list = new ListTag();
        for (Object2LongMap.Entry<AEKey> e : storage.view().object2LongEntrySet()) {
            if (e.getLongValue() <= 0 || !(e.getKey() instanceof AEItemKey itemKey)) {
                continue;
            }
            CompoundTag entry = new CompoundTag();
            entry.put("stack", itemKey.toStack(1).save(registries));
            entry.putLong("amount", e.getLongValue());
            list.add(entry);
        }
        tag.put("contents", list);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        running = tag.getBoolean("running");
        radius = Math.max(1, Math.min(4, tag.getInt("radius")));
        cursor = Math.max(0, tag.getLong("cursor"));
        protectedSkipped = tag.getLong("skipped");
        mined = tag.getLong("mined");
        storage.view().clear();
        ListTag list = tag.getList("contents", CompoundTag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            ItemStack stack = ItemStack.parseOptional(registries, entry.getCompound("stack"));
            if (stack.isEmpty()) {
                continue;
            }
            AEKey key = AEItemKey.of(stack);
            if (key != null) {
                storage.insertInternal(key, entry.getLong("amount"));
            }
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("running", running);
        tag.putInt("radius", radius);
        tag.putLong("mined", mined);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}

