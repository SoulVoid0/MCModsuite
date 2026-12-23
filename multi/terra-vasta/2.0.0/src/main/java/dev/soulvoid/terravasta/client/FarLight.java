package dev.soulvoid.terravasta.client;

/**
 * The light Minecraft itself gives a block in the open right now (the lightmap's entry for full skylight and no block
 * light). The far terrain is lit by exactly this, so it has the brightness and colour of the chunks near by at every hour,
 * in every weather and at every brightness setting.
 */
public final class FarLight {

    private static volatile float r = 1f, g = 1f, b = 1f;

    /** {@code abgr}: the lightmap pixel, as NativeImage gives it. */
    public static void set(final int abgr) {
        r = (abgr & 255) / 255f;
        g = ((abgr >> 8) & 255) / 255f;
        b = ((abgr >> 16) & 255) / 255f;
    }

    static float r() {
        return r;
    }

    static float g() {
        return g;
    }

    static float b() {
        return b;
    }

    private FarLight() {}
}
