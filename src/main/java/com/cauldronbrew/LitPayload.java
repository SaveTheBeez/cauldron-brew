package com.cauldronbrew;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Tells players which cauldrons are lit, how each looks (looks goes with positions, see CauldronHeat.look) and what colour their liquid
 * is (colorPos and colors go together).
 */
public record LitPayload(List<Long> positions, List<Integer> looks, List<Long> colorPos, List<Integer> colors) implements CustomPacketPayload {
    public static final Type<LitPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CauldronBrew.MOD_ID, "lit"));
    public static final StreamCodec<ByteBuf, LitPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list()), LitPayload::positions,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), LitPayload::looks,
            ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list()), LitPayload::colorPos,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), LitPayload::colors,
            LitPayload::new);

    @Override
    public Type<LitPayload> type() {
        return TYPE;
    }
}
