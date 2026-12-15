package dev.soulvoid.terravasta;

import java.nio.file.Path;

import com.mojang.serialization.Codec;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.ChunkDataEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.registries.DeferredRegister;

import dev.soulvoid.terravasta.net.TvClientState;
import dev.soulvoid.terravasta.net.TvNetwork;
import dev.soulvoid.terravasta.net.WorldInfo;
import dev.soulvoid.terravasta.platform.Platform;
import dev.soulvoid.terravasta.worldgen.TerrainDensity;

@Mod(TerraVasta.MOD_ID)
public final class TerraVastaForge implements Platform {

    private static final DeferredRegister<Codec<? extends DensityFunction>> DENSITY_TYPES =
        DeferredRegister.create(Registries.DENSITY_FUNCTION_TYPE, TerraVasta.MOD_ID);

    static {
        DENSITY_TYPES.register("terrain", () -> TerrainDensity.CODEC.codec());
    }

    private static final String PROTOCOL = "1";
    // optional on both sides: vanilla clients / servers without the mod still connect
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(TerraVasta.id("main"), () -> PROTOCOL,
        NetworkRegistry.acceptMissingOr(PROTOCOL), NetworkRegistry.acceptMissingOr(PROTOCOL));

    public TerraVastaForge() {
        TerraVasta.init(this);
        final IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        DENSITY_TYPES.register(modBus);
        CHANNEL.messageBuilder(WorldInfo.class, 0, NetworkDirection.PLAY_TO_CLIENT)
            .encoder(WorldInfo::write)
            .decoder(WorldInfo::read)
            .consumerMainThread((info, ctx) -> TvClientState.accept(info))
            .add();
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> send(e.getEntity()));
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> send(e.getEntity()));
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e) -> send(e.getEntity()));
        if (FMLEnvironment.dist == Dist.CLIENT)
            dev.soulvoid.terravasta.client.TerraVastaForgeClient.init(modBus);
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
        return ModList.get().isLoaded(modId);
    }

    @Override
    public Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public void sendWorldInfo(final ServerPlayer player, final WorldInfo info) {
        if (player.connection != null && CHANNEL.isRemotePresent(player.connection.connection))
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), info);
    }

    @Override
    public void deltaChunkLoaded(final ServerLevel level, final LevelChunk chunk, final CompoundTag tag) {
        if (tag.contains("ForgeCaps"))
            chunk.readCapsFromNBT(tag.getCompound("ForgeCaps"));
        MinecraftForge.EVENT_BUS.post(new ChunkDataEvent.Load(chunk, tag, ChunkStatus.ChunkType.LEVELCHUNK));
    }
}
