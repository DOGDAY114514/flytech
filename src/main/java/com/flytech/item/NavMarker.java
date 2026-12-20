package com.flytech.item;

import com.flytech.logic.Bridge;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

public final class NavMarker extends Item {
    public NavMarker() { super(new Properties().stacksTo(1)); }
    @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        if (context.getPlayer() instanceof ServerPlayer p) Bridge.mark(p,context.getClickedPos().above());
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }
    @Override public InteractionResultHolder<ItemStack> use(Level l, Player p, InteractionHand hand) {
        if (p instanceof ServerPlayer sp) Bridge.mark(sp,p.getVehicle()==null?p.blockPosition():p.getVehicle().blockPosition());
        return InteractionResultHolder.sidedSuccess(p.getItemInHand(hand),l.isClientSide);
    }
}
