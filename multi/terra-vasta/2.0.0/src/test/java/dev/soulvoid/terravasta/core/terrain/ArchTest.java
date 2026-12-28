package dev.soulvoid.terravasta.core.terrain;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Random;

import org.junit.jupiter.api.Test;

/** The made-up buildings: every kind of ground plan turns up, each in one piece, on its lot, and hardly two alike. */
class ArchTest {

    @Test
    void designs() {
        final CityPlan.Spot o = new CityPlan.Spot();
        final Random r = new Random(7);
        final int[] shapes = new int[Arch.SHAPES.length], painted = new int[4];
        final HashSet<Object> looks = new HashSet<>(), walls = new HashSet<>(), heights = new HashSet<>();
        final int n = 60_000;
        for (int i = 0; i < n; i++) {
            o.district = 1 + i % 3;
            o.style = r.nextInt(5);
            o.seed = r.nextInt();
            o.fw = 5 + r.nextInt(o.district == CityPlan.HOUSES ? 18 : 40);
            o.fd = 5 + r.nextInt(o.district == CityPlan.HOUSES ? 14 : 34);
            o.front = r.nextInt(4);
            o.tight = o.district != CityPlan.TOWERS && r.nextInt(5) == 0;
            o.old = r.nextBoolean();
            o.roofKind = r.nextInt(5);
            o.fa = o.fw / 2;
            o.fb = o.fd / 2;
            Arch.design(o, r.nextInt(4) == 0 && o.district != CityPlan.TOWERS, r.nextFloat() * 0.29f);
            assertTrue(o.wings >= 1 && o.wings <= Arch.MAX, "wings");
            assertTrue(o.h >= o.floorH && o.h <= 300 && o.h % o.floorH == 0, "height " + o.h);
            final boolean[][] in = new boolean[o.pw][o.pd];
            int cells = 0;
            for (int k = 0; k < o.wings; k++) {
                assertTrue(o.p0[k] >= 0 && o.q0[k] >= 0 && o.p1[k] <= o.pw && o.q1[k] <= o.pd && o.p1[k] - o.p0[k] >= 5 && o.q1[k] - o.q0[k] >= 3,
                    () -> Arch.SHAPES[o.shape] + " wing out of its lot " + Arrays.toString(o.p0) + Arrays.toString(o.p1) + Arrays.toString(o.q0) + Arrays.toString(o.q1) + " of " + o.pw + " " + o.pd);
                assertTrue(o.wh[k] > 0 && o.wh[k] % o.floorH == 0 && o.wh[k] <= o.h, "wing height");
            }
            for (int p = 0; p < o.pw; p++)
                for (int q = 0; q < o.pd; q++)
                    if (in[p][q] = Arch.height(o, p, q) > 0)
                        cells++;
            assertTrue(in[o.doorP][o.doorQ] && (o.doorQ == 0 || !in[o.doorP][o.doorQ - 1]), "the door is in the front wall");
            assertEquals(cells, flood(in, o.doorP, o.doorQ), "in one piece");
            shapes[o.shape]++;
            painted[o.painted]++;
            walls.add(o.wall);
            heights.add(o.h);
            looks.add(Arrays.asList(Arrays.hashCode(o.p0), Arrays.hashCode(o.p1), Arrays.hashCode(o.q0), Arrays.hashCode(o.q1), Arrays.hashCode(o.wh), o.wall, o.trim, o.roof, o.winP, o.winW, o.glass));
        }
        System.out.printf("%s %s; painted %s; %d walls, %d heights, %d looks of %d%n", Arrays.toString(Arch.SHAPES), Arrays.toString(shapes), Arrays.toString(painted), walls.size(), heights.size(), looks.size(), n);
        for (final int s : shapes)
            assertTrue(s > n / 200, "every ground plan");
        assertTrue(walls.size() > 30 && heights.size() > 60 && looks.size() > n * 0.97, "variety");
    }

    /** Paint is easy to find: most wooden houses are painted all over, a good part of the others too, and never only where there is nothing to paint. */
    @Test
    void paint() {
        final CityPlan.Spot o = new CityPlan.Spot();
        final Random r = new Random(11);
        final int n = 40_000;
        int wooden = 0, woodenPainted = 0, framed = 0, framedPainted = 0, all = 0, unseen = 0;
        for (int i = 0; i < n; i++) {
            o.district = CityPlan.HOUSES;
            o.style = r.nextInt(5);
            o.seed = r.nextInt();
            o.fw = 8 + r.nextInt(15);
            o.fd = 8 + r.nextInt(11);
            o.front = r.nextInt(4);
            o.tight = r.nextInt(5) == 0;
            o.old = r.nextBoolean();
            o.roofKind = r.nextInt(5);
            o.fa = o.fw / 2;
            o.fb = o.fd / 2;
            Arch.design(o, r.nextBoolean(), r.nextFloat() * 0.29f);
            final int whole = o.painted == Arch.WALLS ? 1 : 0;
            all += whole;
            if (o.painted == Arch.GABLES && o.roofForm == Arch.FLAT)
                unseen++;
            if (o.timber != 0) {
                framed++;
                framedPainted += whole;
            } else if (Arch.wood(o.wall)) {
                wooden++;
                woodenPainted += whole;
            }
        }
        System.out.printf("%d houses, %d painted all over: %d of %d wooden, %d of %d framed; %d with unseen paint%n", n, all, woodenPainted, wooden, framedPainted, framed, unseen);
        assertTrue(woodenPainted > wooden * 0.6, "most wooden houses are painted");
        assertTrue(framedPainted > framed * 0.2, "framed houses can be painted");
        assertTrue(all > n * 0.25 && all < n * 0.6, "a good part of all houses, not all of them");
        assertEquals(0, unseen, "a flat roof has no gable to paint");
    }

    private static int flood(final boolean[][] in, final int p, final int q) {
        if (p < 0 || q < 0 || p >= in.length || q >= in[0].length || !in[p][q])
            return 0;
        in[p][q] = false;
        return 1 + flood(in, p + 1, q) + flood(in, p - 1, q) + flood(in, p, q + 1) + flood(in, p, q - 1);
    }

    /** Material names and numbers belong together, and paint keeps its design. */
    @Test
    void materials() {
        assertEquals("terravasta:painted_planks", Mat.IDS[Mat.PAINT]);
        assertEquals("terravasta:painted_vertical_slab", Mat.IDS[Mat.PAINT_UPRIGHT]);
        assertEquals("minecraft:mud_brick_slab", Mat.IDS[Mat.MUD_BRICK_SLAB]);
        assertEquals(Mat.IDS.length - 1, Mat.MUD_BRICK_SLAB);
        for (int d = 0; d < 4096; d++) {
            final int c = Mat.paint(Mat.PAINT_STAIRS, d, d & 3);
            assertTrue(Mat.painted(c) && Mat.design(c) == d && Mat.dir(c) == (d & 3) && Mat.id(c) == Mat.PAINT_STAIRS && Mat.links(c) == 0);
        }
    }
}
