package dev.soulvoid.terravasta.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Holder;
import net.minecraft.util.Interval;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.DfRewriteRule;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.synth.Noise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import dev.soulvoid.terravasta.core.terrain.Column;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.core.terrain.TerrainSettings;

/**
 * Density function {@code terravasta:terrain} for the compiled density pipeline (26.3+). One type for all router
 * outputs (terrain density, surface level and the six climate parameters), all backed by one {@link TerrainModel}
 * whose seed comes from the world seed through the seeded {@code seed_noise}.
 */
public record TerrainDensity(Output output, TerrainSettings settings, Holder<NormalNoise> seedNoise) implements DensityFunction {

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
        NormalNoise.CODEC.fieldOf("seed_noise").forGetter(TerrainDensity::seedNoise)
    ).apply(i, TerrainDensity::new));

    /** Seed derived from the seeded noise (deterministic for a world seed). */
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

    @Override
    public DensitySampler compileSampler(final CompileContext context) {
        final net.minecraft.resources.Identifier id = seedNoise.unwrapKey().orElseThrow().identifier();
        final long seed = deriveSeed(new LegacySeedNoise(context.createRandom(id)));
        return new Sampler(this, TerrainModel.get(seed, settings));
    }

    @Override
    public DensityFunction rewriteChildren(final DfRewriteRule rule) {
        return this;
    }

    @Override
    public Interval range() {
        return switch (output) {
            case DEPTH -> Interval.of(-40f, 40f);
            case FINAL, INITIAL -> Interval.of(-64f, 64f);
            case SURFACE -> Interval.of(settings.minY(), settings.maxY());
            default -> Interval.of(-2f, 2f);
        };
    }

    @Override
    public @Axes int domainAxes() {
        return switch (output) {
            case FINAL, INITIAL, DEPTH -> 7;
            default -> 5; // x and z only
        };
    }

    @Override
    public MapCodec<TerrainDensity> codec() {
        return MAP_CODEC;
    }

    /** Compiled form: the model is bound here, so the router keeps one model per world seed. */
    public record Sampler(TerrainDensity function, TerrainModel model) implements DensitySampler {

        @Override
        public float sampleValue(final SamplerContext context, final int x, final int y, final int z) {
            final TerrainModel m = model;
            switch (function.output) {
                case FINAL: return (float) m.density(x, y, z);
                case INITIAL: return (float) m.initialDensity(x, y, z);
                default: break;
            }
            return columnValue(m.column(x, z), y);
        }

        private float columnValue(final Column c, final int y) {
            switch (function.output) {
                case TEMPERATURE: return c.temperature;
                case VEGETATION: return c.humidity;
                case CONTINENTS: return c.continentalness;
                case EROSION: return c.erosion;
                case RIDGES: return c.weirdness;
                case DEPTH: return Math.max(-40f, Math.min(40f, (c.height - y) / 128f));
                case SURFACE: {
                    final int below = (int) Math.ceil(c.height - 3.125f) - 1;
                    final int minY = function.settings.minY();
                    return minY + Math.floorDiv(below - minY, 8) * 8;
                }
                default: return 0f;
            }
        }

        @Override
        public void sampleVolume(final SamplerContext context, final DensityBuffer out, final DensityVolume v) {
            final TerrainModel m = model;
            final boolean perBlock = function.output == Output.FINAL || function.output == Output.INITIAL;
            int index = 0;
            for (int iz = 0; iz < v.sizeZ(); iz++) {
                final int z = v.blockZ(iz);
                for (int ix = 0; ix < v.sizeX(); ix++) {
                    final int x = v.blockX(ix);
                    if (perBlock) {
                        for (int iy = 0; iy < v.sizeY(); iy++)
                            out.set(index++, sampleValue(context, x, v.blockY(iy), z));
                    } else {
                        final Column c = m.column(x, z);
                        for (int iy = 0; iy < v.sizeY(); iy++)
                            out.set(index++, columnValue(c, v.blockY(iy)));
                    }
                }
            }
        }
    }
}
