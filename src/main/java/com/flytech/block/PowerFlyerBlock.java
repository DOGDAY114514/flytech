package com.flytech.block;

import com.flytech.blockentity.PowerFlyerBlockEntity;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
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
import net.minecraft.world.phys.BlockHitResult;

import org.jetbrains.annotations.Nullable;

/** 电源飞行器方块：吃 AE 电、无线供电。 */
public class PowerFlyerBlock extends BaseEntityBlock {

    public static final MapCodec<PowerFlyerBlock> CODEC = simpleCodec(PowerFlyerBlock::new);

    public PowerFlyerBlock() {
        this(BlockBehaviour.Properties.of()
                .mapColor(MapColor.COLOR_ORANGE)
                .strength(2.5f, 6.0f)
                .sound(SoundType.METAL)
                .noOcclusion()
                .lightLevel(state -> 10));
    }

    public PowerFlyerBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PowerFlyerBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
            BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;
        }
        return createTickerHelper(type, com.flytech.FlyTech.POWER_FLYER_BE.get(),
                (lvl, pos, st, be) -> ((PowerFlyerBlockEntity) be).serverTick());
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
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PowerFlyerBlockEntity be) {
            if (!be.checkAccess(player)) return InteractionResult.FAIL;
            if (player.isShiftKeyDown()) {
                be.toggleCrossDimension();
                player.displayClientMessage(Component.translatable("msg.flytech.power_cross",
                        be.isCrossDimension() ? "ON" : "OFF"), true);
            } else {
                player.displayClientMessage(Component.translatable("msg.flytech.power_status",
                        be.isOnline() ? "✔" : "✘",
                        String.format("%.0f", be.getStoredPower()),
                        String.format("%.0f", be.getLastDraw()),
                        String.format("%.0f", be.getLastTransfer()),
                        Integer.toString(be.getLastTargets())), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override
    public java.util.List<net.minecraft.world.item.ItemStack> getDrops(BlockState state, net.minecraft.world.level.storage.loot.LootParams.Builder params) {
        return FleetBlock.keep(super.getDrops(state, params), params);
    }
}
