package dev.soulvoid.terravasta.net;

import io.netty.buffer.ByteBuf;

import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import dev.soulvoid.terravasta.TerraVasta;
import dev.soulvoid.terravasta.core.terrain.TerrainSettings;

/** Server -> client: the dimension the player is in uses Terra Vasta terrain with this seed and shape. */
public record WorldInfo(ResourceLocation dimension, boolean terraVasta, long seed, TerrainSettings settings, boolean localWeather)
    implements CustomPacketPayload {

    public static final Type<WorldInfo> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(TerraVasta.MOD_ID, "world_info"));

    private static final StreamCodec<ByteBuf, TerrainSettings> SETTINGS = new StreamCodec<>() {
        @Override
        public TerrainSettings decode(final ByteBuf b) {
            return new TerrainSettings(b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readFloat(), b.readFloat(),
                b.readFloat(), b.readFloat(), b.readBoolean(), b.readInt());
        }

        @Override
        public void encode(final ByteBuf b, final TerrainSettings s) {
            b.writeInt(s.seaLevel()).writeInt(s.minY()).writeInt(s.maxY()).writeInt(s.continentPeriod());
            b.writeFloat(s.oceanDepth()).writeFloat(s.mountainHeight()).writeFloat(s.biomeScale()).writeFloat(s.landBias());
            b.writeBoolean(s.caves()).writeInt(s.mountainScale());
        }
    };

    public static final StreamCodec<ByteBuf, WorldInfo> CODEC = StreamCodec.composite(
        ResourceLocation.STREAM_CODEC, WorldInfo::dimension,
        ByteBufCodecs.BOOL, WorldInfo::terraVasta,
        ByteBufCodecs.VAR_LONG, WorldInfo::seed,
        SETTINGS, WorldInfo::settings,
        ByteBufCodecs.BOOL, WorldInfo::localWeather,
        WorldInfo::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
