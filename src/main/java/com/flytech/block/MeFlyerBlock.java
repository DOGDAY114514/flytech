package com.flytech.block;

import com.flytech.FlyTech;
import com.flytech.blockentity.MeFlyerBlockEntity;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;

/** ME 飞行器方块：装在 ME 控制器正上方。 */
public class MeFlyerBlock extends BaseEntityBlock {

    public static final MapCodec<MeFlyerBlock> CODEC = simpleCodec(MeFlyerBlock::new);

    public MeFlyerBlock() {
        this(BlockBehaviour.Properties.of()
                .mapColor(MapColor.COLOR_PURPLE)
                .strength(2.5f, 6.0f)
                .sound(SoundType.METAL)
                .noOcclusion()
                .lightLevel(state -> 7));
    }

    public MeFlyerBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        // 方块本体不画模型，由 HoverFlyerRenderer 画悬浮机体 + 螺旋桨
        return RenderShape.INVISIBLE;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MeFlyerBlockEntity(pos, state);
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
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof MeFlyerBlockEntity be) {
            if (!be.checkAccess(player)) return InteractionResult.FAIL;
            if (player.isShiftKeyDown()) {
                // 潜行右键：打开「搭建台」GUI（框选 / 一键搭建 / 看区域大小）
                player.openMenu(be, pos);
            } else {
                player.displayClientMessage(Component.translatable("msg.flytech.flyer_status",
                        be.isAnchored() ? "✔" : "✘", be.getCarried(), be.getTier().displayName()), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override
    public java.util.List<net.minecraft.world.item.ItemStack> getDrops(BlockState state, net.minecraft.world.level.storage.loot.LootParams.Builder params) {
        return FleetBlock.keep(super.getDrops(state, params), params);
    }
}
