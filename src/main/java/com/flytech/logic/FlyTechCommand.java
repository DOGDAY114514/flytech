package com.flytech.logic;

import com.mojang.brigadier.CommandDispatcher;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** /flytech 调试命令。 */
public final class FlyTechCommand {

    private FlyTechCommand() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(Commands.literal("flytech")
                .then(Commands.literal("info").executes(ctx -> info(ctx.getSource())))
                .then(Commands.literal("layers").executes(ctx -> layers(ctx.getSource())))
                .then(Commands.literal("clear").executes(ctx -> clear(ctx.getSource())))
                .then(Commands.literal("selftest").requires(source -> source.hasPermission(2))
                        .executes(ctx -> selftest(ctx.getSource()))));
    }

    private static int info(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("需要玩家执行"));
            return 0;
        }
        ServerLevel level = (ServerLevel) player.level();
        boolean shielded = FlyerRegistry.isShielded(level, player.getX(), player.getY(), player.getZ());
        FlyerSelection.Selection selection = FlyerSelection.get(player);
        String selected = selection == null
                ? "无"
                : selection.a().toShortString()
                        + (selection.hasB() ? " -> " + selection.b().toShortString() : " (还没选 B)")
                        + "  搭建高度=" + selection.buildY();
        source.sendSuccess(() -> Component.literal("[飞天科技] 飞行器=" + FlyerRegistry.flyerCount(level)
                + "  在保护罩内=" + (shielded ? "是" : "否") + "  框选=" + selected), false);
        return 1;
    }

    private static int layers(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        java.util.List<String> lines = FlyerRegistry.layerSummary(level);
        if (lines.isEmpty()) {
            source.sendSuccess(() -> Component.literal("[飞天科技] 当前维度还没有飞行器层。"), false);
            return 1;
        }
        source.sendSuccess(() -> Component.literal("[飞天科技] " + level.dimension().location()
                + " 共 " + lines.size() + " 层："), false);
        for (String line : lines) {
            source.sendSuccess(() -> Component.literal("  " + line), false);
        }
        return 1;
    }

    private static int clear(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("需要玩家执行"));
            return 0;
        }
        FlyerSelection.clear(player);
        source.sendSuccess(() -> Component.literal("[飞天科技] 已清除框选。"), false);
        return 1;
    }

    private static int selftest(CommandSourceStack source) {
        FlyTechSelfTest.requestRun(source.getServer());
        source.sendSuccess(() -> Component.literal("[飞天科技] 自测将在下一个 tick 开始（需要干净的空地：0,100 与 300,40 附近）。"), false);
        return 1;
    }
}
