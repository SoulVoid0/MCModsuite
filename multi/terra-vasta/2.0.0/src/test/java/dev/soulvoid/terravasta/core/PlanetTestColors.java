package dev.soulvoid.terravasta.core;

/** Map colours shared by the planet tests. */
public final class PlanetTestColors {

    public static int relief(final float e) {
        return PlanetTest.reliefColor(e);
    }

    public static int scale(final int c, final float k) {
        return PlanetTest.scale(c, k);
    }

    private PlanetTestColors() {}
}
