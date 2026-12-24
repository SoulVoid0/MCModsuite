package dev.soulvoid.terravasta.worldgen;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;

/**
 * Per-thread state while a Terra Vasta chunk samples its biomes. Only the sections around the surface get the full
 * 4x4x4 climate lookup; deep rock takes one sample per section and the open sky reuses the top of the surface band.
 */
public final class BiomeBand {
    public static final ThreadLocal<BiomeBand> CURRENT = new ThreadLocal<>();

    public final int lowSection;
    public final int highSection;
    @SuppressWarnings("unchecked")
    public final Holder<Biome>[] top = new Holder[16];

    /** The tunnels under a city in this chunk ({@code TerrainModel.tunnels}) and their biome; null without any. */
    public long[] tunnels;
    public Holder<Biome> tunnelBiome;

    /** Whether the biome cell lies in a tunnel. */
    public boolean tunnel(final int qx, final int qy, final int qz) {
        final long rows = tunnels[(qz & 3) << 2 | (qx & 3)];
        return rows != dev.soulvoid.terravasta.core.terrain.TerrainModel.NO_TUNNEL && qy >= (int) (rows >> 32) && qy <= (int) rows;
    }

    public BiomeBand(final int lowSection, final int highSection) {
        this.lowSection = lowSection;
        this.highSection = highSection;
    }
}
