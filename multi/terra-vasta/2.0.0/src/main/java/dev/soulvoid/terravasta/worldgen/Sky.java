package dev.soulvoid.terravasta.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;

import dev.soulvoid.terravasta.core.terrain.Geo;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.net.TvClientState;

/** Snow or rain, and whether water freezes, by the climate of the place and its height (planet worlds). Both sides. */
public final class Sky {

    // nullable: worlds with biomes, and levels that say nothing of where they are
    public static Geo geo(final LevelReader level) {
        final TerrainModel m;
        if (level instanceof ServerLevel s)
            m = TerraWorlds.model(s);
        else if (level instanceof WorldGenRegion r)
            m = TerraWorlds.model(r.getLevel());
        else if (level instanceof Level l && l.isClientSide())
            m = TvClientState.model(l.dimension().location());
        else
            m = null;
        return m == null ? null : m.geo();
    }

    /** Replaces Biome#warmEnoughToRain. */
    public static boolean warm(final LevelReader level, final Biome biome, final BlockPos pos) {
        final Geo g = geo(level);
        return g == null ? biome.warmEnoughToRain(pos) : g.thaw(pos.getX(), pos.getY(), pos.getZ()) >= 0f;
    }

    /** Replaces Biome#getPrecipitationAt. */
    public static Biome.Precipitation falls(final LevelReader level, final Biome biome, final BlockPos pos) {
        final Geo g = geo(level);
        if (g == null)
            return biome.getPrecipitationAt(pos);
        return g.thaw(pos.getX(), pos.getY(), pos.getZ()) >= 0f ? Biome.Precipitation.RAIN : Biome.Precipitation.SNOW;
    }

    private Sky() {}
}
