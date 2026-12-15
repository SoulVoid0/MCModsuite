package dev.soulvoid.terravasta.net;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import dev.soulvoid.terravasta.Config;
import dev.soulvoid.terravasta.TerraVasta;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.core.terrain.TerrainSettings;
import dev.soulvoid.terravasta.weather.LocalWeather;
import dev.soulvoid.terravasta.worldgen.TerraWorlds;

/** Tells clients about the world they are in (login, dimension change, respawn). */
public final class TvNetwork {

    public static void send(final ServerPlayer player) {
//#if MC >= 12106
        final ServerLevel level = player.level();
//#else
//#if MC >= 12000
//$$        final ServerLevel level = player.serverLevel();
//#else
//$$        final ServerLevel level = player.getLevel();
//#endif
//#endif
        final TerrainModel model = TerraWorlds.model(level);
//#if MC >= 12109
        final boolean share = model != null && (Config.shareSeed() || level.getServer().isSingleplayerOwner(player.nameAndId()));
//#else
//$$        final boolean share = model != null && (Config.shareSeed() || level.getServer().isSingleplayerOwner(player.getGameProfile()));
//#endif
        final WorldInfo info = share
            ? new WorldInfo(level.dimension().location(), true, model.seed, model.settings, LocalWeather.enabled())
            : new WorldInfo(level.dimension().location(), false, 0L, TerrainSettings.DEFAULT, false);
        TerraVasta.platform().sendWorldInfo(player, info);
        final dev.soulvoid.terravasta.builds.Builds builds = share ? dev.soulvoid.terravasta.builds.Builds.of(level) : null;
        if (builds != null)
            builds.sendTo(player);
    }

    private TvNetwork() {}
}
