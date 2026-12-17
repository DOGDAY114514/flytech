package com.flytech.net;

import com.flytech.FlyTech;
import com.flytech.blockentity.StatusControllerBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 状态控制器 GUI 的升降指令。
 *
 * <p>{@code targetY == Integer.MIN_VALUE} 表示按 {@code delta} 相对升降；否则是"飞到目标高度"，
 * 服务端用目标高度减去该层当前高度得到实际位移。所有校验（层是否存在、是否越界、能否放置）
 * 都在服务端做，客户端只负责把数字发上来。</p>
 */
public record StatusShiftPayload(BlockPos pos, int delta, int targetY) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<StatusShiftPayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(FlyTech.MOD_ID, "status_shift"));

    public static final StreamCodec<RegistryFriendlyByteBuf, StatusShiftPayload> STREAM_CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC, StatusShiftPayload::pos,
                    ByteBufCodecs.VAR_INT, StatusShiftPayload::delta,
                    ByteBufCodecs.VAR_INT, StatusShiftPayload::targetY,
                    StatusShiftPayload::new);

    /** 自定义步长上限，避免一行数字把整层搬到世界外面。 */
    public static final int MAX_STEP = 512;

    public static void handle(StatusShiftPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (!(player.level() instanceof ServerLevel level)) {
                return;
            }
            BlockPos center = payload.pos();
            if (!(player.containerMenu instanceof com.flytech.menu.StatusControllerMenu menu)
                    || !menu.getBlockPos().equals(center) || !menu.stillValid(player)) return;
            if (player.distanceToSqr(center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5) > 96 * 96) {
                return;
            }
            if (!(level.getBlockEntity(center) instanceof StatusControllerBlockEntity controller)) {
                return;
            }
            if (payload.targetY() != Integer.MIN_VALUE) {
                controller.shiftTo(player, payload.targetY());
            } else {
                controller.shiftBy(player, payload.delta());
            }
        });
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
