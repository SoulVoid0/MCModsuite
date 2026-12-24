package dev.soulvoid.terravasta.client;

import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL33;

import dev.soulvoid.terravasta.TerraVasta;

/**
 * Which of Voxy's pixels lie under the far terrain's ground. Voxy knows nothing of that ground and paints over it, so
 * wherever its land ends, the rock and the caves under it stood there as a wall, and so did the water of a deep sea. Its last step, which puts what it has
 * drawn into the game's picture, also gets the depth of our ground and leaves out what is well below it.
 */
public final class VoxyDepth {

    /** What the step's shader gets: a texture unit and uniform locations that Voxy (0.2.16) does not use there. */
    private static final int UNIT = 12, MATRIX = 10, PARAMS = 11;
    private static final String BEFORE = "out vec4 colour;", POINT = "vec3 point = rev3d(vec3(UV.xy, depth));";

    private static int depth;
    private static float far;
    private static final float[] PROJ_VIEW = new float[16];

    /** The ground and the water of this frame: their depth (log, see common.glsl), and what turns a place seen from the camera into it. */
    static void ground(final int depthTexture, final Matrix4f projView, final float lodFar) {
        depth = depthTexture;
        projView.get(PROJ_VIEW);
        far = lodFar;
    }

    /** There is no ground this frame. */
    static void none() {
        depth = 0;
    }

    /** Voxy's shader `id`, with our test in it if it is the one of the last step. */
    public static String patch(final String id, final String source) {
        if (!id.endsWith("post/blit_texture_depth_cutout.frag"))
            return source;
        if (!source.contains(BEFORE) || !source.contains(POINT)) {
            TerraVasta.LOGGER.warn("[Terra Vasta] this Voxy is not one it knows: what lies under the ground may show where Voxy's land ends");
            return source;
        }
        return source.replace(BEFORE, """
            #ifdef EMIT_COLOUR
            layout(binding = 12) uniform sampler2D tvGround;
            layout(location = 10) uniform mat4 tvProjView;
            layout(location = 11) uniform float tvLogFar; // 0: no far terrain
            bool tvUnder(vec3 p, vec2 at) {
                float d = tvLogFar > 0.0 ? texture(tvGround, at).r : 1.0;
                if (d >= 1.0) return false;
                float g = exp2(d * tvLogFar) - 1.0, w = (tvProjView * vec4(p, 1.0)).w;
                float len = max(length(p), 1.0);
                // how much lower than the ground, about; the cells of the ground grow with distance, so it may be off by more.
                // Under Voxy's own land the ground lies lower (lod.vsh), and what is left out by mistake shows ground
                return (w - g) / max(w, 1.0) * max(abs(p.y), 0.15 * len) > 1.0 + 0.004 * g;
            }
            #endif
            """ + BEFORE).replace(POINT, POINT + """

            #ifdef EMIT_COLOUR
                if (tvUnder(point, UV.xy)) discard;
            #endif
            """);
    }

    /** Voxy's last step is about to draw, with its program in use. */
    public static void uniforms() {
        final boolean on = depth != 0;
        GL20.glUniform1f(PARAMS, on ? (float) (Math.log(far + 1.0) / Math.log(2.0)) : 0f);
        if (!on)
            return;
        GL20.glUniformMatrix4fv(MATRIX, false, PROJ_VIEW);
        final int unit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + UNIT);
        GL33.glBindSampler(UNIT, 0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, depth);
        GL13.glActiveTexture(unit);
    }

    private VoxyDepth() {}
}
