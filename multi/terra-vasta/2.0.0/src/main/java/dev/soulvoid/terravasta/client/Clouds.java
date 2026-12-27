package dev.soulvoid.terravasta.client;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import dev.soulvoid.terravasta.client.gl.GlState;

import dev.soulvoid.terravasta.client.gl.Gl;
import dev.soulvoid.terravasta.client.gl.Program;
import dev.soulvoid.terravasta.core.weather.WeatherField;

/**
 * Blocky volumetric clouds. The weather field is baked into three nested column grids on the GPU (32, 128 and 512
 * block columns, 256 x 256 each, centred on the camera); clouds.fsh then marches the view ray through a voxel grid
 * over those columns.
 */
public final class Clouds {

    public static final int N = 256;
    public static final int[] CELL = {32, 128, 512};
    public static final float VOXEL_Y = 32f;
    public static final float MAX_TOP = 120f + 1500f + 900f + 32f;

    private int tex = -1, fbo;
    private Program gen;
    private int frame;
    public final int[] originX = new int[3], originZ = new int[3];

    /** Climate grid points a side in weather.glsl: enough for the widest column grid, wherever the camera is in its cell. */
    private static final int BIAS_N = 10;
    private static final float[] BIAS = new float[BIAS_N * BIAS_N];

    /** Uniforms of weather.glsl. */
    public static void weatherUniforms(final Program p, final WeatherField f, final double t, final double camX, final double camZ,
                                       final float rain, final float thunder, final boolean showers) {
        final double ox = f.windX() * t, oz = f.windZ() * t;
        final double ox2 = ox * 1.6, oz2 = oz * 1.6;
        final double c1 = Math.ceil(ox), c2 = Math.ceil(oz), c3 = Math.ceil(ox2), c4 = Math.ceil(oz2);
        p.ui("uWeatherSeed", f.seed());
        p.i4("uWindI", (int) c1, (int) c2, (int) c3, (int) c4);
        p.f4("uWindF", (float) (c1 - ox), (float) (c2 - oz), (float) (c3 - ox2), (float) (c4 - oz2));
        final float rt = WeatherField.rainThreshold(rain, thunder, showers);
        p.f2("uWeatherT", WeatherField.cloudThreshold(rain, thunder), rt);
        // what the climate adds, at the grid points around the camera
        final int gx = ((int) Math.floor(camX) >> WeatherField.GRID_SHIFT) - BIAS_N / 2 + 1, gz = ((int) Math.floor(camZ) >> WeatherField.GRID_SHIFT) - BIAS_N / 2 + 1;
        final float a = WeatherField.afternoon(t);
        for (int i = 0; i < BIAS_N * BIAS_N; i++)
            BIAS[i] = f.bias(gx + i % BIAS_N, gz + i / BIAS_N, a);
        p.i2("uBiasO", gx, gz).fa("uBias", BIAS);
    }

    /** Bakes the column grids around the camera for this frame's wind offset. */
    public void update(final WeatherField f, final double clock, final float rain, final float thunder,
                       final boolean showers, final double camX, final double camZ) {
        if (tex < 0) {
            tex = GL11.glGenTextures();
            GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, tex);
            GL12.glTexImage3D(GL30.GL_TEXTURE_2D_ARRAY, 0, GL30.GL_RG16F, N, N, 3, 0, GL30.GL_RG, GL11.GL_FLOAT, (java.nio.ByteBuffer) null);
            GL11.glTexParameteri(GL30.GL_TEXTURE_2D_ARRAY, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL30.GL_TEXTURE_2D_ARRAY, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, 0);
            fbo = GlState.genFramebuffer();
            gen = new Program("cloudgen", "fullscreen.vsh", "cloudgen.fsh");
        }
        GlState.bindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
        GlState.viewport(0, 0, N, N);
        GlState.depthTest(false);
        GlState.blend(false);
        gen.use();
        weatherUniforms(gen, f, clock, camX, camZ, rain, thunder, showers);
        for (int L = 0; L < 3; L++) {
            // the two coarse grids move so little in a frame that each is baked every other frame
            if (L > 0 && frame > 1 && (frame + L & 1) != 0)
                continue;
            final int c = CELL[L];
            originX[L] = Math.floorDiv((int) Math.floor(camX), c) * c - N / 2 * c;
            originZ[L] = Math.floorDiv((int) Math.floor(camZ), c) * c - N / 2 * c;
            GL30.glFramebufferTextureLayer(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, tex, 0, L);
            GL20.glDrawBuffers(new int[] {GL30.GL_COLOR_ATTACHMENT0});
            gen.i2("uOrigin", originX[L], originZ[L]).i("uCell", c);
            Gl.fullscreen();
        }
        frame++;
    }

    /** Uniforms of clouds.fsh that come from the grids. */
    public void gridUniforms(final Program p, final int unit, final double camX, final double camZ) {
        Gl.bindArray(unit, tex);
        p.i("uCloudTex", unit).i("uCloudN", N).f("uVoxY", VOXEL_Y).f("uMaxTop", MAX_TOP);
        for (int L = 0; L < 3; L++) {
            p.f("uCellL[" + L + "]", CELL[L]);
            p.f2("uOffL[" + L + "]", (float) (originX[L] - camX), (float) (originZ[L] - camZ));
        }
    }

    public void free() {
        if (tex >= 0) {
            GL11.glDeleteTextures(tex);
            GlState.deleteFramebuffer(fbo);
            tex = -1;
        }
    }
}
