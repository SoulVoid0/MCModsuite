package dev.soulvoid.terravasta;

import java.nio.file.Path;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkType;
//#if MC >= 12102
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
//#endif
//#if MC >= 260300
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
//#else
//$$import net.minecraft.world.level.levelgen.DensityFunction;
//#endif
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.ChunkDataEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.SimpleChannel;
import net.minecraftforge.registries.DeferredRegister;

import dev.soulvoid.terravasta.net.TvClientState;
import dev.soulvoid.terravasta.net.TvNetwork;
import dev.soulvoid.terravasta.net.WorldInfo;
import dev.soulvoid.terravasta.platform.Platform;
import dev.soulvoid.terravasta.worldgen.TerrainDensity;

/** Forge 26.x: EventBus 7 (per-event buses), ChannelBuilder networking, SerializableChunkData. */
@Mod(TerraVasta.MOD_ID)
public final class TerraVastaForge implements Platform {

    private static final DeferredRegister<MapCodec<? extends DensityFunction>> DENSITY_TYPES =
        DeferredRegister.create(Registries.DENSITY_FUNCTION_TYPE, TerraVasta.MOD_ID);

    static {
        DENSITY_TYPES.register("terrain", () -> TerrainDensity.MAP_CODEC);
    }

    // optional on both sides: vanilla clients / servers without the mod still connect
    private static final SimpleChannel CHANNEL = ChannelBuilder.named(TerraVasta.id("main")).networkProtocolVersion(1)
        .optional().simpleChannel()
        .messageBuilder(WorldInfo.class, 0)
        .encoder(WorldInfo::write)
        .decoder(WorldInfo::read)
        .consumerMainThread((info, ctx) -> TvClientState.accept(info))
        .add()
        .build();

    public TerraVastaForge(final FMLJavaModLoadingContext context) {
        TerraVasta.init(this);
//#if MC >= 12106
        DENSITY_TYPES.register(context.getModBusGroup());
        PlayerEvent.PlayerLoggedInEvent.BUS.addListener(e -> send(e.getEntity()));
        PlayerEvent.PlayerChangedDimensionEvent.BUS.addListener(e -> send(e.getEntity()));
        PlayerEvent.PlayerRespawnEvent.BUS.addListener(e -> send(e.getEntity()));
        if (FMLEnvironment.dist.isClient())
            dev.soulvoid.terravasta.client.TerraVastaForgeClient.init(context.getModBusGroup());
//#else
//$$        DENSITY_TYPES.register(context.getModEventBus());
//$$        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.NORMAL, false, PlayerEvent.PlayerLoggedInEvent.class, e -> send(e.getEntity()));
//$$        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.NORMAL, false, PlayerEvent.PlayerChangedDimensionEvent.class, e -> send(e.getEntity()));
//$$        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.NORMAL, false, PlayerEvent.PlayerRespawnEvent.class, e -> send(e.getEntity()));
//$$        if (FMLEnvironment.dist.isClient())
//$$            dev.soulvoid.terravasta.client.TerraVastaForgeClient.init(context.getModEventBus());
//#endif
        if (Boolean.getBoolean("terravasta.autotest")) {
            try {
                Class.forName("dev.soulvoid.terravasta.gametest.AutoTestForge").getMethod("init").invoke(null);
            } catch (final ReflectiveOperationException e) {
                TerraVasta.LOGGER.warn("autotest hooks missing", e);
            }
        }
    }

    private static void send(final net.minecraft.world.entity.player.Player p) {
        if (p instanceof ServerPlayer sp)
            TvNetwork.send(sp);
    }

    @Override
    public String loader() {
        return "forge";
    }

    @Override
    public boolean isModLoaded(final String modId) {
//#if MC >= 260100
        return ModList.isLoaded(modId);
//#else
//$$        return ModList.get().isLoaded(modId);
//#endif
    }

    @Override
    public Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public void sendWorldInfo(final ServerPlayer player, final WorldInfo info) {
        if (player.connection != null && CHANNEL.isRemotePresent(player.connection.getConnection()))
            CHANNEL.send(info, PacketDistributor.PLAYER.with(player));
    }

    @Override
    public void deltaChunkLoaded(final ServerLevel level, final LevelChunk chunk, final CompoundTag tag) {
//#if MC < 12102
//$$        if (tag.contains("ForgeCaps", net.minecraft.nbt.Tag.TAG_COMPOUND))
//$$            chunk.readCapsFromNBT(level.registryAccess(), tag.getCompound("ForgeCaps"));
//#endif
//#if MC >= 12106
        ChunkDataEvent.Load.BUS.post(new ChunkDataEvent.Load(chunk,
//#else
//$$        net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new ChunkDataEvent.Load(chunk,
//#endif
//#if MC >= 12109
            SerializableChunkData.parse(level, level.palettedContainerFactory(), tag),
//#elseif MC >= 12102
//$$            SerializableChunkData.parse(level, level.registryAccess(), tag),
//#else
//$$            tag,
//#endif
            ChunkType.LEVELCHUNK));
    }
}
