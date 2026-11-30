package dev.soulvoid.terravasta.client;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL31;

import dev.soulvoid.terravasta.client.gl.Program;
import dev.soulvoid.terravasta.core.weather.WeatherField;

/** Blocky volumetric clouds from the shared weather field: rings of boxes, plus rain curtains under raining cells. */
public final class Clouds {

    public static final int N = 64;
    public static final int BASE = 32;

    /** Uniforms of weather.glsl. */
    public static void weatherUniforms(final Program p, final WeatherField f, final long gameTime, final float partial,
                                       final float rain, final float thunder, final boolean showers) {
        final double t = gameTime + partial;
        final double ox = f.windX() * t, oz = f.windZ() * t;
        final double ox2 = ox * 1.6, oz2 = oz * 1.6;
        final double c1 = Math.ceil(ox), c2 = Math.ceil(oz), c3 = Math.ceil(ox2), c4 = Math.ceil(oz2);
        p.ui("uWeatherSeed", f.seed());
        p.i4("uWindI", (int) c1, (int) c2, (int) c3, (int) c4);
        p.f4("uWindF", (float) (c1 - ox), (float) (c2 - oz), (float) (c3 - ox2), (float) (c4 - oz2));
        final float rt = WeatherField.rainThreshold(rain, thunder, showers);
        p.f2("uWeatherT", WeatherField.cloudThreshold(rain, thunder), rt);
    }

    /** Draws all rings (cloud boxes first, then the rain curtains). */
    public static void draw(final Program p, final double camX, final double camZ, final int distance) {
        int rings = 1;
        while (rings < 8 && (long) N / 2 * BASE << (rings - 1) < distance)
            rings++;
        final int[] ox = new int[rings], oz = new int[rings];
        for (int L = 0; L < rings; L++) {
            final int c = BASE << L, step = c * 2;
            ox[L] = Math.floorDiv((int) Math.floor(camX), step) * step - N / 2 * c;
            oz[L] = Math.floorDiv((int) Math.floor(camZ), step) * step - N / 2 * c;
        }
        for (int pass = 0; pass < 2; pass++) {
            if (pass == 1)
                GL11.glDepthMask(false);
            for (int L = rings - 1; L >= 0; L--) {
                final int c = BASE << L;
                p.i("uN", N).f("uCellF", c).i2("uOriginW", ox[L], oz[L])
                    .f2("uOriginRel", (float) (ox[L] - camX), (float) (oz[L] - camZ));
                if (L > 0) {
                    final int minI = (ox[L - 1] - ox[L]) / c, minJ = (oz[L - 1] - oz[L]) / c;
                    p.i4("uHole", minI, minJ, minI + N / 2, minJ + N / 2);
                } else {
                    p.i4("uHole", 1, 1, 0, 0);
                }
                if (pass == 0)
                    GL31.glDrawArraysInstanced(GL11.GL_TRIANGLES, 0, 36, N * N);
                else
                    GL31.glDrawArraysInstanced(GL11.GL_TRIANGLES, 36, 24, N * N);
            }
        }
        GL11.glDepthMask(true);
    }

    private Clouds() {}
}
