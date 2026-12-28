package dev.soulvoid.terravasta.client;

import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;
import org.lwjgl.system.MemoryUtil;

import dev.soulvoid.terravasta.TerraVasta;
import dev.soulvoid.terravasta.client.gl.GlState;
import dev.soulvoid.terravasta.core.terrain.Geo;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;

/**
 * The colours of grass, leaves and water in Voxy's land. Voxy keeps one colour for each biome, so a planet world, where
 * they follow the climate from place to place ({@link GeoLook}), fell apart into the biomes that Voxy SeedGen lays out.
 * Here Voxy is told a marker instead of a colour, and its shaders look the marker up in a map of the climate's colours.
 * They also let less of the sea floor through the deeper the water is.
 */
public final class VoxyTint {

    /** What Voxy gets for grass, leaves and water; no biome has colours like these. */
    private static final int[] MARKER = {0x01FE03, 0x02FE03, 0x03FE03};
    /** Texture units Voxy and the game leave alone (12 is {@link VoxyDepth}'s). */
    private static final int COLOURS = 13, BED = 14;
    /** Texels a side, and the blocks to one of them in the map near by and in the one for far away; powers of two. */
    private static final int SIZE = 128;
    private static final int[] CELL = {512, 4096};
    /** How far the camera may go before the maps are drawn anew. */
    private static final int[] MOVE = {4096, 16384};
    /** Texels from the middle that are worked out; those beyond get the colour of the nearest one. Voxy sees some 50,000 blocks. */
    private static final int[] REACH = {SIZE / 2, 20};

    private static volatile boolean vertexKnown, fragmentKnown;
    /** Set while Voxy asks for the colour of a block in a biome. */
    private static final ThreadLocal<Boolean> ASKING = ThreadLocal.withInitial(() -> false);

    // ------------------------------------------------------------------ colours for Voxy

    /** Voxy starts or ends asking this thread for a colour. */
    public static void asking(final boolean on) {
        ASKING.set(on && vertexKnown && fragmentKnown);
    }

    public static boolean isAsking() {
        return ASKING.get();
    }

    /** The marker for grass (0), leaves (1) or water (2). */
    static int marker(final int kind) {
        return MARKER[kind];
    }

    public static boolean isMarker(final int colour) {
        final int c = colour & 0xFFFFFF;
        return c == MARKER[0] || c == MARKER[1] || c == MARKER[2];
    }

    // ------------------------------------------------------------------ shaders

    private static final String LOOKUP = """
        layout(binding = 13) uniform sampler2DArray tvColours;
        // grass 0, leaves 1, water 2; -1: a colour like any other
        int tvKind(uint tint) {
            uint c = tint & 0xFFFFFFu;
            return (c & 0xFFFFu) == 0xFE03u && c >= 0x01FE03u && c <= 0x03FE03u ? int(c >> 16) - 1 : -1;
        }
        // p: blocks from the corner of the section the camera is in
        vec3 tvClimate(int kind, vec2 p) {
            const float N = 128.0;
            // the maps repeat, so a place is found without knowing where they were drawn
            vec2 a = (vec2(baseSectionPos.xz & 2047) * 32.0 + p) / (512.0 * N), b = (vec2(baseSectionPos.xz & 16383) * 32.0 + p) / (4096.0 * N);
            float far = smoothstep(20000.0, 26000.0, max(abs(p.x), abs(p.y)));
            return mix(textureLod(tvColours, vec3(a, float(kind)), 0.0).rgb, textureLod(tvColours, vec3(b, float(kind + 3)), 0.0).rgb, far);
        }
        """;

    private static final String V_DATA = "layout(location = 0) out flat uvec4 interData;", V_SHIFT = "vec2 taaShift();", V_SET = "interData = quad.attributeData;";
    private static final String F_DATA = "layout(location = 0) in flat uvec4 interData;", F_UNPACK = "vec4 uint2vec4RGBA(uint colour) {",
        F_TINT = "colour *= uint2vec4RGBA(interData.z).yzwx;", F_OUT = "outColour = colour;";

    /** Voxy's shader `id`, with our colours in it if it is one that draws land. */
    static String patch(final String id, final String source) {
        if (id.endsWith("lod/gl46/quads3.vert")) {
            if (!once(source, V_DATA, V_SHIFT, V_SET))
                return unknown(source);
            vertexKnown = true;
            return source.replace(V_DATA, V_DATA + "\nlayout(location = 3) out vec3 tvPos;")
                .replace(V_SHIFT, LOOKUP + V_SHIFT)
                .replace(V_SET, V_SET + """

                    tvPos = quad.basePoint + swizzelDataAxis(quad.axis, vec3(quad.quadSizeAddin * vec2((cornerId >> 1) & 1u, cornerId & 1u) * quad.lodScale, 0));
                    #ifdef PATCHED_SHADER
                    // a shader pack reads the colour itself: one for the whole face
                    if (tvKind(interData.z) >= 0) {
                        uvec3 c = uvec3(tvClimate(tvKind(interData.z), quad.basePoint.xz) * 255.0 + 0.5);
                        interData.z = 0xFF000000u | c.r << 16 | c.g << 8 | c.b;
                    }
                    #else
                    // where its land ends so far the water has sides, dark ones, as nothing is known of the light there: black
                    // lines across lakes and seas. They get the open sky's light, like the top
                    if (tvKind(interData.z) == 2 && (interData.x >> 5 & 3u) != 0u) {
                        interData.y = packVec4(getLighting(extractLightId(quadData[uint(gl_VertexID) >> 2]) | 0xFu));
                    }
                    #endif
                    """);
        }
        if (id.endsWith("lod/gl46/quads.frag")) {
            if (!once(source, F_DATA, F_UNPACK, F_TINT, F_OUT))
                return unknown(source);
            fragmentKnown = true;
            return source.replace(F_DATA, F_DATA + "\nlayout(location = 3) in vec3 tvPos;")
                .replace(F_UNPACK, LOOKUP + """
                    #ifdef TRANSLUCENT
                    layout(binding = 14) uniform sampler2D tvBed; // depth of what lies under the water
                    // how many blocks of water the eye looks through
                    float tvThrough() {
                        vec3 r2 = vec3(MVP[0][2], MVP[1][2], MVP[2][2]), r3 = vec3(MVP[0][3], MVP[1][3], MVP[2][3]);
                        float a = -dot(r2, r3) / dot(r3, r3), b = MVP[3][2] + a * MVP[3][3];
                        float w = 1.0 / gl_FragCoord.w, d = texelFetch(tvBed, ivec2(gl_FragCoord.xy), 0).r;
                        if (d == FAR) return 1e4;
                        float under = b / (SCREEN2NDC_DEPTH(d) + a);
                        return max(under - w, 0.0) * length(tvPos - cameraSubPos) / max(w, 1e-3);
                    }
                    #endif
                    """ + F_UNPACK)
                .replace(F_TINT, "colour *= tvKind(interData.z) < 0 ? uint2vec4RGBA(interData.z).yzwx : vec4(tvClimate(tvKind(interData.z), tvPos.xz), 1.0);")
                .replace(F_OUT, """
                    #ifdef TRANSLUCENT
                    if (tvKind(interData.z) == 2) { // as in water.fsh
                        float t = tvThrough();
                        // the sides of the water where Voxy's land ends so far: a wall down to the sea's floor. Behind it lies
                        // the far terrain's sea
                        if (((interData.x >> 5) & 3u) != 0u && t > 6.0) discard;
                        colour.rgb *= mix(0.85, 1.0, exp(-t / 25.0));
                        colour.a = 1.0 - (1.0 - colour.a) * exp(-t / 9.0);
                    }
                    #endif
                    """ + F_OUT);
        }
        return source;
    }

    private static boolean once(final String source, final String... parts) {
        for (final String p : parts)
            if (!source.contains(p) || source.indexOf(p) != source.lastIndexOf(p))
                return false;
        return true;
    }

    private static String unknown(final String source) {
        TerraVasta.LOGGER.warn("[Terra Vasta] this Voxy is not one it knows: the colours of its land follow biomes, and its deep water stays clear");
        return source;
    }

    // ------------------------------------------------------------------ the maps

    private static int tex, bedFbo, bed, bedW, bedH;
    private static TerrainModel drawnFor;
    private static final int[] atX = new int[2], atZ = new int[2];
    private static final boolean[] drawn = new boolean[2];
    @SuppressWarnings("unchecked")
    private static final CompletableFuture<byte[]>[] coming = new CompletableFuture[2];

    /** Once a frame, before Voxy draws; {@code model} may be null. {@code busy}: the far terrain has nothing to show yet and needs the threads. */
    static void frame(final TerrainModel model, final double camX, final double camZ, final boolean busy) {
        if (!vertexKnown || !fragmentKnown || model == null || model.geo() == null)
            return;
        if (tex == 0)
            create();
        if (drawnFor != model) {
            drawnFor = model;
            for (int k = 0; k < 2; k++) {
                drawn[k] = false;
                coming[k] = null;
            }
        }
        final int x = (int) Math.floor(camX), z = (int) Math.floor(camZ);
        for (int k = 0; k < 2; k++) {
            if (coming[k] != null && coming[k].isDone()) {
                if (!coming[k].isCompletedExceptionally())
                    upload(k, coming[k].join());
                else
                    TerraVasta.LOGGER.warn("[Terra Vasta] no climate colours for Voxy's land");
                coming[k] = null;
            }
            if (coming[k] == null && !busy && (!drawn[k] || Math.max(Math.abs(x - atX[k]), Math.abs(z - atZ[k])) > MOVE[k])) {
                drawn[k] = true;
                atX[k] = x;
                atZ[k] = z;
                final int cell = CELL[k], reach = REACH[k];
                coming[k] = CompletableFuture.supplyAsync(() -> draw(model, cell, reach, x, z), FarCpu.POOL);
            }
        }
        GlState.activeTexture(GL13.GL_TEXTURE0 + COLOURS);
        GL33.glBindSampler(COLOURS, 0);
        GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, tex);
        GlState.activeTexture(GL13.GL_TEXTURE0);
    }

    /** The colours round (x, z): grass, then leaves, then water; each place always at the same texel, whatever the middle. */
    static byte[] draw(final TerrainModel model, final int cell, final int reach, final int x, final int z) {
        final long start = System.nanoTime();
        final byte[] out = new byte[3 * SIZE * SIZE * 3];
        final Geo geo = model.geo();
        final int cx = Math.floorDiv(x, cell), cz = Math.floorDiv(z, cell);
        final int[] rgb = new int[3 * 4 * reach * reach];
        for (int j = 0; j < 2 * reach; j++)
            for (int i = 0; i < 2 * reach; i++) {
                final int bx = (cx - reach + i) * cell + cell / 2, bz = (cz - reach + j) * cell + cell / 2, at = 3 * (j * 2 * reach + i);
                final Geo.At a = cell <= 1024 ? geo.at(bx, bz) : geo.of(model.farColumn(bx, bz, cell));
                rgb[at] = GeoLook.grass(a);
                rgb[at + 1] = GeoLook.foliage(a);
                rgb[at + 2] = GeoLook.water(a.groundC);
            }
        for (int j = 0; j < SIZE; j++)
            for (int i = 0; i < SIZE; i++) {
                final int di = i - SIZE / 2, dj = j - SIZE / 2, at = Math.floorMod(cz + dj, SIZE) * SIZE + Math.floorMod(cx + di, SIZE);
                final int from = 3 * (Math.clamp(dj + reach, 0, 2 * reach - 1) * 2 * reach + Math.clamp(di + reach, 0, 2 * reach - 1));
                put(out, at, rgb[from]);
                put(out, SIZE * SIZE + at, rgb[from + 1]);
                put(out, 2 * SIZE * SIZE + at, rgb[from + 2]);
            }
        TerraVasta.LOGGER.debug("[Terra Vasta] climate colours for Voxy, {} blocks a texel: {} ms", cell, (System.nanoTime() - start) / 1_000_000);
        return out;
    }

    private static void put(final byte[] out, final int at, final int rgb) {
        out[3 * at] = (byte) (rgb >> 16);
        out[3 * at + 1] = (byte) (rgb >> 8);
        out[3 * at + 2] = (byte) rgb;
    }

    private static void create() {
        tex = GL11.glGenTextures();
        GlState.activeTexture(GL13.GL_TEXTURE0 + COLOURS);
        GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, tex);
        GL12.glTexImage3D(GL30.GL_TEXTURE_2D_ARRAY, 0, GL11.GL_RGB8, SIZE, SIZE, 6, 0, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        GL11.glTexParameteri(GL30.GL_TEXTURE_2D_ARRAY, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL30.GL_TEXTURE_2D_ARRAY, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL30.GL_TEXTURE_2D_ARRAY, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
        GL11.glTexParameteri(GL30.GL_TEXTURE_2D_ARRAY, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
        // until the first maps are there: a temperate land
        final byte[] plain = new byte[3 * SIZE * SIZE * 3];
        final int[] first = {0x91BD59, 0x77AB2F, 0x3F76E4};
        for (int at = 0; at < 3 * SIZE * SIZE; at++)
            put(plain, at, first[at / (SIZE * SIZE)]);
        upload(0, plain);
        upload(1, plain);
    }

    private static void upload(final int k, final byte[] rgb) {
        final ByteBuffer b = MemoryUtil.memAlloc(rgb.length);
        b.put(rgb).flip();
        GlState.activeTexture(GL13.GL_TEXTURE0 + COLOURS);
        GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, tex);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL12.glTexSubImage3D(GL30.GL_TEXTURE_2D_ARRAY, 0, 0, 0, 3 * k, SIZE, SIZE, 3, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, b);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
        MemoryUtil.memFree(b);
    }

    // ------------------------------------------------------------------ what lies under Voxy's water

    /** Voxy has drawn all that is solid into the framebuffer it has bound, and draws its water next. */
    public static void solidDone() {
        if (!fragmentKnown)
            return;
        final int from = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING), read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        final int[] view = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, view);
        final int w = view[2], h = view[3], unit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + BED);
        GL33.glBindSampler(BED, 0);
        if (bed == 0 || w != bedW || h != bedH) {
            if (bed == 0) {
                bed = GL11.glGenTextures();
                bedFbo = GL30.glGenFramebuffers();
            }
            bedW = w;
            bedH = h;
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, bed);
            // the format of Voxy's own: a depth can only be copied into one like it
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_DEPTH24_STENCIL8, w, h, 0, GL30.GL_DEPTH_STENCIL, GL30.GL_UNSIGNED_INT_24_8, (ByteBuffer) null);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, bedFbo);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_STENCIL_ATTACHMENT, GL11.GL_TEXTURE_2D, bed, 0);
            GL11.glDrawBuffer(GL11.GL_NONE);
        }
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, from);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, bedFbo);
        GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, from);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, bed);
        GL13.glActiveTexture(unit);
    }

    private VoxyTint() {}
}
