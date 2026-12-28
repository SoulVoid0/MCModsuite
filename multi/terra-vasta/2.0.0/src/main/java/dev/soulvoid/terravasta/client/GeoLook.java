package dev.soulvoid.terravasta.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.Mth;
import net.minecraft.world.level.FoliageColor;
import net.minecraft.world.level.GrassColor;
import net.minecraft.world.level.biome.Biome;

import dev.soulvoid.terravasta.core.terrain.Geo;
import dev.soulvoid.terravasta.worldgen.Habitats;
import dev.soulvoid.terravasta.worldgen.Sky;

/** The colour of grass, leaves and water in planet worlds: from the climate of the place instead of a biome. Any thread. */
public final class GeoLook {

    private record Bound(ClientLevel level, Geo geo, Biome earth) {}

    private static volatile Bound bound = new Bound(null, null, null);

    /** The climate behind the colours of {@code biome}, null if it has colours of its own. */
    // nullable
    private static Geo geo(final Biome biome) {
        final ClientLevel level = Minecraft.getInstance().level;
        Bound b = bound;
        if (b.level != level || b.geo == null) {
            if (level == null)
                return null;
            b = new Bound(level, Sky.geo(level), level.registryAccess().registryOrThrow(Registries.BIOME).get(Habitats.EARTH));
            bound = b;
        }
        // sections are shared between the server and the client of one game, and so is the biome in them
        return b.earth == biome || Habitats.local == biome || VoxyTint.isAsking() ? b.geo : null; // Voxy knows the land by its habitats
    }

    public static int grass(final Biome biome, final double x, final double z) {
        final Geo g = geo(biome);
        return g == null ? biome.getGrassColor(x, z) : VoxyTint.isAsking() ? VoxyTint.marker(0) : grass(g.at(Mth.floor(x), Mth.floor(z)));
    }

    public static int foliage(final Biome biome, final double x, final double z) {
        final Geo g = geo(biome);
        return g == null ? biome.getFoliageColor() : VoxyTint.isAsking() ? VoxyTint.marker(1) : foliage(g.at(Mth.floor(x), Mth.floor(z)));
    }

    public static int water(final Biome biome, final double x, final double z) {
        final Geo g = geo(biome);
        return g == null ? biome.getWaterColor() : VoxyTint.isAsking() ? VoxyTint.marker(2) : water(g.at(Mth.floor(x), Mth.floor(z)).groundC);
    }

    /** Vanilla's 0..1 temperature and wetness for its grass and leaf colours. */
    static float warm(final Geo.At a) {
        return Mth.clamp((a.groundC + 8f) / 36f, 0f, 1f);
    }

    static float wet(final Geo.At a) {
        return Mth.clamp(a.rain / 1800f, 0f, 1f);
    }

    static int grass(final Geo.At a) {
        return GrassColor.get(warm(a), wet(a));
    }

    static int foliage(final Geo.At a) {
        return FoliageColor.get(warm(a), wet(a));
    }

    private static final float[] SEA_C = {-4f, 2f, 12f, 19f, 26f};
    private static final int[] SEA = {0x3938C9, 0x3D57D6, 0x3F76E4, 0x45ADF2, 0x43D5EE}; // vanilla's frozen to warm oceans

    static int water(final float celsius) {
        if (celsius <= SEA_C[0])
            return SEA[0];
        for (int i = 1; i < SEA_C.length; i++)
            if (celsius < SEA_C[i])
                return mix(SEA[i - 1], SEA[i], (celsius - SEA_C[i - 1]) / (SEA_C[i] - SEA_C[i - 1]));
        return SEA[SEA.length - 1];
    }

    private static int mix(final int a, final int b, final float t) {
        int o = 0;
        for (int s = 0; s < 24; s += 8)
            o |= Math.round(Mth.lerp(t, a >> s & 255, b >> s & 255)) << s;
        return o;
    }

    /** Steps the far terrain tells climates apart by. */
    static final int WARM = 20, WET = 8;

    /** The step of a place, blurred by {@code r0}, {@code r1} (0..1, random per cell) so that the steps leave no lines. */
    static int step(final Geo.At a, final float r0, final float r1) {
        return Math.min(WARM - 1, (int) (warm(a) * (WARM - 1) + r0)) * WET + Math.min(WET - 1, (int) (wet(a) * (WET - 1) + r1));
    }

    static int grassOf(final int step) {
        return GrassColor.get(step / WET / (WARM - 1.0), step % WET / (WET - 1.0));
    }

    static int foliageOf(final int step) {
        return FoliageColor.get(step / WET / (WARM - 1.0), step % WET / (WET - 1.0));
    }

    static int waterOf(final int step) {
        return water(step / WET / (WARM - 1f) * 36f - 8f);
    }

    private GeoLook() {}
}
