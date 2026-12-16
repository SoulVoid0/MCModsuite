package dev.soulvoid.terravasta.core.terrain;

import static org.junit.jupiter.api.Assertions.*;

import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

/** CPU far-terrain rings of planet worlds: cost per ring, and a shifted ring reusing texels matches a fresh one. */
class FarSampleTest {

    @Test
    void ringsAndReuse() {
        final TerrainModel m = TerrainModel.get(42L, RiverTest.PLANET);
        final int n = 128, tex = n + 2;
        final int[] spawn = {(int) m.planet().continents.cx[0], (int) m.planet().continents.cz[0]};
        for (final int L : new int[] {0, 3, 6, 10, 14}) {
            final int c = cellOf(L);
            final int ox = Math.floorDiv(spawn[0], 2 * c) * 2 * c - n / 2 * c - c, oz = Math.floorDiv(spawn[1], 2 * c) * 2 * c - n / 2 * c - c;
            final FarSample s = new FarSample(ox, oz, c, tex);
            final long t0 = System.nanoTime();
            fill(m, s, null);
            System.out.printf("ring %d (cell %d): %d ms%n", L, c, (System.nanoTime() - t0) / 1_000_000);
            int land = 0;
            for (int i = 0; i < tex * tex; i++) {
                assertTrue(Float.isFinite(s.h[i * 4]) && Float.isFinite(s.h[i * 4 + 1]));
                if (s.h[i * 4] > m.settings.seaLevel())
                    land++;
            }
            System.out.printf("  land %.0f%%%n", 100.0 * land / (tex * tex));
        }
        // shift ring 0 by three cells east and two north: reused texels equal fresh ones
        final int c = 8;
        final FarSample a = new FarSample(spawn[0], spawn[1], c, tex);
        fill(m, a, null);
        final FarSample b = new FarSample(spawn[0] + 3 * c, spawn[1] - 2 * c, c, tex);
        final long t0 = System.nanoTime();
        fill(m, b, a);
        System.out.printf("shifted ring 0: %d ms%n", (System.nanoTime() - t0) / 1_000_000);
        final FarSample fresh = new FarSample(b.ox, b.oz, c, tex);
        fill(m, fresh, null);
        assertArrayEquals(fresh.h, b.h);
        assertArrayEquals(fresh.c, b.c);
    }

    private static int cellOf(final int L) {
        return 8 << L;
    }

    private static void fill(final TerrainModel m, final FarSample s, final FarSample prev) {
        IntStream.range(0, (s.tex + 7) / 8).parallel().forEach(p -> s.fill(m, prev, p * 8, Math.min(s.tex, p * 8 + 8)));
    }
}
