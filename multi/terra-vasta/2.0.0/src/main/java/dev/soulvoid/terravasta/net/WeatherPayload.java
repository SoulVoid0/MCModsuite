package dev.soulvoid.terravasta.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import dev.soulvoid.terravasta.TerraVasta;

/** Server -> client: the weather clock of a dimension, and the time of day it was read at. */
public record WeatherPayload(ResourceLocation dimension, long clock, long day) implements CustomPacketPayload {

    public static final Type<WeatherPayload> TYPE = new Type<>(TerraVasta.id("weather"));
    public static final StreamCodec<FriendlyByteBuf, WeatherPayload> CODEC = CustomPacketPayload.codec((p, b) -> {
        b.writeResourceLocation(p.dimension);
        b.writeVarLong(p.clock);
        b.writeVarLong(p.day);
    }, b -> new WeatherPayload(b.readResourceLocation(), b.readVarLong(), b.readVarLong()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
