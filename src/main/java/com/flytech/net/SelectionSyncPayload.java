package com.flytech.net;

import com.flytech.FlyTech;
import com.flytech.client.ClientSelection;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 服务端 → 客户端：把当前框选（两个角 + 搭建高度）同步给客户端，用来画世界里的虚线框。
 */
public record SelectionSyncPayload(boolean hasA, BlockPos a, boolean hasB, BlockPos b, int buildY)
        implements CustomPacketPayload {

    public static final Type<SelectionSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(FlyTech.MOD_ID, "selection_sync"));

    public static final StreamCodec<FriendlyByteBuf, SelectionSyncPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeBoolean(payload.hasA());
                if (payload.hasA()) {
                    buf.writeBlockPos(payload.a());
                }
                buf.writeBoolean(payload.hasB());
                if (payload.hasB()) {
                    buf.writeBlockPos(payload.b());
                }
                buf.writeVarInt(payload.buildY());
            },
            buf -> {
                boolean hasA = buf.readBoolean();
                BlockPos a = hasA ? buf.readBlockPos() : BlockPos.ZERO;
                boolean hasB = buf.readBoolean();
                BlockPos b = hasB ? buf.readBlockPos() : BlockPos.ZERO;
                return new SelectionSyncPayload(hasA, a, hasB, b, buf.readVarInt());
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SelectionSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientSelection.accept(payload.hasA(), payload.a(), payload.hasB(), payload.b(), payload.buildY()));
    }
}
