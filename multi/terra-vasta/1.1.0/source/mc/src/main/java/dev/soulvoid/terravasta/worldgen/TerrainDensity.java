package dev.soulvoid.terravasta.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import dev.soulvoid.terravasta.core.terrain.Column;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.core.terrain.TerrainSettings;

/**
 * Density function {@code terravasta:terrain}. One type for all router outputs (terrain density and the six climate
 * parameters), all backed by the same {@link TerrainModel}. The model's seed comes from the world seed through
 * {@code seed_noise}: Minecraft hands every density function a seeded copy of the noises it references, and the
 * seed is derived from that copy.
 */
public record TerrainDensity(Output output, TerrainSettings settings, DensityFunction.NoiseHolder seedNoise, TerrainModel model)
    implements DensityFunction {

    public enum Output implements StringRepresentable {
        FINAL("final"), INITIAL("initial"), TEMPERATURE("temperature"), VEGETATION("vegetation"), CONTINENTS("continents"),
        EROSION("erosion"), RIDGES("ridges"), DEPTH("depth"), SURFACE("surface");

        public static final Codec<Output> CODEC = StringRepresentable.fromEnum(Output::values);
        private final String name;

        Output(final String name) { this.name = name; }

        @Override
        public String getSerializedName() { return name; }
    }

    private static final TerrainSettings D = TerrainSettings.DEFAULT;

    public static final MapCodec<TerrainSettings> SETTINGS_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        Codec.INT.optionalFieldOf("sea_level", D.seaLevel()).forGetter(TerrainSettings::seaLevel),
        Codec.INT.optionalFieldOf("min_y", D.minY()).forGetter(TerrainSettings::minY),
        Codec.INT.optionalFieldOf("max_y", D.maxY()).forGetter(TerrainSettings::maxY),
        Codec.intRange(1024, 1 << 20).optionalFieldOf("continent_period", D.continentPeriod()).forGetter(TerrainSettings::continentPeriod),
        Codec.floatRange(16f, 30000f).optionalFieldOf("ocean_depth", D.oceanDepth()).forGetter(TerrainSettings::oceanDepth),
        Codec.floatRange(0f, 60000f).optionalFieldOf("mountain_height", D.mountainHeight()).forGetter(TerrainSettings::mountainHeight),
        Codec.floatRange(0.05f, 16f).optionalFieldOf("biome_scale", D.biomeScale()).forGetter(TerrainSettings::biomeScale),
        Codec.floatRange(-1f, 1f).optionalFieldOf("land_bias", D.landBias()).forGetter(TerrainSettings::landBias),
        Codec.BOOL.optionalFieldOf("caves", D.caves()).forGetter(TerrainSettings::caves),
        Codec.intRange(1, 16).optionalFieldOf("mountain_scale", D.mountainScale()).forGetter(TerrainSettings::mountainScale),
        Codec.intRange(1, 2).optionalFieldOf("shape", D.shape()).forGetter(TerrainSettings::shape)
    ).apply(i, TerrainSettings::new));

    public static final MapCodec<TerrainDensity> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        Output.CODEC.fieldOf("output").forGetter(TerrainDensity::output),
        SETTINGS_CODEC.forGetter(TerrainDensity::settings),
        NoiseHolder.CODEC.fieldOf("seed_noise").forGetter(TerrainDensity::seedNoise)
    ).apply(i, (o, s, n) -> new TerrainDensity(o, s, n, null)));

    public static final KeyDispatchDataCodec<TerrainDensity> CODEC = KeyDispatchDataCodec.of(MAP_CODEC);

    /** Seed derived from the seeded noise (deterministic for a world seed). */
    /** The world's positional random while RandomState wires the noise router (see RandomStateSeedMixin). */
    public static final ThreadLocal<net.minecraft.world.level.levelgen.PositionalRandomFactory> WIRING = new ThreadLocal<>();

    /** Terrain seed of a world: from our own copy of the seed noise when the world random is known, else from vanilla's. */
    private long seedOf(final NormalNoise noise) {
        final net.minecraft.world.level.levelgen.PositionalRandomFactory f = WIRING.get();
        final java.util.Optional<net.minecraft.resources.ResourceKey<NormalNoise.NoiseParameters>> key = seedNoise.noiseData().unwrapKey();
        if (f != null && key.isPresent())
            return deriveSeed(new LegacySeedNoise(f.fromHashOf(key.get().location())));
        return deriveSeed(noise);
    }

    static long deriveSeed(final LegacySeedNoise noise) {
        long h = 0x9E3779B97F4A7C15L;
        final double[][] pts = {{0.5, 0.25, 0.125}, {-1234.5, 77.25, 9876.125}, {31.0, -5.5, -444.75}};
        for (final double[] p : pts) {
            h ^= Double.doubleToLongBits(noise.getValue(p[0], p[1], p[2]));
            h *= 0xBF58476D1CE4E5B9L;
            h ^= h >>> 31;
        }
        return h;
    }

    static long deriveSeed(final NormalNoise noise) {
        long h = 0x9E3779B97F4A7C15L;
        final double[][] pts = {{0.5, 0.25, 0.125}, {-1234.5, 77.25, 9876.125}, {31.0, -5.5, -444.75}};
        for (final double[] p : pts) {
            h ^= Double.doubleToLongBits(noise.getValue(p[0], p[1], p[2]));
            h *= 0xBF58476D1CE4E5B9L;
            h ^= h >>> 31;
        }
        return h;
    }

//#if MC >= 260200
    @Override
    public DensityFunction mapChildren(final Visitor visitor) {
        final NoiseHolder seeded = visitor.visitNoise(seedNoise);
        if (seeded != seedNoise && seeded.noise() != null)
            return new TerrainDensity(output, settings, seeded, TerrainModel.get(seedOf(seeded.noise()), settings));
        return this;
    }
//#else
//$$    @Override
//$$    public DensityFunction mapAll(final Visitor visitor) {
//$$        final NoiseHolder seeded = visitor.visitNoise(seedNoise);
//$$        if (seeded != seedNoise && seeded.noise() != null) {
//$$            return visitor.apply(new TerrainDensity(output, settings, seeded, TerrainModel.get(seedOf(seeded.noise()), settings)));
//$$        }
//$$        return visitor.apply(this);
//$$    }
//#endif

    @Override
    public double compute(final FunctionContext ctx) {
        final TerrainModel m = model;
        if (m == null)
            return output == Output.FINAL || output == Output.INITIAL ? -1.0 : 0.0;
        final int x = ctx.blockX(), y = ctx.blockY(), z = ctx.blockZ();
        switch (output) {
            case FINAL: return m.density(x, y, z);
            case INITIAL: return m.initialDensity(x, y, z);
            default: break;
        }
        final Column c = m.column(x, z);
        switch (output) {
            case TEMPERATURE: return c.temperature;
            case VEGETATION: return c.humidity;
            case CONTINENTS: return c.continentalness;
            case EROSION: return c.erosion;
            case RIDGES: return c.weirdness;
            case DEPTH: return Math.max(-40.0, Math.min(40.0, (c.height - y) / 128.0));
            case SURFACE: {
                // preliminary surface level: the top of the solid noise cell under the surface (as find_top_surface gives)
                final int below = (int) Math.ceil(c.height - 3.125) - 1;
                final int minY = settings.minY();
                return minY + Math.floorDiv(below - minY, 8) * 8;
            }
            default: return 0.0;
        }
    }

    @Override
    public void fillArray(final double[] array, final ContextProvider provider) {
        provider.fillAllDirectly(array, this);
    }

    @Override
    public double minValue() {
        if (output == Output.SURFACE)
            return settings.minY();
        return output == Output.DEPTH ? -40.0 : (output == Output.FINAL || output == Output.INITIAL ? -64.0 : -2.0);
    }

    @Override
    public double maxValue() {
        if (output == Output.SURFACE)
            return settings.maxY();
        return output == Output.DEPTH ? 40.0 : (output == Output.FINAL || output == Output.INITIAL ? 64.0 : 2.0);
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return CODEC;
    }
}
