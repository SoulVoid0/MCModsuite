package dev.soulvoid.terravasta.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.junit.jupiter.api.Test;

class CourseTest {

    /** Of the first 200 chunks built round a player going east at this speed, the share that lies in the quarter ahead / behind. */
    private static double[] shares(final double speed) {
        final Course[] c = {Course.of(8, 8, speed, 0, 16)};
        final List<int[]> all = new ArrayList<>();
        for (int x = -16; x <= 16; x++)
            for (int z = -16; z <= 16; z++)
                all.add(new int[] {x, z});
        all.sort(Comparator.comparingDouble(p -> Course.cost(c, p[0] + 0.5, p[1] + 0.5)));
        final double[] n = new double[2];
        for (final int[] p : all.subList(0, 200))
            if (p[0] > Math.abs(p[1]))
                n[0]++;
            else if (p[0] < -Math.abs(p[1]))
                n[1]++;
        return new double[] {n[0] / 200, n[1] / 200};
    }

    @Test
    void fasterMeansMoreAhead() {
        double ahead = 0, behind = 1;
        for (final double speed : new double[] {0, 11, 22, 34}) {
            final double[] s = shares(speed);
            System.out.printf("    at %.0f blocks a second: %.0f%% ahead, %.0f%% behind%n", speed, s[0] * 100, s[1] * 100);
            // none behind is as few as there can be
            assertTrue(s[0] > ahead && (s[1] < behind || s[1] == 0), "speed " + speed);
            ahead = s[0];
            behind = s[1];
        }
        assertTrue(ahead > 0.5 && behind < 0.05);
    }

    @Test
    void standingIsByDistance() {
        final Course[] c = {Course.of(8, 8, 4.3, 0, 16)};
        assertEquals(Course.cost(c, 5.5, 0.5), Course.cost(c, -4.5, 0.5), 1e-9);
    }
}
