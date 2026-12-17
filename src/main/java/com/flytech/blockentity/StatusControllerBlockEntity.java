package com.flytech.blockentity;

import com.flytech.FlyTech;
import com.flytech.item.FlightCardItem;
import com.flytech.logic.FlyerRegistry;
import com.flytech.logic.FlyerTier;
import com.flytech.menu.StatusControllerMenu;

import appeng.api.networking.GridFlags;
import appeng.api.networking.IManagedGridNode;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 飞行器状态控制器：整组飞行器的"驾驶舱"。
 *
 * <p>升级卡按 II→VI 的顺序放进对应槽位，整组飞行器升到该等级；GUI 同时显示锚点数、
 * 被带飞控制器数、频道占用和坐标（服务端每 10 tick 写入并同步）。</p>
 */
public class StatusControllerBlockEntity extends AeFlyerBlockEntity implements MenuProvider, Container {

    public static final int CARD_SLOTS = 5;
    private static final String TAG_CARDS = "cards";

    private final ItemStack[] cards = new ItemStack[CARD_SLOTS];

    private int anchorCount;
    private int carriedCount;
    private int nodeCount;
    private int tierLevel = 1;
    private int maxChannels;
    private int usedChannels;
    private boolean online;
    private int layerY = Integer.MIN_VALUE;
    private String dimension = "";

    public StatusControllerBlockEntity(BlockPos pos, BlockState state) {
        super(FlyTech.STATUS_CONTROLLER_BE.get(), pos, state);
        for (int i = 0; i < CARD_SLOTS; i++) {
            cards[i] = ItemStack.EMPTY;
        }
    }

    @Override
    protected double idlePower() {
        return 1.0;
    }

    @Override
    protected Item icon() {
        return FlyTech.STATUS_CONTROLLER_ITEM.get();
    }

    @Override
    protected void configure(IManagedGridNode node) {
        // 监视器本身不占频道，挂上网络即可读频道/电网数据。
        node.setFlags(GridFlags.REQUIRE_CHANNEL);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        FlyerRegistry.registerStatus(this);
    }

    @Override
    public void setRemoved() {
        FlyerRegistry.unregisterStatus(this);
        super.setRemoved();
    }

    // ------------------------------------------------------------------ 等级

    /** 卡片是否已按 II→VI 逐级放好；返回整组当前等级。 */
    public FlyerTier currentTier() {
        int level = 1;
        for (int i = 0; i < CARD_SLOTS; i++) {
            ItemStack stack = cards[i];
            if (stack.isEmpty()) {
                break;
            }
            FlyerTier t = FlyerTier.ofCard(stack);
            if (t == null || t.level != i + 2) {
                break;
            }
            level = t.level;
        }
        return FlyerTier.of(level);
    }

    /** 由拓扑管理器写入本层统计；layerY/dimension 是"这一层"的身份（状态控制器按 Y 分层管理）。 */
    public void setGroupInfo(int anchors, int carried, int nodes, FlyerTier tier,
            int maxChannels, int usedChannels, boolean online, int layerY, String dimension) {
        boolean changed = this.anchorCount != anchors || this.carriedCount != carried
                || this.nodeCount != nodes || this.tierLevel != tier.level
                || this.maxChannels != maxChannels || this.usedChannels != usedChannels
                || this.online != online || this.layerY != layerY
                || !this.dimension.equals(dimension);
        this.anchorCount = anchors;
        this.carriedCount = carried;
        this.nodeCount = nodes;
        this.tierLevel = tier.level;
        this.maxChannels = maxChannels;
        this.usedChannels = usedChannels;
        this.online = online;
        this.layerY = layerY;
        this.dimension = dimension == null ? "" : dimension;
        if (changed && level != null && !level.isClientSide) {
            setChanged();
            level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    public void setTierOnly(int tierLevel) {
        this.tierLevel = tierLevel;
    }

    public int getAnchorCount() {
        return anchorCount;
    }

    public int getCarriedCount() {
        return carriedCount;
    }

    public int getNodeCount() {
        return nodeCount;
    }

    public int getTierLevel() {
        return tierLevel;
    }

    public int getMaxChannels() {
        return maxChannels;
    }

    public int getUsedChannels() {
        return usedChannels;
    }

    public boolean isLayerOnline() {
        return online;
    }

    public void clearBinding() {
        setGroupInfo(0, 0, 0, currentTier(), 0, 0, false, Integer.MIN_VALUE, "");
    }

    /** 被管理的层高度（Y）；{@code Integer.MIN_VALUE} 表示没绑到任何层。 */
    public int getLayerY() {
        return layerY;
    }

    /** 被管理的层所在维度，例如 {@code minecraft:overworld}。 */
    public String getDimension() {
        return dimension;
    }

    /**
     * 层整体升降之后，把"我管的那一层"记到新高度（方块本身不跟着搬——它是这一层的遥控台，
     * 只要层还在，遥控台就一直对着它）。
     */
    public void setLayerHint(int layerY) {
        if (this.layerY == layerY) {
            return;
        }
        this.layerY = layerY;
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** 相对升降（自定义步长）：让本层飞行器整体升降，成功返回 true。 */
    public boolean shiftBy(Player player, int delta) {
        if (delta == 0) {
            return false;
        }
        if (!(level instanceof net.minecraft.server.level.ServerLevel serverLevel)) {
            return false;
        }
        boolean moved = FlyerRegistry.shiftLayer(serverLevel, layerY, delta, player, fleet());
        notify(player, moved ? "msg.flytech.layer.moved" : "msg.flytech.layer.blocked", delta);
        return moved;
    }

    /** 绝对高度：飞到 {@code targetY}（服务端自己换算成位移），成功返回 true。 */
    public boolean shiftTo(Player player, int targetY) {
        if (layerY == Integer.MIN_VALUE) {
            notify(player, "msg.flytech.layer.unbound", targetY);
            return false;
        }
        int delta = targetY - layerY;
        if (delta == 0) {
            return false;
        }
        if (!(level instanceof net.minecraft.server.level.ServerLevel serverLevel)) {
            return false;
        }
        boolean moved = FlyerRegistry.shiftLayer(serverLevel, layerY, delta, player, fleet());
        notify(player, moved ? "msg.flytech.layer.target" : "msg.flytech.layer.blocked", targetY);
        return moved;
    }

    private void notify(Player player, String key, int value) {
        if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
            sp.displayClientMessage(Component.translatable(key, value), true);
        }
    }

    // ------------------------------------------------------------------ 容器

    @Override
    public int getContainerSize() {
        return CARD_SLOTS;
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack s : cards) {
            if (!s.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return cards[slot];
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack stack = cards[slot];
        if (stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack out = stack.split(amount);
        if (stack.isEmpty()) {
            cards[slot] = ItemStack.EMPTY;
        }
        setChanged();
        return out;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        ItemStack stack = cards[slot];
        cards[slot] = ItemStack.EMPTY;
        return stack;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        cards[slot] = stack;
        setChanged();
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        FlyerTier t = FlyerTier.ofCard(stack);
        return t != null && t.level == slot + 2 && currentTier().level >= slot + 1;
    }

    @Override
    public boolean stillValid(Player player) {
        return Container.stillValidBlockEntity(this, player);
    }

    @Override
    public void clearContent() {
        for (int i = 0; i < CARD_SLOTS; i++) {
            cards[i] = ItemStack.EMPTY;
        }
    }

    // ------------------------------------------------------------------ 菜单

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.flytech.status_controller");
    }

    @Override
    public StatusControllerMenu createMenu(int id, Inventory playerInventory, Player player) {
        return new StatusControllerMenu(id, playerInventory, this);
    }

    public long[] hologram = new long[0];
    public void project(long[] points) {
        if (!java.util.Arrays.equals(hologram,points)) {
            hologram = points;
            level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),2);
        }
    }

    // ------------------------------------------------------------------ NBT / 同步

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        CompoundTag list = new CompoundTag();
        for (int i = 0; i < CARD_SLOTS; i++) {
            if (!cards[i].isEmpty()) {
                list.put("s" + i, cards[i].save(registries));
            }
        }
        tag.put(TAG_CARDS, list);
        tag.putInt("anchors", anchorCount);
        tag.putInt("carried", carriedCount);
        tag.putInt("nodes", nodeCount);
        tag.putInt("tier", tierLevel);
        tag.putInt("layerY", layerY);
        tag.putString("dim", dimension);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        hologram = tag.getLongArray("map");
        maxChannels = tag.getInt("maxCh");
        usedChannels = tag.getInt("usedCh");
        online = tag.getBoolean("online");
        if (tag.contains(TAG_CARDS)) loadCards(tag, registries);
        anchorCount = tag.getInt("anchors");
        carriedCount = tag.getInt("carried");
        nodeCount = tag.getInt("nodes");
        tierLevel = Math.max(1, tag.getInt("tier"));
        layerY = tag.contains("layerY") ? tag.getInt("layerY") : Integer.MIN_VALUE;
        dimension = tag.getString("dim");
    }

    private void loadCards(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag list = tag.getCompound(TAG_CARDS);
        for (int i = 0; i < CARD_SLOTS; i++) {
            cards[i] = list.contains("s" + i)
                    ? ItemStack.parseOptional(registries, list.getCompound("s" + i))
                    : ItemStack.EMPTY;
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("anchors", anchorCount);
        tag.putInt("carried", carriedCount);
        tag.putInt("nodes", nodeCount);
        tag.putInt("tier", tierLevel);
        tag.putLongArray("map", hologram);
        tag.putInt("maxCh", maxChannels);
        tag.putInt("usedCh", usedChannels);
        tag.putBoolean("online", online);
        tag.putInt("layerY", layerY);
        tag.putString("dim", dimension);
        return tag;
    }

    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }
}
