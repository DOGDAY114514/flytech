package com.flytech.net;

import com.flytech.logic.Console;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record FleetPacket(CompoundTag data) implements CustomPacketPayload {
    public static final Type<FleetPacket> TYPE=new Type<>(ResourceLocation.parse("flytech:console"));
    public static final StreamCodec<FriendlyByteBuf,FleetPacket> CODEC=StreamCodec.of(
            (buf,p)->buf.writeNbt(p.data),buf->new FleetPacket(buf.readNbt()));
    public Type<FleetPacket> type() { return TYPE; }
    public static void handle(FleetPacket p,IPayloadContext ctx) {
        ctx.enqueueWork(()->com.flytech.client.FleetScreen.accept(p.data));
    }
    public record Request(String text) implements CustomPacketPayload {
        public static final Type<Request> TYPE=new Type<>(ResourceLocation.parse("flytech:action"));
        public static final StreamCodec<FriendlyByteBuf,Request> CODEC=StreamCodec.of(
                (b,p)->b.writeUtf(p.text,256),b->new Request(b.readUtf(256)));
        public Type<Request> type() { return TYPE; }
        public static void handle(Request p,IPayloadContext ctx) {
            ctx.enqueueWork(()->{if (ctx.player() instanceof ServerPlayer sp) Console.act(sp,p.text);});
        }
    }
}
