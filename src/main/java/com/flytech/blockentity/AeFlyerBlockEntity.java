package com.flytech.blockentity;

import appeng.api.networking.GridHelper;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IGridNodeListener;
import appeng.api.networking.IInWorldGridNodeHost;
import appeng.api.networking.IManagedGridNode;
import appeng.api.util.AECableType;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** 所有"接 AE 电网"的飞天科技方块的公共底座：托管节点、NBT 续存、线缆类型。 */
public abstract class AeFlyerBlockEntity extends OwnedMachine
        implements IInWorldGridNodeHost, IGridNodeListener<AeFlyerBlockEntity> {

    protected IManagedGridNode node;
    protected CompoundTag pendingNodeTag;

    protected AeFlyerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    protected abstract double idlePower();

    protected abstract Item icon();

    protected abstract void configure(IManagedGridNode node);

    /** 懒创建 AE2 托管节点；客户端不建节点。 */
    public IManagedGridNode mainNode() {
        if (getLevel() != null && getLevel().isClientSide()) {
            return node;
        }
        if (node == null) {
            node = GridHelper.createManagedNode(this, this);
            node.setInWorldNode(true);
            node.setTagName("flytech_node");
            node.setIdlePowerUsage(idlePower());
            node.setVisualRepresentation(icon());
            configure(node);
            if (pendingNodeTag != null) {
                node.loadFromNBT(pendingNodeTag);
                pendingNodeTag = null;
            }
            Level level = getLevel();
            if (level != null && !level.isClientSide()) {
                node.create(level, getBlockPos());
            }
        }
        return node;
    }

    public boolean isOnline() {
        IManagedGridNode n = node;
        return n != null && n.isOnline();
    }

    public IGridNode gridNode() {
        IManagedGridNode n = node;
        return n == null ? null : n.getNode();
    }

    @Override
    public IGridNode getGridNode(Direction side) {
        IManagedGridNode n = mainNode();
        return n == null ? null : n.getNode();
    }

    @Override
    public AECableType getCableConnectionType(Direction side) {
        return AECableType.SMART;
    }

    @Override
    public void onSaveChanges(AeFlyerBlockEntity host, IGridNode gridNode) {
        setChanged();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        mainNode();
    }

    @Override
    public void setRemoved() {
        if (node != null) {
            node.destroy();
            node = null;
        }
        super.setRemoved();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (node != null) {
            CompoundTag nodeTag = new CompoundTag();
            node.saveToNBT(nodeTag);
            tag.put("node", nodeTag);
        } else if (pendingNodeTag != null) {
            tag.put("node", pendingNodeTag.copy());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        pendingNodeTag = tag.contains("node") ? tag.getCompound("node").copy() : null;
    }
}
