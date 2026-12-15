package dev.soulvoid.terravasta.client.gl;

import org.lwjgl.opengl.GL11;

import com.mojang.blaze3d.pipeline.RenderTarget;
//#if MC >= 12105
import com.mojang.renderpearl.backend.opengl.GlStateManager;
import com.mojang.renderpearl.backend.opengl.GlTexture;
import com.mojang.blaze3d.systems.RenderSystem;
//#else
//$$import com.mojang.blaze3d.platform.GlStateManager;
//$$import com.mojang.blaze3d.systems.RenderSystem;
//#endif

/**
 * The GL state changes the renderer makes, written once per render backend generation so the passes themselves
 * stay the same on every Minecraft version. Everything goes through Minecraft's state cache.
 */
public final class GlState {

    /** Minecraft is drawing with OpenGL (26.x can also run on Vulkan, where our raw GL passes switch off). */
    public static boolean available(final RenderTarget main) {
//#if MC >= 12105
        return real(main.getColorTexture()) instanceof GlTexture;
//#else
//$$        return true;
//#endif
    }

//#if MC >= 12105
    /** Loaders may wrap textures (NeoForge's GPU validation layer): the GL texture is inside. */
    private static Object real(final Object tex) {
        Object t = tex;
        for (int i = 0; i < 4 && t != null && !(t instanceof GlTexture); i++) {
            try {
                t = t.getClass().getMethod("getRealTexture").invoke(t);
            } catch (final ReflectiveOperationException e) {
                return t;
            }
        }
        return t;
    }
//#endif

    public static int colorId(final RenderTarget main) {
//#if MC >= 12105
        return ((GlTexture) real(main.getColorTexture())).glId();
//#else
//$$        return main.getColorTextureId();
//#endif
    }

    public static int depthId(final RenderTarget main) {
//#if MC >= 12105
        return ((GlTexture) real(main.getDepthTexture())).glId();
//#else
//$$        return main.getDepthTextureId();
//#endif
    }

    /** Vanilla depth: 1 = near, 0 = far (26.x reversed Z). */
    public static boolean reversedDepth() {
//#if MC >= 260200
        return true;
//#else
//$$        return false;
//#endif
    }

    /** Clip space depth runs 0..1 instead of -1..1. */
    public static boolean zeroToOne() {
//#if MC >= 260200
        return RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
//#elseif MC >= 260100
//$$        return RenderSystem.getDevice().isZZeroToOne();
//#else
//$$        return false;
//#endif
    }

    public static void depthTest(final boolean on) {
        if (on)
            GlStateManager._enableDepthTest();
        else
            GlStateManager._disableDepthTest();
    }

    public static void depthMask(final boolean on) {
        GlStateManager._depthMask(on);
    }

    public static void depthFunc(final int func) {
        GlStateManager._depthFunc(func);
    }

    public static void colorMaskAll() {
//#if MC >= 260100
        GlStateManager._colorMask(15);
//#else
//$$        GlStateManager._colorMask(true, true, true, true);
//#endif
    }

    public static void blend(final boolean on) {
//#if MC >= 260200
        // per attachment in 26.x: our passes blend (if at all) only into attachment 0
        if (on)
            GlStateManager._enableBlend(0);
        else
            GlStateManager._disableBlend(0);
        for (int i = 1; i < 8; i++)
            GlStateManager._disableBlend(i);
//#else
//$$        if (on)
//$$            GlStateManager._enableBlend();
//$$        else
//$$            GlStateManager._disableBlend();
//#endif
    }

    /** Blending on a second color attachment (index 1). */
    public static void blendIndexed(final int index, final boolean on) {
//#if MC >= 260200
        if (on)
            GlStateManager._enableBlend(index);
        else
            GlStateManager._disableBlend(index);
//#else
//$$        if (on)
//$$            org.lwjgl.opengl.GL30.glEnablei(GL11.GL_BLEND, index);
//$$        else
//$$            org.lwjgl.opengl.GL30.glDisablei(GL11.GL_BLEND, index);
//#endif
    }

    public static void blendFuncSeparate(final int srcRgb, final int dstRgb, final int srcA, final int dstA) {
        GlStateManager._blendFuncSeparate(srcRgb, dstRgb, srcA, dstA);
    }

    public static void cull(final boolean on) {
        if (on)
            GlStateManager._enableCull();
        else
            GlStateManager._disableCull();
    }

    public static void scissorOff() {
//#if MC >= 12105
        GlStateManager._disableScissorTest();
//#endif
    }

    public static void useProgram(final int id) {
        GlStateManager._glUseProgram(id);
    }

    public static int genVao() {
        return GlStateManager._glGenVertexArrays();
    }

    public static void bindVao(final int id) {
        GlStateManager._glBindVertexArray(id);
    }

    public static void activeTexture(final int unitEnum) {
        GlStateManager._activeTexture(unitEnum);
    }

    public static void bindTexture(final int tex) {
        GlStateManager._bindTexture(tex);
    }

    /** Unbinds a sampler object from a texture unit, so the texture's own filtering applies. */
    public static void plainSampler(final int unit) {
//#if MC >= 12105
        org.lwjgl.opengl.GL33C.glBindSampler(unit, 0);
//#endif
    }

    public static int genTexture() {
        return GlStateManager._genTexture();
    }

    public static void deleteTexture(final int t) {
        GlStateManager._deleteTexture(t);
    }

    public static int genFramebuffer() {
        return GlStateManager.glGenFramebuffers();
    }

    public static void bindFramebuffer(final int target, final int fbo) {
        GlStateManager._glBindFramebuffer(target, fbo);
    }

    public static void deleteFramebuffer(final int fbo) {
        GlStateManager._glDeleteFramebuffers(fbo);
    }

    public static void viewport(final int x, final int y, final int w, final int h) {
        GlStateManager._viewport(x, y, w, h);
    }

    /** Puts the default blend function and Minecraft's own framebuffer back after a pass. */
    public static void restoreMain(final RenderTarget main) {
//#if MC >= 12105
        // every vanilla render pass binds its own framebuffer, program and pipeline state
        GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_FRAMEBUFFER, 0);
//#else
//$$        RenderSystem.defaultBlendFunc();
//$$        main.bindWrite(true);
//#endif
    }

    /**
     * Unbinds pixel pack/unpack buffers (26.x keeps them bound for async readbacks) so our texture uploads and reads use
     * client memory. Returns the previous bindings for {@link #restorePixelBuffers}.
     */
    public static int[] noPixelBuffers() {
        final int pack = GL11.glGetInteger(org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER_BINDING);
        final int unpack = GL11.glGetInteger(org.lwjgl.opengl.GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        if (pack != 0)
            org.lwjgl.opengl.GL15.glBindBuffer(org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER, 0);
        if (unpack != 0)
            org.lwjgl.opengl.GL15.glBindBuffer(org.lwjgl.opengl.GL21.GL_PIXEL_UNPACK_BUFFER, 0);
        // 26.x leaves row length / skip / image height of its last transfer set
        for (final int name : new int[] {GL11.GL_UNPACK_ROW_LENGTH, GL11.GL_UNPACK_SKIP_ROWS, GL11.GL_UNPACK_SKIP_PIXELS,
            org.lwjgl.opengl.GL12.GL_UNPACK_IMAGE_HEIGHT, org.lwjgl.opengl.GL12.GL_UNPACK_SKIP_IMAGES,
            GL11.GL_PACK_ROW_LENGTH, GL11.GL_PACK_SKIP_ROWS, GL11.GL_PACK_SKIP_PIXELS})
            GL11.glPixelStorei(name, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
        return new int[] {pack, unpack};
    }

    public static void restorePixelBuffers(final int[] prev) {
        if (prev[0] != 0)
            org.lwjgl.opengl.GL15.glBindBuffer(org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER, prev[0]);
        if (prev[1] != 0)
            org.lwjgl.opengl.GL15.glBindBuffer(org.lwjgl.opengl.GL21.GL_PIXEL_UNPACK_BUFFER, prev[1]);
    }

    @SuppressWarnings("unused")
    private static final int UNUSED = GL11.GL_LESS;

    private GlState() {}
}
