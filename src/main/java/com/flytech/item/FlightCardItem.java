package com.flytech.item;

import com.flytech.logic.FlyerTier;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** 升级卡：放进飞行器状态控制器，把整组飞行器提升到对应等级。只能逐级放。 */
public class FlightCardItem extends Item {

    public final FlyerTier tier;

    public FlightCardItem(FlyerTier tier) {
        super(new Item.Properties().stacksTo(1));
        this.tier = tier;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.flytech.flight_card.desc", tier.perRow)
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.flytech.flight_card.desc2")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
