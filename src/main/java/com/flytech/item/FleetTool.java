package com.flytech.item;

import com.flytech.blockentity.*;
import com.flytech.logic.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

public class FleetTool extends Item {
    private final String chip;
    public FleetTool(String chip) {
        super(new Properties().stacksTo(chip.isEmpty() ? 1 : 16));
        this.chip = chip;
    }
    @Override public InteractionResultHolder<ItemStack> use(Level l, Player p, InteractionHand hand) {
        if (!chip.isEmpty()) return InteractionResultHolder.pass(p.getItemInHand(hand));
        if (p instanceof ServerPlayer sp) {
            if (p.getVehicle() instanceof Flagship) Bridge.openPilot(sp);
            else Console.open(sp,null);
        }
        return InteractionResultHolder.sidedSuccess(p.getItemInHand(hand),l.isClientSide);
    }
    @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext ctx) {
        if (!(ctx.getLevel().getBlockEntity(ctx.getClickedPos()) instanceof OwnedMachine m)) return InteractionResult.PASS;
        if (ctx.getPlayer() instanceof ServerPlayer sp && m.checkAccess(sp)) {
            String msg;
            if (!chip.isEmpty()) {
                if (m instanceof ChunkDestroyerBlockEntity d && (d.isRunning() || d.isPreviewing())) msg = "请先停止采掘";
                else if (m.install(chip)) {
                    if (!sp.isCreative()) stack.shrink(1);
                    msg = "已安装 · " + m.slots();
                } else msg = "插槽已满、重复或精准与时运冲突";
            } else if (sp.isShiftKeyDown()) {
                int id = sp.getPersistentData().getInt("flytechSelected");
                if (!FleetData.allowed(sp.serverLevel(),id,sp) || LayerMover.isMoving(sp.serverLevel())
                        || m.owner() != null && !m.owner().equals(sp.getUUID()) && !sp.hasPermissions(2)
                        || m instanceof ChunkDestroyerBlockEntity d && (d.isRunning() || d.isPreviewing())) msg = "无法改绑，请检查所有权和运行状态";
                else {
                    m.bind(id);
                    msg = "已绑定 #" + id;
                }
            } else {
                Console.open(sp,m);
                return InteractionResult.CONSUME;
            }
            sp.displayClientMessage(Component.literal(msg),true);
        }
        return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
    }
}
