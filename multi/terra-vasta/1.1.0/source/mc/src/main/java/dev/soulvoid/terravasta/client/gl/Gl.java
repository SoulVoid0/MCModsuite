package dev.soulvoid.terravasta.client.gl;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;

import dev.soulvoid.terravasta.mixin.client.ShaderInstanceAccessor;

/** Small GL helpers that keep Minecraft's state cache consistent. */
public final class Gl {

    private static int vao;

    /** Binds an empty VAO (core profile needs one for attribute-less draws). */
    public static void bindEmptyVao() {
        if (vao == 0)
            vao = GlStateManager._glGenVertexArrays();
        GlStateManager._glBindVertexArray(vao);
    }

    public static void fullscreen() {
        bindEmptyVao();
        GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
    }

    public static void bind2D(final int unit, final int tex) {
        GlStateManager._activeTexture(GL13.GL_TEXTURE0 + unit);
        GlStateManager._bindTexture(tex);
    }

    public static void bindArray(final int unit, final int tex) {
        GlStateManager._activeTexture(GL13.GL_TEXTURE0 + unit);
        GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, tex);
    }

    /** Puts Minecraft's cached GL state back after our raw draws. */
    public static void restore() {
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        GlStateManager._glUseProgram(0);
        ShaderInstanceAccessor.terravasta$setLastProgramId(-1);
        ShaderInstanceAccessor.terravasta$setLastAppliedShader(null);
        GlStateManager._glBindVertexArray(0);
        BufferUploader.invalidate();
        RenderSystem.defaultBlendFunc();
    }

    private Gl() {}
}
