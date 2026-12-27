package com.scp999;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Клиент -> сервер: Shift + ПКМ, пока SCP-999 на руках. */
public record ReleasePacket(int entityId) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<ReleasePacket> TYPE =
            new CustomPacketPayload.Type<>(Scp999Mod.id("release"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ReleasePacket> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, ReleasePacket::entityId, ReleasePacket::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
