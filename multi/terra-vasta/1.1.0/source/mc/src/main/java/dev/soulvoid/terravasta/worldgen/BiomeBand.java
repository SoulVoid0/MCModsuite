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

    public BiomeBand(final int lowSection, final int highSection) {
        this.lowSection = lowSection;
        this.highSection = highSection;
    }
}
