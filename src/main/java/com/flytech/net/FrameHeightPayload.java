package com.flytech.net;

import com.flytech.FlyTech;
import com.flytech.logic.FlyerSelection;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 客户端 → 服务端：把当前框选的<b>搭建高度</b>改成指定 Y（飞行器搭建台的输入框用）。
 */
public record FrameHeightPayload(BlockPos pos, int y) implements CustomPacketPayload {

    public static final Type<FrameHeightPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(FlyTech.MOD_ID, "frame_height"));

    public static final StreamCodec<FriendlyByteBuf, FrameHeightPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, FrameHeightPayload::pos,
            ByteBufCodecs.VAR_INT, FrameHeightPayload::y,
            FrameHeightPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(FrameHeightPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (!(player.level() instanceof ServerLevel level)) {
                return;
            }
            BlockPos pos = payload.pos();
            if (!(player.containerMenu instanceof com.flytech.menu.FlyerMenu menu)
                    || !menu.getBlockPos().equals(pos) || !menu.stillValid(player)) return;
            if (!level.isLoaded(pos)) {
                return;
            }
            if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 96 * 96) {
                return;
            }
            int y = Mth.clamp(payload.y(), level.getMinBuildHeight() + 2, level.getMaxBuildHeight() - 2);
            if (FlyerSelection.setHeight(player, y)) {
                player.displayClientMessage(Component.translatable("msg.flytech.height_set", y), true);
            }
        });
    }
}
