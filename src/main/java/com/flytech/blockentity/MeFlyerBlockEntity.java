package com.flytech.blockentity;

import com.flytech.FlyTech;
import com.flytech.logic.FlyerRegistry;
import com.flytech.logic.FlyerTier;
import com.flytech.menu.FlyerMenu;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * ME 飞行器：装在 ME 控制器正上方，把它"带飞"。
 *
 * <p>本身不接 AE 电网（它只需要控制器底座）；拓扑由 {@link FlyerRegistry} 每 10 tick 计算：
 * 正下方那台控制器是锚点，锚点下面竖直连续的飞行控制器是挂载柱。</p>
 *
 * <p>同一层（同一 Y）凑够 4 台且围出面积时，整层进入"成型"状态：由坐标最小的那台
 * （leader）负责在客户端画四条边向下的彩虹保护罩，服务端禁止范围内刷怪。</p>
 */
public class MeFlyerBlockEntity extends OwnedMachine implements MenuProvider {

    public int tint = -1, opacity = 120, load;
    public boolean pulse;
    public long link;
    public void style(int rgb, int alpha, boolean breathe, int usage, long target) {
        if (tint != rgb || opacity != alpha || pulse != breathe || load != usage || link != target) {
            tint = rgb; opacity = alpha; pulse = breathe; load = usage; link = target;
            sync();
        }
    }
    private boolean anchored;
    private int carried;
    private int groupSize;
    private int tierLevel = 1;

    private boolean shield;
    private int shieldMinX;
    private int shieldMinZ;
    private int shieldMaxX;
    private int shieldMaxZ;
    private boolean shieldLeader;

    /** 是否已经"起飞"（离地悬停），落成后由 LayerMover 写 true；用来避免反复抬升。 */
    private boolean airborne;
    /** 当前所在层的 Y，由拓扑管理器写入，GCH 的升降按钮用它。 */
    private int layerY = Integer.MIN_VALUE;

    public MeFlyerBlockEntity(BlockPos pos, BlockState state) {
        super(FlyTech.ME_FLYER_BE.get(), pos, state);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        FlyerRegistry.register(this);
    }

    @Override
    public void setRemoved() {
        FlyerRegistry.unregister(this);
        super.setRemoved();
    }

    private void sync() {
        if (level != null && !level.isClientSide) {
            setChanged();
            level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** 由拓扑管理器每轮写入。 */
    public void setSummary(boolean anchored, int carried, FlyerTier tier) {
        boolean changed = this.anchored != anchored || this.carried != carried || this.tierLevel != tier.level;
        this.anchored = anchored;
        this.carried = carried;
        this.tierLevel = tier.level;
        if (changed) {
            sync();
        }
    }

    public void setGroupSize(int groupSize) {
        if (this.groupSize != groupSize) {
            this.groupSize = groupSize;
            sync();
        }
    }

    /** 成型后由拓扑管理器写入保护罩范围（角点坐标）。 */
    public void setShield(boolean active, int minX, int minZ, int maxX, int maxZ) {
        boolean changed = this.shield != active || this.shieldMinX != minX || this.shieldMinZ != minZ
                || this.shieldMaxX != maxX || this.shieldMaxZ != maxZ;
        this.shield = active;
        this.shieldMinX = minX;
        this.shieldMinZ = minZ;
        this.shieldMaxX = maxX;
        this.shieldMaxZ = maxZ;
        if (changed) {
            sync();
        }
    }

    /** 只有一台负责画整层的罩子，避免 4 台各画一遍。 */
    public void setShieldLeader(boolean leader) {
        if (this.shieldLeader != leader) {
            this.shieldLeader = leader;
            sync();
        }
    }

    public boolean isAnchored() {
        return anchored;
    }

    /** 是否已经起飞悬停（避免每次重整拓扑都再抬一次）。 */
    public boolean isAirborne() {
        return airborne;
    }

    public void setAirborne(boolean airborne) {
        if (this.airborne != airborne) {
            this.airborne = airborne;
            sync();
        }
    }

    /** 所在层的 Y；还没并入任何层时是 {@link Integer#MIN_VALUE}。 */
    public int getLayerY() {
        return layerY;
    }

    public void setLayerY(int y) {
        if (this.layerY != y) {
            this.layerY = y;
            sync();
        }
    }

    public int getCarried() {
        return carried;
    }

    public int getTierLevel() {
        return tierLevel;
    }

    public FlyerTier getTier() {
        return FlyerTier.of(tierLevel);
    }

    public int getGroupSize() {
        return groupSize;
    }

    public boolean hasShield() {
        return shield;
    }

    public boolean isShieldLeader() {
        return shieldLeader;
    }

    public int getShieldMinX() {
        return shieldMinX;
    }

    public int getShieldMinZ() {
        return shieldMinZ;
    }

    public int getShieldMaxX() {
        return shieldMaxX;
    }

    public int getShieldMaxZ() {
        return shieldMaxZ;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.flytech.me_flyer");
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return new FlyerMenu(containerId, inventory, this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("tint", tint);
        tag.putInt("opacity", opacity);
        tag.putInt("load", load);
        tag.putLong("link", link);
        tag.putBoolean("pulse", pulse);
        tag.putBoolean("anchored", anchored);
        tag.putInt("carried", carried);
        tag.putInt("tier", tierLevel);
        tag.putInt("group", groupSize);
        tag.putBoolean("shield", shield);
        tag.putInt("shieldMinX", shieldMinX);
        tag.putInt("shieldMinZ", shieldMinZ);
        tag.putInt("shieldMaxX", shieldMaxX);
        tag.putInt("shieldMaxZ", shieldMaxZ);
        tag.putBoolean("shieldLeader", shieldLeader);
        tag.putBoolean("airborne", airborne);
        tag.putInt("layerY", layerY);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        tint = tag.contains("tint") ? tag.getInt("tint") : -1;
        opacity = tag.contains("opacity") ? tag.getInt("opacity") : 120;
        pulse = tag.getBoolean("pulse");
        link = tag.getLong("link");
        load = tag.getInt("load");
        anchored = tag.getBoolean("anchored");
        carried = tag.getInt("carried");
        tierLevel = Math.max(1, tag.getInt("tier"));
        groupSize = tag.getInt("group");
        shield = tag.getBoolean("shield");
        shieldMinX = tag.getInt("shieldMinX");
        shieldMinZ = tag.getInt("shieldMinZ");
        shieldMaxX = tag.getInt("shieldMaxX");
        shieldMaxZ = tag.getInt("shieldMaxZ");
        shieldLeader = tag.getBoolean("shieldLeader");
        airborne = tag.getBoolean("airborne");
        layerY = tag.contains("layerY") ? tag.getInt("layerY") : Integer.MIN_VALUE;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("tint", tint);
        tag.putInt("opacity", opacity);
        tag.putInt("load", load);
        tag.putLong("link", link);
        tag.putBoolean("pulse", pulse);
        tag.putBoolean("anchored", anchored);
        tag.putInt("carried", carried);
        tag.putInt("tier", tierLevel);
        tag.putInt("group", groupSize);
        tag.putBoolean("shield", shield);
        tag.putInt("shieldMinX", shieldMinX);
        tag.putInt("shieldMinZ", shieldMinZ);
        tag.putInt("shieldMaxX", shieldMaxX);
        tag.putInt("shieldMaxZ", shieldMaxZ);
        tag.putBoolean("shieldLeader", shieldLeader);
        tag.putBoolean("airborne", airborne);
        tag.putInt("layerY", layerY);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
