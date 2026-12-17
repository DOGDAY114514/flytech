package com.flytech.block;

import com.flytech.blockentity.ChunkDestroyerBlockEntity;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/** 飞行区块破坏器方块：右键预览选区，潜行右键确认开挖（或切换半径），运行中右键停止。 */
public class ChunkDestroyerBlock extends BaseEntityBlock {

    public static final MapCodec<ChunkDestroyerBlock> CODEC = simpleCodec(ChunkDestroyerBlock::new);

    public ChunkDestroyerBlock() {
        this(BlockBehaviour.Properties.of()
                .mapColor(MapColor.COLOR_GRAY)
                .strength(3.5f, 9.0f)
                .sound(SoundType.METAL)
                .noOcclusion());
    }

    public ChunkDestroyerBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ChunkDestroyerBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
            BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;
        }
        return createTickerHelper(type, com.flytech.FlyTech.CHUNK_DESTROYER_BE.get(),
                (lvl, pos, st, be) -> ((ChunkDestroyerBlockEntity) be).serverTick());
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state,
            net.minecraft.world.entity.LivingEntity placer, net.minecraft.world.item.ItemStack item) {
        super.setPlacedBy(level, pos, state, placer, item);
        if (!level.isClientSide && placer instanceof Player player
                && level.getBlockEntity(pos) instanceof com.flytech.blockentity.OwnedMachine machine) {
            machine.placedBy(player);
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ChunkDestroyerBlockEntity be) {
            if (!be.checkAccess(player)) return InteractionResult.FAIL;
            if (player.getMainHandItem().is(com.flytech.FlyTech.FRAME_SELECTOR.get())) {
                player.openMenu(new net.minecraft.world.SimpleMenuProvider(
                        (id, inventory, user) -> new com.flytech.menu.DestroyerMenu(id, be),
                        Component.translatable("block.flytech.chunk_destroyer")), pos);
            } else if (be.isRunning()) {
                be.stop(player);
            } else if (player.isShiftKeyDown()) {
                if (be.isPreviewing()) {
                    be.confirm(player);
                } else {
                    be.cycleRadius();
                    player.displayClientMessage(Component.translatable("msg.flytech.destroyer_radius",
                            be.getRadius(), be.width()), true);
                }
            } else if (be.isPreviewing()) {
                be.cancelPreview(player);
            } else {
                be.beginPreview(player);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** 内部存储里有东西时，把内容写进掉落物的方块实体数据里，放回去能接着取。 */
    @Override
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof ChunkDestroyerBlockEntity be
                && (!be.storage().view().isEmpty() || !be.slots().isEmpty()) && !drops.isEmpty()) {
            CompoundTag tag = be.saveWithFullMetadata(params.getLevel().registryAccess());
            tag.remove("node");
            tag.remove("fleet");
            tag.remove("options");
            tag.remove("flytechOwner");
            tag.remove("running");
            tag.remove("cursor");
            tag.remove("x");
            tag.remove("y");
            tag.remove("z");
            drops.get(0).set(DataComponents.BLOCK_ENTITY_DATA, CustomData.of(tag));
        }
        return drops;
    }
}
