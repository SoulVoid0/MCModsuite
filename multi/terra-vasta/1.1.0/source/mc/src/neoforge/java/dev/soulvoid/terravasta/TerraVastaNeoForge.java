package dev.soulvoid.terravasta;

import java.nio.file.Path;

//#if MC >= 12005
import com.mojang.serialization.MapCodec;
//#else
//$$import com.mojang.serialization.Codec;
//#endif

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;
//#if MC >= 12005
import net.minecraft.world.level.chunk.status.ChunkType;
//#endif
//#if MC >= 260300
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
//#else
//$$import net.minecraft.world.level.levelgen.DensityFunction;
//#endif
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ChunkDataEvent;
import net.neoforged.neoforge.network.PacketDistributor;
//#if MC >= 12005
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
//#endif
import net.neoforged.neoforge.registries.DeferredRegister;

import dev.soulvoid.terravasta.net.TvClientState;
import dev.soulvoid.terravasta.net.TvNetwork;
import dev.soulvoid.terravasta.net.WorldInfo;
import dev.soulvoid.terravasta.platform.Platform;
import dev.soulvoid.terravasta.worldgen.TerrainDensity;

@Mod(TerraVasta.MOD_ID)
public final class TerraVastaNeoForge implements Platform {

//#if MC >= 12005
    private static final DeferredRegister<MapCodec<? extends DensityFunction>> DENSITY_TYPES =
        DeferredRegister.create(Registries.DENSITY_FUNCTION_TYPE, TerraVasta.MOD_ID);

    static {
        DENSITY_TYPES.register("terrain", () -> TerrainDensity.MAP_CODEC);
    }
//#else
//$$    private static final DeferredRegister<Codec<? extends DensityFunction>> DENSITY_TYPES =
//$$        DeferredRegister.create(Registries.DENSITY_FUNCTION_TYPE, TerraVasta.MOD_ID);
//$$
//$$    static {
//$$        DENSITY_TYPES.register("terrain", () -> TerrainDensity.CODEC.codec());
//$$    }
//$$
//$$    /** NeoForge 20.4 payloads: id() and write() on the payload itself. */
//$$    public record Legacy(WorldInfo info) implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
//$$        static Legacy read(final net.minecraft.network.FriendlyByteBuf b) {
//$$            return new Legacy(WorldInfo.read(b));
//$$        }
//$$
//$$        @Override
//$$        public void write(final net.minecraft.network.FriendlyByteBuf b) {
//$$            info.write(b);
//$$        }
//$$
//$$        @Override
//$$        public net.minecraft.resources.ResourceLocation id() {
//$$            return WorldInfo.ID;
//$$        }
//$$    }
//#endif

    public TerraVastaNeoForge(final IEventBus modBus, final ModContainer container) {
        TerraVasta.init(this);
        DENSITY_TYPES.register(modBus);
//#if MC >= 12005
        modBus.addListener(RegisterPayloadHandlersEvent.class, e -> {
            // optional: vanilla clients / servers without the mod still connect
            final var r = e.registrar("1").optional();
            r.playToClient(WorldInfo.TYPE, WorldInfo.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> TvClientState.accept(payload)));
            r.playToClient(dev.soulvoid.terravasta.net.FarBuildsPayload.TYPE, dev.soulvoid.terravasta.net.FarBuildsPayload.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> dev.soulvoid.terravasta.net.TvClientBuilds.accept(payload)));
        });
//#else
//$$        modBus.addListener(net.neoforged.neoforge.network.event.RegisterPayloadHandlerEvent.class, e ->
//$$            e.registrar(TerraVasta.MOD_ID).versioned("1").optional().play(WorldInfo.ID, Legacy::read,
//$$                h -> h.client((payload, ctx) -> ctx.workHandler().execute(() -> TvClientState.accept(payload.info())))));
//$$        if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient())
//$$            dev.soulvoid.terravasta.client.TerraVastaNeoForgeClient.init(modBus);
//#endif
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, e -> send(e.getEntity()));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerChangedDimensionEvent.class, e -> send(e.getEntity()));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerRespawnEvent.class, e -> send(e.getEntity()));
    }

    private static void send(final net.minecraft.world.entity.player.Player p) {
        if (p instanceof ServerPlayer sp)
            TvNetwork.send(sp);
    }

    @Override
    public String loader() {
        return "neoforge";
    }

    @Override
    public boolean isModLoaded(final String modId) {
        return ModList.get().isLoaded(modId);
    }

    @Override
    public Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public void sendWorldInfo(final ServerPlayer player, final WorldInfo info) {
//#if MC >= 12005
        if (player.connection != null && player.connection.hasChannel(WorldInfo.TYPE))
            PacketDistributor.sendToPlayer(player, info);
//#else
//$$        if (player.connection != null && player.connection.isConnected(WorldInfo.ID))
//$$            PacketDistributor.PLAYER.with(player).send(new Legacy(info));
//#endif
    }

    @Override
    public void sendFarBuilds(final ServerPlayer player, final dev.soulvoid.terravasta.net.FarBuildsPayload builds) {
//#if MC >= 12005
        if (player.connection != null && player.connection.hasChannel(dev.soulvoid.terravasta.net.FarBuildsPayload.TYPE))
            PacketDistributor.sendToPlayer(player, builds);
//#endif
    }

    @Override
    public void deltaChunkLoaded(final ServerLevel level, final LevelChunk chunk, final CompoundTag tag) {
//#if MC >= 12105
        tag.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY).ifPresent(a -> chunk.readAttachmentsFromNBT(level.registryAccess(), a));
//#elseif MC >= 12005
//$$        if (tag.contains(AttachmentHolder.ATTACHMENTS_NBT_KEY, Tag.TAG_COMPOUND))
//$$            chunk.readAttachmentsFromNBT(level.registryAccess(), tag.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY));
//#else
//$$        if (tag.contains(AttachmentHolder.ATTACHMENTS_NBT_KEY, Tag.TAG_COMPOUND))
//$$            chunk.readAttachmentsFromNBT(tag.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY));
//#endif
//#if MC >= 12102
        NeoForge.EVENT_BUS.post(new ChunkDataEvent.Load(chunk,
//#if MC >= 12109
            net.minecraft.world.level.chunk.storage.SerializableChunkData.parse(level, level.palettedContainerFactory(), tag)));
//#else
//$$            net.minecraft.world.level.chunk.storage.SerializableChunkData.parse(level, level.registryAccess(), tag)));
//#endif
//#elseif MC >= 12005
//$$        NeoForge.EVENT_BUS.post(new ChunkDataEvent.Load(chunk, tag, ChunkType.LEVELCHUNK));
//#else
//$$        NeoForge.EVENT_BUS.post(new ChunkDataEvent.Load(chunk, tag, net.minecraft.world.level.chunk.ChunkStatus.ChunkType.LEVELCHUNK));
//#endif
    }
}
