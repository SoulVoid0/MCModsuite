package dev.soulvoid.terravasta.worldgen;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;

/**
 * The single-octave NormalNoise (firstOctave 0, amplitudes [1.0]) of Minecraft 1.18 - 26.2, exactly as it was, so the
 * Terra Vasta seed derived from it (and with it the whole world) is the same on every Minecraft version.
 */
final class LegacySeedNoise {

    private static final int[][] GRADIENT = {
        {1, 1, 0}, {-1, 1, 0}, {1, -1, 0}, {-1, -1, 0}, {1, 0, 1}, {-1, 0, 1}, {1, 0, -1}, {-1, 0, -1},
        {0, 1, 1}, {0, -1, 1}, {0, 1, -1}, {0, -1, -1}, {1, 1, 0}, {0, -1, 1}, {-1, 1, 0}, {0, -1, -1}};
    private static final double INPUT_FACTOR = 1.0181268882175227;
    private static final double VALUE_FACTOR = 0.16666666666666666 / (0.1 * (1.0 + 1.0 / 1.0));

    private final Improved first, second;

    /** {@code random} = the level's positional random {@code fromHashOf(noise key)}, as RandomState made it. */
    LegacySeedNoise(final RandomSource random) {
        first = new Improved(octave(random));
        second = new Improved(octave(random));
    }

    private static RandomSource octave(final RandomSource random) {
        final PositionalRandomFactory f = random.forkPositional();
        return f.fromHashOf("octave_0");
    }

    double getValue(final double x, final double y, final double z) {
        return (first.noise(wrap(x), wrap(y), wrap(z)) + second.noise(wrap(x * INPUT_FACTOR), wrap(y * INPUT_FACTOR), wrap(z * INPUT_FACTOR)))
            * VALUE_FACTOR;
    }

    private static double wrap(final double v) {
        return v - (double) lfloor(v / 3.3554432E7 + 0.5) * 3.3554432E7;
    }

    private static long lfloor(final double v) {
        final long i = (long) v;
        return v < (double) i ? i - 1L : i;
    }

    private static int floor(final double v) {
        final int i = (int) v;
        return v < (double) i ? i - 1 : i;
    }

    /**
     * Xoroshiro's nextDouble as Mojang's bytecode computes it (53 bits times a float constant widened to double).
     * Forge and NeoForge 26.x recompile Minecraft from decompiled source, where the same line multiplies in float
     * precision; doing it here keeps the seed (and so the world) identical on every loader.
     */
    private static double nextDouble(final RandomSource random) {
        if (random instanceof net.minecraft.world.level.levelgen.XoroshiroRandomSource)
            return (double) (random.nextLong() >>> 11) * (double) 1.110223E-16F;
        return random.nextDouble();
    }

    private static double lerp(final double d, final double a, final double b) {
        return a + d * (b - a);
    }

    private static double smooth(final double t) {
        return t * t * t * (t * (t * 6.0 - 15.0) + 10.0);
    }

    private static final class Improved {
        private final byte[] p = new byte[256];
        private final double xo, yo, zo;

        Improved(final RandomSource random) {
            xo = nextDouble(random) * 256.0;
            yo = nextDouble(random) * 256.0;
            zo = nextDouble(random) * 256.0;
            for (int i = 0; i < 256; i++)
                p[i] = (byte) i;
            for (int k = 0; k < 256; k++) {
                final int j = random.nextInt(256 - k);
                final byte b = p[k];
                p[k] = p[k + j];
                p[k + j] = b;
            }
        }

        private int p(final int i) {
            return p[i & 0xFF] & 0xFF;
        }

        private static double grad(final int g, final double x, final double y, final double z) {
            final int[] v = GRADIENT[g & 15];
            return v[0] * x + v[1] * y + v[2] * z;
        }

        double noise(final double x, final double y, final double z) {
            final double ax = x + xo, ay = y + yo, az = z + zo;
            final int i = floor(ax), j = floor(ay), k = floor(az);
            final double dx = ax - i, dy = ay - j, dz = az - k;
            final int a = p(i), b = p(i + 1);
            final int aa = p(a + j), ab = p(a + j + 1), ba = p(b + j), bb = p(b + j + 1);
            final double d0 = grad(p(aa + k), dx, dy, dz);
            final double d1 = grad(p(ba + k), dx - 1.0, dy, dz);
            final double d2 = grad(p(ab + k), dx, dy - 1.0, dz);
            final double d3 = grad(p(bb + k), dx - 1.0, dy - 1.0, dz);
            final double d4 = grad(p(aa + k + 1), dx, dy, dz - 1.0);
            final double d5 = grad(p(ba + k + 1), dx - 1.0, dy, dz - 1.0);
            final double d6 = grad(p(ab + k + 1), dx, dy - 1.0, dz - 1.0);
            final double d7 = grad(p(bb + k + 1), dx - 1.0, dy - 1.0, dz - 1.0);
            final double sx = smooth(dx), sy = smooth(dy), sz = smooth(dz);
            return lerp(sz, lerp(sy, lerp(sx, d0, d1), lerp(sx, d2, d3)), lerp(sy, lerp(sx, d4, d5), lerp(sx, d6, d7)));
        }
    }
}
