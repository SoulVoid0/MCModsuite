package dev.soulvoid.terravasta.worldgen;

/**
 * The lowest block the surface rule looks at in the chunk being built on this thread (set by mixin.SurfaceSystemMixin
 * at the start of every buildSurface call). Integer.MIN_VALUE means "the whole column" (not a Terra Vasta world).
 * Other mods that read the column ahead of the surface rule use it to skip the deep rock (mixin.ModernFixPrefetchMixin).
 */
public final class SurfaceFloor {
    private static final ThreadLocal<int[]> FLOOR = ThreadLocal.withInitial(() -> new int[] {Integer.MIN_VALUE});

    public static void set(final int y) {
        FLOOR.get()[0] = y;
    }

    public static int get() {
        return FLOOR.get()[0];
    }

    private SurfaceFloor() {}
}
