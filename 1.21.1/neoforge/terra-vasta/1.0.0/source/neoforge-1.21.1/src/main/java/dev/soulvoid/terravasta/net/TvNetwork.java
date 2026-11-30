package dev.soulvoid.terravasta.net;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import dev.soulvoid.terravasta.Config;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.core.terrain.TerrainSettings;
import dev.soulvoid.terravasta.weather.LocalWeather;
import dev.soulvoid.terravasta.worldgen.TerraWorlds;

public final class TvNetwork {

    public static void register(final RegisterPayloadHandlersEvent event) {
        // optional: vanilla clients / servers without the mod still connect
        final PayloadRegistrar r = event.registrar("1").optional();
        r.playToClient(WorldInfo.TYPE, WorldInfo.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> TvClientState.accept(payload)));
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, e -> send(e.getEntity()));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerChangedDimensionEvent.class, e -> send(e.getEntity()));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerRespawnEvent.class, e -> send(e.getEntity()));
    }

    public static void send(final net.minecraft.world.entity.player.Player p) {
        if (!(p instanceof ServerPlayer player))
            return;
        final ServerLevel level = player.serverLevel();
        final TerrainModel model = TerraWorlds.model(level);
        final boolean share = model != null && (Config.shareSeed() || level.getServer().isSingleplayerOwner(player.getGameProfile()));
        final WorldInfo info = share
            ? new WorldInfo(level.dimension().location(), true, model.seed, model.settings, LocalWeather.enabled())
            : new WorldInfo(level.dimension().location(), false, 0L, TerrainSettings.DEFAULT, false);
        if (player.connection != null && player.connection.hasChannel(WorldInfo.TYPE))
            PacketDistributor.sendToPlayer(player, info);
    }

    private TvNetwork() {}
}
