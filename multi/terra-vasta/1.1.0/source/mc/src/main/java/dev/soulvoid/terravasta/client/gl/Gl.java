package dev.soulvoid.terravasta.client.gl;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

/** Small GL helpers that keep Minecraft's state cache consistent. */
public final class Gl {

    private static int vao;

    /** Binds an empty VAO (core profile needs one for attribute-less draws). */
    public static void bindEmptyVao() {
        if (vao == 0)
            vao = GlState.genVao();
        GlState.bindVao(vao);
    }

    public static void fullscreen() {
        bindEmptyVao();
        GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
    }

    public static void bind2D(final int unit, final int tex) {
        GlState.activeTexture(GL13.GL_TEXTURE0 + unit);
        GlState.plainSampler(unit);
        GlState.bindTexture(tex);
    }

    public static void bindArray(final int unit, final int tex) {
        GlState.activeTexture(GL13.GL_TEXTURE0 + unit);
        GlState.plainSampler(unit);
        GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, tex);
    }

    /** Puts Minecraft's cached GL state back after our raw draws. */
    public static void restore() {
        GlState.activeTexture(GL13.GL_TEXTURE0);
        GlState.useProgram(0);
//#if MC < 12102
//$$        dev.soulvoid.terravasta.mixin.client.ShaderInstanceAccessor.terravasta$setLastProgramId(-1);
//$$        dev.soulvoid.terravasta.mixin.client.ShaderInstanceAccessor.terravasta$setLastAppliedShader(null);
//#endif
//#if MC < 12105
//$$        com.mojang.blaze3d.vertex.BufferUploader.invalidate();
//#endif
        GlState.bindVao(0);
        GlState.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
    }

    private Gl() {}
}
