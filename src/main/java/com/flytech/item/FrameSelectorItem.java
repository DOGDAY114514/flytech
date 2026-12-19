package com.flytech.item;

import com.flytech.logic.FlyerSelection;
import com.flytech.blockentity.MeFlyerBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 飞行框选器。
 *
 * <p>右键点方块：第一次记 A、第二次记 B，之后每次右键改"搭建高度"；
 * 潜行右键任意一台 ME 飞行器打开搭建台；潜行右键其它方块清空框选。</p>
 */
public class FrameSelectorItem extends Item {

    public FrameSelectorItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(net.minecraft.world.item.ItemStack stack, TooltipContext context,
            java.util.List<Component> lines, net.minecraft.world.item.TooltipFlag flag) {
        lines.add(Component.translatable("item.flytech.frame_selector.desc").withStyle(net.minecraft.ChatFormatting.GRAY));
        lines.add(Component.translatable("item.flytech.frame_selector.monitor").withStyle(net.minecraft.ChatFormatting.AQUA));
    }

    @Override
    public InteractionResult onItemUseFirst(net.minecraft.world.item.ItemStack stack, UseOnContext context) {
        // Select the container itself before vanilla can open its menu.
        return useOn(context);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        BlockPos pos = context.getClickedPos();
        BlockState state = level.getBlockState(pos);

        if (player.isShiftKeyDown()) {
            if (state.getBlock() instanceof com.flytech.block.MeFlyerBlock) {
                // Sneaking with an item can bypass the block interaction entirely.
                if (!level.isClientSide && level.getBlockEntity(pos) instanceof MeFlyerBlockEntity flyer
                        && flyer.checkAccess(player)) {
                    player.openMenu(flyer, pos);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            if (!level.isClientSide()) {
                FlyerSelection.clear(player);
                player.displayClientMessage(Component.translatable("msg.flytech.selector_cleared"), true);
            }
            return InteractionResult.SUCCESS;
        }

        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }

        int result = FlyerSelection.select(player, pos);
        FlyerSelection.Selection sel = FlyerSelection.get(player);
        if (result == FlyerSelection.RESULT_A) {
            player.displayClientMessage(Component.translatable("msg.flytech.selector_one", pos.getX(), pos.getY(), pos.getZ()), true);
        } else if (result == FlyerSelection.RESULT_B && sel != null && sel.hasB()) {
            int width = Math.abs(sel.b().getX() - sel.a().getX()) + 1;
            int depth = Math.abs(sel.b().getZ() - sel.a().getZ()) + 1;
            player.displayClientMessage(
                    Component.translatable("msg.flytech.selector_two", width, depth, sel.buildY()), true);
        } else {
            player.displayClientMessage(Component.translatable("msg.flytech.selector_height", pos.getY()), true);
        }
        return InteractionResult.SUCCESS;
    }
}
