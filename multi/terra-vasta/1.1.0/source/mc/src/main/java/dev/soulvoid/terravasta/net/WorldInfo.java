package dev.soulvoid.terravasta.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
//#if MC >= 12005
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
//#endif

import dev.soulvoid.terravasta.TerraVasta;
import dev.soulvoid.terravasta.core.terrain.TerrainSettings;

/** Server -> client: the dimension the player is in uses Terra Vasta terrain with this seed and shape. */
public record WorldInfo(ResourceLocation dimension, boolean terraVasta, long seed, TerrainSettings settings, boolean localWeather)
//#if MC >= 12005
    implements CustomPacketPayload
//#endif
{

    public static final ResourceLocation ID = TerraVasta.id("world_info");

    public void write(final FriendlyByteBuf b) {
        b.writeResourceLocation(dimension);
        b.writeBoolean(terraVasta);
        b.writeVarLong(seed);
        final TerrainSettings s = settings;
        b.writeInt(s.seaLevel()).writeInt(s.minY()).writeInt(s.maxY()).writeInt(s.continentPeriod());
        b.writeFloat(s.oceanDepth()).writeFloat(s.mountainHeight()).writeFloat(s.biomeScale()).writeFloat(s.landBias());
        b.writeBoolean(s.caves()).writeInt(s.mountainScale());
        b.writeBoolean(localWeather);
        b.writeBoolean(dev.soulvoid.terravasta.TallWorlds.tall());
        b.writeVarInt(s.shape());
    }

    public static WorldInfo read(final FriendlyByteBuf b) {
        final ResourceLocation dim = b.readResourceLocation();
        final boolean tv = b.readBoolean();
        final long seed = b.readVarLong();
        final int sea = b.readInt(), minY = b.readInt(), maxY = b.readInt(), period = b.readInt();
        final float ocean = b.readFloat(), mountains = b.readFloat(), biomes = b.readFloat(), land = b.readFloat();
        final boolean caves = b.readBoolean();
        final int mountainScale = b.readInt();
        final boolean localWeather = b.readBoolean();
        // switch the block position packing right here, on the network thread, before any later packet is decoded
        if (b.isReadable())
            dev.soulvoid.terravasta.TallWorlds.use(b.readBoolean());
        final int shape = b.isReadable() ? b.readVarInt() : 1;
        final TerrainSettings s = new TerrainSettings(sea, minY, maxY, period, ocean, mountains, biomes, land, caves, mountainScale, shape);
        return new WorldInfo(dim, tv, seed, s, localWeather);
    }

//#if MC >= 12005
    public static final Type<WorldInfo> TYPE = new Type<>(ID);
    public static final StreamCodec<FriendlyByteBuf, WorldInfo> CODEC = CustomPacketPayload.codec(WorldInfo::write, WorldInfo::read);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
//#endif
}
