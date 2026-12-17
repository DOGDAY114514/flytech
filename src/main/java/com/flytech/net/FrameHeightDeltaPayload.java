package com.flytech.net;

import com.flytech.FlyTech;
import com.flytech.logic.FlyerSelection;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 客户端 → 服务端：Shift + 滚轮微调搭建高度（只发增量，服务端负责裁剪与同步）。
 */
public record FrameHeightDeltaPayload(int delta) implements CustomPacketPayload {

    public static final Type<FrameHeightDeltaPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(FlyTech.MOD_ID, "frame_height_delta"));

    public static final StreamCodec<FriendlyByteBuf, FrameHeightDeltaPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, FrameHeightDeltaPayload::delta,
            FrameHeightDeltaPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(FrameHeightDeltaPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (!(player.level() instanceof ServerLevel level)) {
                return;
            }
            FlyerSelection.Selection sel = FlyerSelection.get(player);
            if (sel == null || !sel.hasB()) {
                return;
            }
            int y = Mth.clamp(sel.buildY() + payload.delta(),
                    level.getMinBuildHeight() + 2, level.getMaxBuildHeight() - 2);
            FlyerSelection.setHeight(player, y);
        });
    }
}
