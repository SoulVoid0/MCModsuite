package dev.soulvoid.terravasta.client.gl;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import com.mojang.blaze3d.pipeline.RenderTarget;

/** Our framebuffers, sized to the main render target. */
public final class Targets {

    public int width = -1, height = -1, mainColor = -1;

    /** Far terrain: own color + log depth. */
    public int lodFbo, lodColor, lodDepth;
    /** The depth of the far terrain's ground and water alone, for Voxy (client.VoxyDepth); 0 until it is needed. */
    public int groundFbo, groundDepth;
    /** Writes into the main color texture (no depth): sky, LOD composite, post output. */
    public int mainColorFbo;
    /** Clouds: main color + cloud distance, with its own depth buffer. */
    public int cloudFbo, cloudDist, cloudDepth;
    /** Clouds at half resolution (colour with alpha + distance), upsampled onto the frame. */
    public int halfW, halfH, cloudHalfFbo, cloudHalfColor, cloudHalfDist;
    /** Copy of the frame for the post pass. */
    public int copyFbo, copyColor;
    /** How far away Voxy's land is, pixel by pixel; 0 where there is none (client.VoxyDepth). */
    public int voxyDistFbo, voxyDist;
    /** The picture and its depth without the game's water; 0 until they are needed. */
    public int bedColor, bedDepth;
    private int bedFbo;

    public void ensure(final RenderTarget main) {
        if (main.width == width && main.height == height && GlState.colorId(main) == mainColor)
            return;
        delete();
        width = main.width;
        height = main.height;
        mainColor = GlState.colorId(main);

        lodColor = tex(GL11.GL_RGBA8, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, GL11.GL_LINEAR);
        lodDepth = tex(GL30.GL_DEPTH_COMPONENT32F, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, GL11.GL_NEAREST);
        lodFbo = fbo(lodColor, 0, lodDepth);

        mainColorFbo = fbo(mainColor, 0, 0);

        cloudDist = tex(GL30.GL_R32F, GL30.GL_RED, GL11.GL_FLOAT, GL11.GL_NEAREST);
        cloudDepth = tex(GL30.GL_DEPTH_COMPONENT32F, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, GL11.GL_NEAREST);
        cloudFbo = fbo(mainColor, cloudDist, cloudDepth);

        copyColor = tex(GL11.GL_RGBA8, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, GL11.GL_LINEAR);
        copyFbo = fbo(copyColor, 0, 0);

        voxyDist = tex(GL30.GL_R32F, GL30.GL_RED, GL11.GL_FLOAT, GL11.GL_NEAREST);
        voxyDistFbo = fbo(voxyDist, 0, 0);

        halfW = Math.max(1, width / 2);
        halfH = Math.max(1, height / 2);
        cloudHalfColor = tex(GL30.GL_RGBA16F, GL11.GL_RGBA, GL11.GL_FLOAT, GL11.GL_LINEAR, halfW, halfH);
        cloudHalfDist = tex(GL30.GL_R32F, GL30.GL_RED, GL11.GL_FLOAT, GL11.GL_NEAREST, halfW, halfH);
        cloudHalfFbo = fbo(cloudHalfColor, cloudHalfDist, 0);
    }

    public void bindHalf(final int fbo) {
        GlState.bindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
        GlState.viewport(0, 0, halfW, halfH);
    }

    private int tex(final int internal, final int format, final int type, final int filter) {
        return tex(internal, format, type, filter, width, height);
    }

    private int tex(final int internal, final int format, final int type, final int filter, final int w, final int h) {
        final int t = GlState.genTexture();
        GlState.bindTexture(t);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, internal, w, h, 0, format, type, (java.nio.ByteBuffer) null);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, filter);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, filter);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GlState.bindTexture(0);
        return t;
    }

    private static int fbo(final int color0, final int color1, final int depth) {
        final int f = GlState.genFramebuffer();
        GlState.bindFramebuffer(GL30.GL_FRAMEBUFFER, f);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, color0, 0);
        if (color1 != 0) {
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT1, GL11.GL_TEXTURE_2D, color1, 0);
            GL20.glDrawBuffers(new int[] {GL30.GL_COLOR_ATTACHMENT0, GL30.GL_COLOR_ATTACHMENT1});
        }
        if (depth != 0)
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, depth, 0);
        final int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
        if (status != GL30.GL_FRAMEBUFFER_COMPLETE)
            throw new IllegalStateException("Terra Vasta framebuffer incomplete: 0x" + Integer.toHexString(status));
        return f;
    }

    public void bind(final int fbo) {
        GlState.bindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
        GlState.viewport(0, 0, width, height);
    }

    public void copyMainColor(final RenderTarget main) {
        copyColor(mainColorFbo);
    }

    /** Copies the colours of a target as large as the main one to {@link #copyColor}. */
    public void copyColor(final int from) {
        GlState.bindFramebuffer(GL30.GL_READ_FRAMEBUFFER, from);
        GlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, copyFbo);
        GL30.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
    }

    /** Empties the distances of Voxy's land for a new frame. */
    public int clearVoxyDist() {
        bind(voxyDistFbo);
        GL30.glClearBufferfv(GL11.GL_COLOR, 0, new float[] {0f, 0f, 0f, 0f});
        return voxyDist;
    }

    public int bedFbo() {
        if (bedFbo == 0) {
            bedColor = tex(GL11.GL_RGBA8, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, GL11.GL_NEAREST);
            bedDepth = tex(GL30.GL_R32F, GL30.GL_RED, GL11.GL_FLOAT, GL11.GL_NEAREST);
            bedFbo = fbo(bedColor, bedDepth, 0);
        }
        return bedFbo;
    }

    /** Keeps the depth of what is in the far terrain's target so far. */
    public void copyGround() {
        if (groundFbo == 0) {
            groundDepth = tex(GL30.GL_DEPTH_COMPONENT32F, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, GL11.GL_NEAREST);
            groundFbo = fbo(0, 0, groundDepth);
        }
        GlState.bindFramebuffer(GL30.GL_READ_FRAMEBUFFER, lodFbo);
        GlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, groundFbo);
        GL30.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
    }

    public void delete() {
        if (width < 0)
            return;
        for (final int f : new int[] {lodFbo, mainColorFbo, cloudFbo, copyFbo, cloudHalfFbo, voxyDistFbo})
            GlState.deleteFramebuffer(f);
        for (final int t : new int[] {lodColor, lodDepth, cloudDist, cloudDepth, copyColor, cloudHalfColor, cloudHalfDist, voxyDist})
            GlState.deleteTexture(t);
        if (groundFbo != 0) {
            GlState.deleteFramebuffer(groundFbo);
            GlState.deleteTexture(groundDepth);
            groundFbo = groundDepth = 0;
        }
        if (bedFbo != 0) {
            GlState.deleteFramebuffer(bedFbo);
            GlState.deleteTexture(bedColor);
            GlState.deleteTexture(bedDepth);
            bedFbo = bedColor = bedDepth = 0;
        }
        width = height = -1;
    }

    @SuppressWarnings("unused")
    private static final int UNUSED = GL14.GL_DEPTH_COMPONENT24;
}
