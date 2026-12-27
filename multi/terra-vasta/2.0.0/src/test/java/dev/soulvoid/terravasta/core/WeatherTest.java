package dev.soulvoid.terravasta.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Random;

import org.junit.jupiter.api.Test;

import dev.soulvoid.terravasta.core.planet.Climate;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.core.weather.WeatherField;

/** Weather by climate and time of day. */
class WeatherTest {

    @Test
    void rainFollowsTheClimate() {
        final TerrainModel m = TerrainModel.get(20261130L, PlanetTest.PLANET);
        final WeatherField f = new WeatherField(m);
        final Random r = new Random(3);
        final double[][] sum = new double[5][6];
        for (int i = 0; i < 60_000; i++) {
            final int x = r.nextInt(12_000_000) - 6_000_000, z = r.nextInt(16_000_000) - 8_000_000;
            final var c = m.farColumn(x, z, 16384);
            final long day = 24000L * r.nextInt(500), noon = day + 9500, night = day + 21500;
            final double[] s = sum[c.zone];
            s[0]++;
            s[1] += f.rain(x, z, noon, 0f, 0f, true) > 0.3f ? 1 : 0;
            s[2] += f.rain(x, z, night, 0f, 0f, true) > 0.3f ? 1 : 0;
            s[3] += f.cloud(x, z, noon, 0f, 0f) > 0.3f ? 1 : 0;
            s[4] += f.storm(x, z, noon, 0f, 0f, true) > 0.5f ? 1 : 0;
            s[5] += f.coverage(x, z, noon);
        }
        for (int z = 0; z < 5; z++)
            System.out.printf("%s: %d places, rain afternoon %.1f%% night %.1f%%, cloudy %.1f%%, storm %.1f%%, coverage %.2f%n", Climate.NAMES[z], (int) sum[z][0],
                100 * sum[z][1] / sum[z][0], 100 * sum[z][2] / sum[z][0], 100 * sum[z][3] / sum[z][0], 100 * sum[z][4] / sum[z][0], sum[z][5] / sum[z][0]);
        final double wet = sum[Climate.TROPICAL][1] / sum[Climate.TROPICAL][0], dry = sum[Climate.DRY][1] / sum[Climate.DRY][0];
        assertTrue(wet > 0.12 && wet < 0.5, "tropical afternoons " + wet);
        assertTrue(dry < 0.03, "deserts " + dry);
        assertTrue(wet > 1.5 * sum[Climate.TROPICAL][2] / sum[Climate.TROPICAL][0], "tropical storms come in the afternoon");
        assertTrue(sum[Climate.TEMPERATE][1] / sum[Climate.TEMPERATE][0] > 0.04);
        // the clock stands: so does the weather
        assertEquals(f.coverage(1234, -999, 5000), f.coverage(1234, -999, 5000));
        assertNotEquals(f.coverage(1234, -999, 5000), f.coverage(1234, -999, 9000));
    }
}
