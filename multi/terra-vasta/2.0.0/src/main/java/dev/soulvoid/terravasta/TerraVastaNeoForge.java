package dev.soulvoid.terravasta;

import java.nio.file.Path;


import com.mojang.serialization.MapCodec;




import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;

import net.minecraft.world.level.chunk.status.ChunkType;




import net.minecraft.world.level.levelgen.DensityFunction;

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

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import net.neoforged.neoforge.registries.DeferredRegister;

import dev.soulvoid.terravasta.net.TvClientState;
import dev.soulvoid.terravasta.net.TvNetwork;
import dev.soulvoid.terravasta.net.WorldInfo;
import dev.soulvoid.terravasta.platform.Platform;
import dev.soulvoid.terravasta.worldgen.TerrainDensity;

@Mod(TerraVasta.MOD_ID)
public final class TerraVastaNeoForge implements Platform {


    private static final DeferredRegister<MapCodec<? extends DensityFunction>> DENSITY_TYPES =
        DeferredRegister.create(Registries.DENSITY_FUNCTION_TYPE, TerraVasta.MOD_ID);

    private static final DeferredRegister<net.minecraft.world.level.levelgen.structure.StructureType<?>> STRUCTURE_TYPES =
        DeferredRegister.create(Registries.STRUCTURE_TYPE, TerraVasta.MOD_ID);

    static {
        DENSITY_TYPES.register("terrain", () -> TerrainDensity.MAP_CODEC);
        STRUCTURE_TYPES.register("abandoned_city", () -> dev.soulvoid.terravasta.worldgen.CityStructure.TYPE);
    }


























    public TerraVastaNeoForge(final IEventBus modBus, final ModContainer container) {
        TerraVasta.init(this);
        DENSITY_TYPES.register(modBus);
        dev.soulvoid.terravasta.paint.TvContent.register(modBus);
        STRUCTURE_TYPES.register(modBus);

        modBus.addListener(RegisterPayloadHandlersEvent.class, e -> {
            // optional: vanilla clients / servers without the mod still connect
            final var r = e.registrar("1").optional();
            r.playToClient(WorldInfo.TYPE, WorldInfo.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> TvClientState.accept(payload)));
            r.playToClient(dev.soulvoid.terravasta.net.WeatherPayload.TYPE, dev.soulvoid.terravasta.net.WeatherPayload.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> TvClientState.accept(payload)));
            r.playToClient(dev.soulvoid.terravasta.net.FarBuildsPayload.TYPE, dev.soulvoid.terravasta.net.FarBuildsPayload.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> dev.soulvoid.terravasta.net.TvClientBuilds.accept(payload)));
        });







        NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.server.ServerStoppedEvent.class, e -> dev.soulvoid.terravasta.core.terrain.TerrainModel.forget());
        NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.tick.ServerTickEvent.Post.class, e -> {
            for (final ServerLevel level : e.getServer().getAllLevels()) {
                dev.soulvoid.terravasta.weather.WeatherClock.tick(level);
                dev.soulvoid.terravasta.worldgen.Heading.tick(level);
                dev.soulvoid.terravasta.worldgen.LakeLife.tick(level);
            }
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, e -> {
            send(e.getEntity());
            if (e.getEntity() instanceof ServerPlayer sp)
                dev.soulvoid.terravasta.worldgen.TvSpawn.face(sp);
        });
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

        if (player.connection != null && player.connection.hasChannel(WorldInfo.TYPE))
            PacketDistributor.sendToPlayer(player, info);




    }

    @Override
    public void sendWeather(final ServerPlayer player, final dev.soulvoid.terravasta.net.WeatherPayload weather) {
        if (player.connection != null && player.connection.hasChannel(dev.soulvoid.terravasta.net.WeatherPayload.TYPE))
            PacketDistributor.sendToPlayer(player, weather);
    }

    @Override
    public void sendFarBuilds(final ServerPlayer player, final dev.soulvoid.terravasta.net.FarBuildsPayload builds) {

        if (player.connection != null && player.connection.hasChannel(dev.soulvoid.terravasta.net.FarBuildsPayload.TYPE))
            PacketDistributor.sendToPlayer(player, builds);

    }

    @Override
    public void deltaChunkLoaded(final ServerLevel level, final LevelChunk chunk, final CompoundTag tag) {



        if (tag.contains(AttachmentHolder.ATTACHMENTS_NBT_KEY, Tag.TAG_COMPOUND))
            chunk.readAttachmentsFromNBT(level.registryAccess(), tag.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY));












        NeoForge.EVENT_BUS.post(new ChunkDataEvent.Load(chunk, tag, ChunkType.LEVELCHUNK));



    }
}
