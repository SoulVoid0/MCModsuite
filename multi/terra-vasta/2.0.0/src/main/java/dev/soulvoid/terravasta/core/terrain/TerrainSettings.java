package dev.soulvoid.terravasta.core.terrain;

/**
 * Shape parameters of a Terra Vasta world. Loaded from the world's noise settings (density function arguments),
 * sent to clients so the far-terrain renderer draws the same world.
 *
 * @param seaLevel          sea level (Y)
 * @param minY              lowest block Y of the world
 * @param maxY              one above the highest block Y of the world
 * @param continentPeriod   size of continents and ocean basins (noise period, blocks)
 * @param oceanDepth        average depth of the abyssal ocean floor below sea level (blocks)
 * @param mountainHeight    tallest mountain range peaks above the land around them (blocks)
 * @param biomeScale        multiplies the size of climate zones (1 = about 10 000+ blocks across)
 * @param landBias          shifts the land/ocean ratio (higher = more land)
 * @param caves             noise caves under the surface
 * @param mountainScale     widens mountain ranges (noise periods x this), for very tall worlds
 * @param shape             world shape version: 1 = Terra Vasta 1.0 to 1.5 (kept for worlds made with them), 2 = 1.6
 *                          (continents in a world ocean, islands, lakes, five kinds of mountains, deeper caves), 3 = 2.0
 *                          planet (plates, climate zones, river networks, cities)
 * @param planetSize        shape 3: distance from the equator (z = 0) to each pole, which is also half the planet's
 *                          east-west extent; set to the world's horizontal limit so the planet fills the world
 */
public record TerrainSettings(int seaLevel, int minY, int maxY, int continentPeriod, float oceanDepth,
                              float mountainHeight, float biomeScale, float landBias, boolean caves,
                              int mountainScale, int shape, int planetSize) {

    public static final TerrainSettings DEFAULT = new TerrainSettings(63, -2032, 2032, 16384, 2060f, 1800f, 1f, 0.03f, true, 1, 1, 8_380_000);

    public boolean continental() {
        return shape >= 2;
    }

    /** Lowest surface the generator produces (keeps a floor of rock and bedrock). */
    public int floorY() {
        return minY + 24;
    }

    /** Highest surface (leaves room for trees and snow). */
    public int ceilingY() {
        return maxY - 64;
    }
}
