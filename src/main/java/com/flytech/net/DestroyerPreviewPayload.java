package com.flytech.net;

import com.flytech.FlyTech;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 服务端 → 客户端：破坏器开始/结束预览，让客户端画出红色虚线框。 */
public record DestroyerPreviewPayload(BlockPos pos, int minX, int minY, int minZ,
        int maxX, int maxY, int maxZ, boolean on) implements CustomPacketPayload {

    public static final Type<DestroyerPreviewPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(FlyTech.MOD_ID, "destroyer_preview"));

    public static final StreamCodec<FriendlyByteBuf, DestroyerPreviewPayload> STREAM_CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeBlockPos(v.pos);
                buf.writeVarInt(v.minX);
                buf.writeVarInt(v.minY);
                buf.writeVarInt(v.minZ);
                buf.writeVarInt(v.maxX);
                buf.writeVarInt(v.maxY);
                buf.writeVarInt(v.maxZ);
                buf.writeBoolean(v.on);
            },
            buf -> new DestroyerPreviewPayload(buf.readBlockPos(), buf.readVarInt(), buf.readVarInt(),
                    buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean()));

    public static void handle(DestroyerPreviewPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (payload.on) {
                com.flytech.client.ClientDestroyerPreviews.show(payload);
            } else {
                com.flytech.client.ClientDestroyerPreviews.hide(payload.pos);
            }
        });
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
