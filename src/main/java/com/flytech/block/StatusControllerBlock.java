package com.flytech.block;

import com.flytech.blockentity.StatusControllerBlockEntity;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/** 飞行器状态控制器：驾驶舱，右键打开 GUI。 */
public class StatusControllerBlock extends BaseEntityBlock {

    public static final MapCodec<StatusControllerBlock> CODEC = simpleCodec(StatusControllerBlock::new);

    public StatusControllerBlock() {
        this(BlockBehaviour.Properties.of()
                .mapColor(MapColor.COLOR_PURPLE)
                .strength(3.0f, 8.0f)
                .sound(SoundType.METAL)
                .noOcclusion());
    }

    public StatusControllerBlock(BlockBehaviour.Properties properties) {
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
        return new StatusControllerBlockEntity(pos, state);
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
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof StatusControllerBlockEntity be) {
            if (!be.checkAccess(player)) return InteractionResult.FAIL;
            if (player.isShiftKeyDown()) com.flytech.logic.Console.open(serverPlayer, be);
            else serverPlayer.openMenu(be, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** 卡槽里有升级卡时，把卡片写进掉落物，拆下来重放不会丢卡。 */
    @Override
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof StatusControllerBlockEntity be
                && (!be.isEmpty() || !be.slots().isEmpty()) && !drops.isEmpty()) {
            CompoundTag tag = be.saveWithFullMetadata(params.getLevel().registryAccess());
            tag.remove("node");
            tag.remove("fleet");
            tag.remove("options");
            tag.remove("flytechOwner");
            tag.remove("layerY");
            tag.remove("dim");
            tag.remove("x");
            tag.remove("y");
            tag.remove("z");
            drops.get(0).set(DataComponents.BLOCK_ENTITY_DATA, CustomData.of(tag));
        }
        return drops;
    }
}
