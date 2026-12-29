package dev.soulvoid.terravasta.core.terrain;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

import dev.soulvoid.terravasta.core.noise.Noise;
import dev.soulvoid.terravasta.core.planet.Climate;
import dev.soulvoid.terravasta.core.planet.Continents;
import dev.soulvoid.terravasta.core.planet.Faults;
import dev.soulvoid.terravasta.core.planet.OldFaults;
import dev.soulvoid.terravasta.core.planet.Planet;
import dev.soulvoid.terravasta.core.planet.Plates;
import dev.soulvoid.terravasta.core.planet.Regions;

/**
 * World shape 3 (Terra Vasta 2.0): a planet. Continents from {@link Continents} (at most 20, with peninsulas and
 * offshore islands), relief built by the plate boundaries ({@link Faults}), old worn highlands inside the continents,
 * hotspot volcanoes and archipelagos at sea, and the climate zones of {@link Climate}. Lakes come from
 * {@link TerrainModel} as in shape 2.
 */
final class PlanetTerrain {

    private final TerrainModel model;
    private final int s;
    final Planet planet;
    private final Faults faults;
    private final OldFaults oldFaults;

    private static final class Tmp {
        final Plates.Hit hit = new Plates.Hit();
        final Faults.Out fo = new Faults.Out();
        final OldFaults.Out of = new OldFaults.Out();
        final Regions.Out rg = new Regions.Out();
        final Climate.Out co = new Climate.Out();
        final float[] shadow = new float[3];
        final Civ.RoadHit road = new Civ.RoadHit();
        final int[] which = new int[1];
        /** Only for {@link #terrainHeight}. */
        final Column col = new Column();
        final Noise.Sample noise = new Noise.Sample();
        final TerrainModel.Scratch sc = new TerrainModel.Scratch();
        /** Far-terrain samples: their spacing in blocks (0: the world itself). See {@link TerrainModel#beginFar}. */
        int cell;
    }

    private final ThreadLocal<Tmp> tmps = ThreadLocal.withInitial(Tmp::new);

    PlanetTerrain(final TerrainModel model) {
        this.model = model;
        this.s = model.s;
        final TerrainSettings ts = model.settings;
        this.planet = Planet.get(model.s, ts.planetSize());
        this.faults = new Faults(model.s, ts.mountainHeight(), ts.oceanDepth(), ts.mountainScale(), planet.geo);
        this.oldFaults = new OldFaults(model.s, ts.mountainHeight(), planet.scale, planet.geo);
        this.nets = new RiverNet[planet.continents.count];
        this.netLocks = new Object[nets.length];
        this.civs = new Civ[nets.length];
        for (int i = 0; i < nets.length; i++)
            netLocks[i] = new Object();
    }

    /**
     * The column without lakes: writes height (not clamped), elevation, continent, mountain, ridge, river, rock, fault
     * and continent id, and the scratch values the climate needs.
     */
    void base(final int x, final int z, final Column out, final Noise.Sample tmp, final TerrainModel.Scratch sc) {
        terrain(x, z, out, tmp, sc);
        out.riverKind = 0;
        final Tmp t = tmps.get();
        final int cell = t.cell;
        final RiverNet net = cell >= 1024 ? null : net(out.continentId);
        if (net != null) {
            final Civ civ = civ(out.continentId);
            civ.apply(x, z, out, cell);
            net.apply(x, z, out);
            if (cell < 128)
                civ.grade(x, z, out, t.road);
        } else if (cell >= 1024 && out.continentId >= 0 && out.continentId < civs.length && civs[out.continentId] != null)
            civs[out.continentId].mark(x, z, out); // far terrain: grey cities and field colours where they are already known
    }

    // ------------------------------------------------------------------ far-terrain stand-ins for cities and farms

    /**
     * The buildings of cities and farms in a block area as boxes for the far terrain, those at least {@code minHeight}
     * tall. Builds the networks of the continents it touches. Stops when the sink returns false.
     */
    void farBuildings(final int minX, final int minZ, final int maxX, final int maxZ, final float minHeight, final TerrainModel.BuildingSink sink) {
        final Continents cs = planet.continents;
        final java.util.ArrayList<float[]> found = new java.util.ArrayList<>();
        for (int i = 0; i < cs.count; i++) {
            final float qx = clamp(cs.cx[i], minX, maxX), qz = clamp(cs.cz[i], minZ, maxZ);
            if (Math.hypot(qx - cs.cx[i], qz - cs.cz[i]) > cs.bound[i] + 4096f)
                continue;
            // the circle round a continent holds a lot of sea and bits of its neighbours: laying all its rivers and cities out
            // for that took minutes, and everything else the far terrain wanted stood in line behind it
            if (civs[i] == null && !landIn(i, minX, minZ, maxX, maxZ))
                continue;
            final Civ civ = civ(i);
            for (final Civ.City c : civ.cities) {
                final float e = c.reach;
                if (c.x + e < minX || c.x - e > maxX || c.z + e < minZ || c.z - e > maxZ)
                    continue;
                cityBoxes(c, minX, minZ, maxX, maxZ, minHeight, found);
            }
            // a big city has more buildings than can be drawn: those that look tallest from the middle come first
            final double mx = (minX + (double) maxX) / 2, mz = (minZ + (double) maxZ) / 2;
            found.sort(java.util.Comparator.comparingDouble(b -> -b[3] / (100.0 + Math.hypot(b[0] - mx, b[1] - mz))));
            for (final float[] b : found)
                if (!sink.building((int) b[0], (int) b[1], b[2], b[3], (int) b[4], (int) b[5], (int) b[6]))
                    return;
            found.clear();
            if (minHeight > 24f) // nothing in the country is that tall
                continue;
            final int k = civ.net.cell;
            for (int cz = Math.floorDiv(minZ, k); cz <= Math.floorDiv(maxZ, k); cz++)
                for (int cx = Math.floorDiv(minX, k); cx <= Math.floorDiv(maxX, k); cx++) {
                    final Rural u = civ.rural(cx, cz);
                    for (final Civ.Farm f : u.farms)
                        if (minHeight <= 14f && f.x0 + f.w > minX && f.x0 < maxX && f.z0 + f.d > minZ && f.z0 < maxZ)
                            FarmPlan.buildings(f, sink);
                    for (final Civ.City c : u.towns)
                        if (c.x + c.reach > minX && c.x - c.reach < maxX && c.z + c.reach > minZ && c.z - c.reach < maxZ
                            && !boxes(c, minX, minZ, maxX, maxZ, minHeight, sink))
                            return;
                    for (final Civ.Site b : u.sites)
                        if (b.x >= minX && b.x < maxX && b.z >= minZ && b.z < maxZ && !SitePlan.far(b, minHeight, sink))
                            return;
                }
        }
    }

    /** Street blocks per side of the parts a city's boxes are made in. */
    private static final int PART = 16;

    /** Adds the buildings of a city in an area to {@code out}, those of {@code minHeight}. */
    private static void cityBoxes(final Civ.City c, final int minX, final int minZ, final int maxX, final int maxZ, final float minHeight,
                                  final java.util.List<float[]> out) {
        float u0 = Float.MAX_VALUE, u1 = -Float.MAX_VALUE, v0 = Float.MAX_VALUE, v1 = -Float.MAX_VALUE;
        for (int k = 0; k < 4; k++) {
            final double x = clamp((k & 1) == 0 ? minX : maxX, c.x - 2f * c.reach, c.x + 2f * c.reach), z = clamp((k & 2) == 0 ? minZ : maxZ, c.z - 2f * c.reach, c.z + 2f * c.reach);
            u0 = Math.min(u0, c.u(x, z));
            u1 = Math.max(u1, c.u(x, z));
            v0 = Math.min(v0, c.v(x, z));
            v1 = Math.max(v1, c.v(x, z));
        }
        final int pu = PART * c.pu, pv = PART * c.pv;
        final int a0 = Math.max(Math.floorDiv(-c.bn, PART), (int) Math.floor(u0 / pu)), a1 = Math.min(Math.floorDiv(c.bn, PART), (int) Math.floor(u1 / pu));
        final int b0 = Math.max(Math.floorDiv(-c.bnv, PART), (int) Math.floor(v0 / pv)), b1 = Math.min(Math.floorDiv(c.bnv, PART), (int) Math.floor(v1 / pv));
        if (a1 < a0 || b1 < b0)
            return;
        if (c.parts.size() > 6_000)
            c.parts.clear();
        final int wide = a1 - a0 + 1;
        final float[][] parts = new float[wide * (b1 - b0 + 1)][];
        java.util.stream.IntStream.range(0, parts.length).parallel().forEach(i -> {
            final int pa = a0 + i % wide, pb = b0 + i / wide;
            final long key = Civ.key(pa, pb);
            float[] b = c.parts.get(key);
            if (b == null)
                c.parts.put(key, b = cityPart(c, pa * PART, pb * PART));
            parts[i] = b;
        });
        for (final float[] b : parts)
            for (int k = 0; k < b.length; k += 7)
                if (b[k + 3] >= minHeight && b[k] >= minX && b[k] < maxX && b[k + 1] >= minZ && b[k + 1] < maxZ)
                    out.add(java.util.Arrays.copyOfRange(b, k, k + 7));
    }

    /** The boxes of {@link #PART} by {@link #PART} street blocks of a city. */
    private static float[] cityPart(final Civ.City c, final int bu0, final int bv0) {
        final CityPlan.Spot o = new CityPlan.Spot();
        final java.util.HashSet<Integer> seen = new java.util.HashSet<>();
        final java.util.ArrayList<float[]> list = new java.util.ArrayList<>();
        final int step = 4;
        for (int bv = bv0; bv < bv0 + PART; bv++)
            for (int bu = bu0; bu < bu0 + PART; bu++) {
                final float at = c.block(bu, bv);
                if (at != at)
                    continue;
                for (int v = bv * c.pv + 2; v < (bv + 1) * c.pv; v += step)
                    for (int u = bu * c.pu + 2; u < (bu + 1) * c.pu; u += step)
                        box(c, (int) Math.floor(c.x + (double) (u * c.cos - v * c.sin)), (int) Math.floor(c.z + (double) (u * c.sin + v * c.cos)), o, seen, list);
            }
        return pack(list);
    }

    /** Hands the buildings of a town in an area to {@code sink}; false once that has enough. */
    private static boolean boxes(final Civ.City c, final int minX, final int minZ, final int maxX, final int maxZ, final float minHeight,
                                 final TerrainModel.BuildingSink sink) {
        float[] b = c.boxes;
        if (b == null)
            c.boxes = b = townBoxes(c);
        for (int k = 0; k < b.length; k += 7)
            if (b[k + 3] >= minHeight && b[k] >= minX && b[k] < maxX && b[k + 1] >= minZ && b[k + 1] < maxZ
                && !sink.building((int) b[k], (int) b[k + 1], b[k + 2], b[k + 3], (int) b[k + 4], (int) b[k + 5], (int) b[k + 6]))
                return false;
        return true;
    }

    /** One box per standing building of a town: x, z, half width, height, wall colour, roof colour, shape. */
    private static float[] townBoxes(final Civ.City c) {
        final CityPlan.Spot o = new CityPlan.Spot();
        final java.util.HashSet<Integer> seen = new java.util.HashSet<>();
        final java.util.ArrayList<float[]> list = new java.util.ArrayList<>();
        final int e = (int) Math.ceil(c.reach);
        for (int v = -e; v <= e; v += 4)
            for (int u = -e; u <= e; u += 4) {
                final int x = Math.round(c.x + u * c.cos - v * c.sin), z = Math.round(c.z + u * c.sin + v * c.cos);
                box(c, x, z, o, seen, list);
            }
        return pack(list);
    }

    /** Adds the box of the building at (x, z), if one stands there that is not in the list yet. */
    private static void box(final Civ.City c, final int x, final int z, final CityPlan.Spot o, final java.util.Set<Integer> seen, final java.util.List<float[]> list) {
        CityPlan.spot(c, x, z, o);
        if (o.kind == 5) {
            if (seen.add(o.place.seed))
                for (final PublicPlan.Shell s : PublicPlan.shells(o.place))
                    boxes(o.place, s, list);
            return;
        }
        if (o.kind != 4 || !seen.add(o.seed))
            return;
        if (o.district == CityPlan.LANDMARK) {
            for (final float[] b : CityStyle.boxes(o)) {
                final float u = o.ou + b[0], v = o.ov + b[1];
                list.add(new float[] {c.x + u * c.cos - v * c.sin, c.z + u * c.sin + v * c.cos, b[2], b[3], rgb(o.wall), rgb(o.roofFull), b[4]});
            }
            return;
        }
        if (o.wings > 0) {
            final int wall = o.district == CityPlan.TOWERS ? mix(rgb(o.wall), rgb(o.glass)) : rgb(Arch.wallMat(o));
            for (final float[] b : Arch.boxes(o)) {
                final float u = o.ou + b[0], v = o.ov + b[1];
                final float h = o.collapsed ? 3f + 0.1f * b[3] : o.cut ? Math.min(b[3], 0.8f * o.h) : b[3];
                final boolean roofed = b[4] > 0f && !o.collapsed && !o.cut;
                list.add(new float[] {c.x + u * c.cos - v * c.sin, c.z + u * c.sin + v * c.cos, b[2], h, wall, o.slope == Arch.MANSARD || roofed ? rgb(o.roofFull) : darker(wall), roofed ? 0 : 1});
            }
            return;
        }
        final float cu = o.ou + o.fw * 0.5f, cv = o.ov + o.fd * 0.5f;
        final float h = o.collapsed ? 3f + 0.1f * o.h : o.cut ? 0.8f * o.h : o.h;
        final int wall = o.district == CityPlan.TOWERS ? mix(rgb(o.frame), rgb(o.glass)) : rgb(o.wall);
        final boolean roofed = o.district == CityPlan.HOUSES;
        list.add(new float[] {c.x + cu * c.cos - cv * c.sin, c.z + cu * c.sin + cv * c.cos, (o.fw + o.fd) * 0.25f, h, wall, roofed ? rgb(o.roof) : darker(wall),
            roofed && !o.collapsed ? 0 : 1});
    }

    /** The boxes of one building of a public place: boxes are square, so a long building takes several. */
    private static void boxes(final PublicPlan.Place t, final PublicPlan.Shell s, final java.util.List<float[]> list) {
        final int w = s.a1() - s.a0() + 1, d = s.b1() - s.b0() + 1, na = Math.max(1, Math.round((float) w / d)), nb = Math.max(1, Math.round((float) d / w));
        final int wall = rgb(s.wall());
        for (int j = 0; j < nb; j++)
            for (int i = 0; i < na; i++) {
                final double a = s.a0() + (i + 0.5) * w / na, b = s.b0() + (j + 0.5) * d / nb;
                list.add(new float[] {(float) t.x(a, b), (float) t.z(a, b), ((float) w / na + (float) d / nb) * 0.25f, s.h() + 1, wall, darker(wall), 1});
            }
    }

    private static float[] pack(final java.util.List<float[]> list) {
        final float[] out = new float[list.size() * 7];
        for (int i = 0; i < list.size(); i++)
            System.arraycopy(list.get(i), 0, out, i * 7, 7);
        return out;
    }

    static int rgb(final int mat) {
        return switch (Mat.id(mat)) {
            case Mat.PAINT, Mat.PAINT_SLAB, Mat.PAINT_STAIRS, Mat.PAINT_UPRIGHT -> darker(Mat.DYES[Mat.design(mat) & 15]);
            case Mat.GLASS_BLUE -> 0x334CB2;
            case Mat.GLASS_LIGHT_BLUE -> 0x6699D8;
            case Mat.GLASS_GREEN -> 0x667F33;
            case Mat.GLASS_BROWN -> 0x664C33;
            case Mat.POLISHED_GRANITE -> 0x9A6B59;
            case Mat.POLISHED_DIORITE -> 0xC1C1C2;
            case Mat.DEEPSLATE_BRICKS, Mat.DEEPSLATE_SLAB -> 0x464647;
            case Mat.RED_SANDSTONE -> 0xBA631D;
            case Mat.BROWN_TERRACOTTA -> 0x4D3323;
            case Mat.GREEN_TERRACOTTA -> 0x4C532A;
            case Mat.COPPER_STAIRS, Mat.COPPER_SLAB -> 0x4F997E;
            case Mat.MUD_BRICK_STAIRS, Mat.MUD_BRICK_SLAB -> 0x89674F;
            case Mat.BLACK_CONCRETE -> 0x080A0F;
            case Mat.BLACKSTONE -> 0x353038;
            case Mat.WHITE_TILES -> 0xBCD4CA;
            case Mat.LIGHT_GRAY_CONCRETE -> 0x9A9A94;
            case Mat.WHITE_CONCRETE -> 0xCFD5D6;
            case Mat.GRAY_CONCRETE -> 0x36393D;
            case Mat.POLISHED_ANDESITE -> 0x84868A;
            case Mat.BRICKS, Mat.BRICK_STAIRS, Mat.BRICK_SLAB -> 0x966153;
            case Mat.TERRACOTTA -> 0x985E43;
            case Mat.WHITE_TERRACOTTA -> 0xD1B2A1;
            case Mat.LIGHT_GRAY_TERRACOTTA -> 0x876A61;
            case Mat.CYAN_TERRACOTTA -> 0x575B5B;
            case Mat.OAK -> 0xA2834F;
            case Mat.SPRUCE, Mat.SPRUCE_STAIRS -> 0x735531;
            case Mat.DARK_OAK, Mat.DARK_OAK_STAIRS -> 0x42301A;
            case Mat.GLASS_CYAN -> 0x4C7F99;
            case Mat.GLASS_GRAY -> 0x4C4C4C;
            case Mat.GLASS_BLACK -> 0x191919;
            case Mat.GLASS -> 0xB8D4DA;
            case Mat.DEEPSLATE_TILES, Mat.DEEPSLATE_STAIRS -> 0x363637;
            case Mat.SANDSTONE, Mat.SMOOTH_SANDSTONE, Mat.CUT_SANDSTONE -> 0xD8CB9B;
            case Mat.YELLOW_TERRACOTTA -> 0xBA8523;
            case Mat.ORANGE_TERRACOTTA -> 0xA15325;
            case Mat.PINK_TERRACOTTA -> 0xA14E4E;
            case Mat.RED_TERRACOTTA -> 0x8F3D2E;
            case Mat.LIGHT_BLUE_TERRACOTTA -> 0x716C89;
            case Mat.CALCITE -> 0xDFE0DC;
            case Mat.QUARTZ -> 0xECE6DF;
            case Mat.OXIDIZED_COPPER -> 0x4F997E;
            case Mat.DARK_PRISMARINE, Mat.PRISMARINE_STAIRS, Mat.PRISMARINE_SLAB -> 0x335B4B;
            case Mat.MANGROVE -> 0x753630;
            case Mat.TUFF_BRICKS -> 0x62675F;
            case Mat.MUD_BRICKS -> 0x89674F;
            case Mat.PACKED_MUD -> 0x8E6A50;
            case Mat.BIRCH -> 0xC0AF79;
            default -> 0x7A7A7A;
        };
    }

    private static int mix(final int a, final int b) {
        return ((a >> 1) & 0x7F7F7F) + ((b >> 1) & 0x7F7F7F);
    }

    private static int darker(final int a) {
        return ((a >> 1) & 0x7F7F7F) + ((a >> 2) & 0x3F3F3F);
    }

    // ------------------------------------------------------------------ abandoned cities and roads, per continent

    private final ThreadLocal<CityPlan.Spot[]> spots = ThreadLocal.withInitial(() -> new CityPlan.Spot[] {new CityPlan.Spot(), new CityPlan.Spot()});

    void ruins(final int x0, final int z0, final Mat.Sink sink) {
        final CityPlan.Spot[] sp = spots.get();
        final Civ.RoadHit rd = new Civ.RoadHit();
        final int sea = model.settings.seaLevel();
        RoadPlan.Fences fences = null;
        final Civ.City[] under = new Civ.City[256];
        final float[] level = new float[256];
        final boolean[] dry = new boolean[256], paved = new boolean[256];
        for (int dz = 0; dz < 16; dz++)
            for (int dx = 0; dx < 16; dx++) {
                final int x = x0 + dx, z = z0 + dz;
                final Column col = model.column(x, z);
                if (col.continentId < 0)
                    continue;
                final Civ civ = civ(col.continentId);
                // the column is this thread's to reuse: what is built below asks for others and may overwrite it
                final int city = col.city, farmed = col.farm, tunnel = col.tunnel, roadClass = col.roadClass, sited = col.site;
                final float height = col.height, lake = col.lakeLevel, road = col.road;
                final boolean wet = col.riverKind != 0 || col.lakeLevel == col.lakeLevel || col.height < sea;
                final Civ.City big = civ.city(x, z);
                if (big != null) {
                    final int i = dz << 4 | dx;
                    under[i] = big;
                    level[i] = height;
                    dry[i] = !wet && Math.abs(height - big.ground) < 0.6f;
                    paved[i] = city != 0 && roadClass < 2;
                }
                // a city's own bridges, where a river has cut its valley through the streets
                if (big != null && roadClass < 2 && CityPlan.bridge(big, x, z, height, lake == lake ? lake : sea, sink))
                    continue;
                if (city != 0 && !(big != null && roadClass >= 2)) { // main roads run through the cities
                    final Civ.City c = civ.settlement(x, z);
                    if (c != null && !wet && Math.abs(height - c.ground) < 0.6f)
                        CityPlan.build(c, x, z, sp[0], sp[1], sink);
                    continue;
                }
                if (farmed != 0) {
                    final Civ.Farm f = civ.farm(x, z);
                    if (f != null && !wet && Math.abs(height - f.ground) < 0.6f)
                        FarmPlan.build(f, x, z, sink);
                    continue;
                }
                final Civ.Tile t = civ.tile(x, z);
                if (tunnel != 0) {
                    Civ.roads(t, x, z, rd);
                    RoadPlan.tunnel(sub(s, 90), model, x, z, rd, tunnel - 1, sea, sink);
                    if ((rd.cls < 0 || rd.cls == tunnel - 1) && rd.d[tunnel - 1] <= RoadNet.HALF[tunnel - 1])
                        continue;
                }
                if (road > 0f) {
                    final float ground = height, water = lake == lake ? lake : Float.NaN;
                    Civ.roads(t, x, z, rd);
                    if (rd.cls >= 0)
                        RoadPlan.build(sub(s, 90), model, civ, x, z, rd, ground, height < sea ? Math.max(sea, water == water ? water : sea) : water, sink);
                    continue;
                }
                if (sited != 0) {
                    final Civ.Site b = Civ.site(t, x, z);
                    if (b != null && !wet && Math.abs(height - b.ground) < 0.6f)
                        SitePlan.build(b, x, z, sink);
                    continue;
                }
                if (t.fences.length > 0 && !wet) {
                    if (fences == null)
                        fences = new RoadPlan.Fences(model, civ, x0, z0);
                    fences.build(t, x, z, sink);
                }
            }
        // last, so that the ways down stay open
        for (int i = 0; i < 256; i++)
            if (under[i] != null)
                CityTunnels.build(under[i], x0 + (i & 15), z0 + (i >> 4), dry[i], paved[i], level[i], sink);
    }

    /** See {@link TerrainModel#tunnels}. */
    long[] tunnels(final int x0, final int z0) {
        long[] out = null;
        for (int i = 0; i < 16; i++) {
            final int x = x0 + 4 * (i & 3) + 2, z = z0 + 4 * (i >> 2) + 2;
            final int ci = owner(x, z);
            final Civ.City c = ci < 0 ? null : civ(ci).city(x, z);
            if (c == null)
                continue;
            final long rows = CityTunnels.biome(c, x, z);
            if (rows == CityTunnels.NONE)
                continue;
            if (out == null)
                java.util.Arrays.fill(out = new long[16], CityTunnels.NONE);
            out[i] = rows;
        }
        return out;
    }

    private final Civ[] civs;

    /**
     * Runs work that uses parallel streams in the common pool. Such streams run in the pool of the thread that starts them,
     * and when that is one of Minecraft's workers the others mostly stand waiting for this very work. What the far terrain
     * asks for stays in its own low-priority threads: on every core it took the time from the chunks round the player.
     */
    private static <T> T everyCore(final java.util.function.Supplier<T> work) {
        final java.util.concurrent.ForkJoinPool common = java.util.concurrent.ForkJoinPool.commonPool();
        if (Thread.currentThread().getPriority() < Thread.NORM_PRIORITY - 1 || !java.util.concurrent.ForkJoinTask.inForkJoinPool() || java.util.concurrent.ForkJoinTask.getPool() == common || common.getParallelism() < 2)
            return work.get();
        return common.submit(work::get).join();
    }

    Civ civ(final int continent) {
        Civ c = civs[continent];
        if (c != null)
            return c;
        final RiverNet net = net(continent);
        synchronized (netLocks[continent]) {
            c = civs[continent];
            if (c == null) {
                Progress.begin(Progress.ROADS);
                try {
                    c = everyCore(() -> new Civ(s, model.settings.seaLevel(), continent, net, this::terrainHeight, this::land, model::lakeRisk));
                } finally {
                    Progress.end(Progress.ROADS);
                }
                civs[continent] = c;
            }
        }
        return c;
    }

    /** True if something built lies within {@code margin} blocks of (x, z) (keeps lakes away from it). */
    boolean occupied(final int x, final int z, final float margin) {
        final int cell = tmps.get().cell;
        final int ci = cell >= 1024 ? -1 : cell > 0 ? owner(x, z) : planet.continents.nearest(x, z);
        return ci >= 0 && civ(ci).occupied(x, z, margin, cell == 0);
    }

    /** Whether a river of the continent comes within {@code r} of (x, z). */
    boolean riverNear(final int continent, final int x, final int z, final float r) {
        final RiverNet n = continent < 0 || continent >= nets.length ? null : nets[continent];
        return n != null && n.near(x, z, r);
    }

    /** See {@link TerrainModel#farRoad}. */
    float farRoad(final int x, final int z, final int cell) {
        final int ci = owner(x, z);
        return ci < 0 || net(ci) == null ? 0f : civ(ci).farRoad(x, z, cell);
    }

    /** See {@link TerrainModel#farCity}. Only for continents whose cities are known already: far samples must stay cheap. */
    float farCity(final int x, final int z, final int cell, final int continent, final float[] sky) {
        return continent < 0 || continent >= civs.length || civs[continent] == null ? 0f : civs[continent].farCity(x, z, cell, sky);
    }

    String cityShape(final int x, final int z) {
        final int ci = planet.continents.nearest(x, z);
        final Civ.City c = ci < 0 ? null : civ(ci).settlement(x, z);
        return c == null ? null : Civ.City.SHAPES[c.shape];
    }

    boolean built(final int x, final int z, final float margin) {
        final int ci = planet.continents.nearest(x, z);
        return ci >= 0 && civ(ci).occupied(x, z, margin, true, true);
    }

    int cityGround(final int x, final int z, final int continent) {
        if (continent < 0)
            return 0;
        final Civ.City c = civ(continent).settlement(x, z);
        if (c == null)
            return 0;
        final CityPlan.Spot o = spots.get()[0];
        CityPlan.spot(c, x, z, o);
        return o.kind == 5 ? PublicPlan.ground(o.place, o.u, o.v) : o.kind == 1 && c.town ? 4 : o.kind;
    }

    /** See {@link TerrainModel#roadStart}. */
    float[] roadStart(final int x, final int z) {
        final int ci = planet.continents.nearest(x, z);
        return ci < 0 ? null : civ(ci).start(x, z, model);
    }

    /** Sets this thread's far-terrain spacing (see {@link Tmp#cell}). */
    void far(final int cell) {
        tmps.get().cell = cell;
    }

    /** Whether any land of a continent lies in a block area (looked up on a grid of 17 x 17 points). */
    private boolean landIn(final int continent, final int minX, final int minZ, final int maxX, final int maxZ) {
        final int[] which = new int[1];
        for (int j = 0; j <= 16; j++)
            for (int i = 0; i <= 16; i++) {
                final int x = (int) (minX + ((long) maxX - minX) * i / 16), z = (int) (minZ + ((long) maxZ - minZ) * j / 16);
                if (planet.continents.value(x, z, which) > 0f && which[0] == continent)
                    return true;
            }
        return false;
    }

    /** The continent whose land (x, z) is, -1 for islands and the sea. */
    private int owner(final int x, final int z) {
        final int[] which = new int[1];
        return planet.continents.value(x, z, which) > 0f ? which[0] : -1;
    }

    /** Terrain and climate at (x, z), without rivers, lakes or anything built. */
    void land(final int x, final int z, final Column out) {
        final TerrainModel.Scratch sc = new TerrainModel.Scratch();
        out.lakeLevel = Float.NaN;
        terrain(x, z, out, new Noise.Sample(), sc);
        climate(x, z, out, sc);
    }

    private float terrainHeight(final int x, final int z) {
        final Tmp t = tmps.get(); // asked for millions of times while a continent is built: no new objects
        terrain(x, z, t.col, t.noise, t.sc);
        return t.col.height;
    }

    // ------------------------------------------------------------------ river networks, one per continent, built on first use

    private final RiverNet[] nets;
    private final Object[] netLocks;

    RiverNet net(final int continent) {
        if (continent < 0 || continent >= nets.length)
            return null;
        RiverNet n = nets[continent];
        if (n != null)
            return n;
        synchronized (netLocks[continent]) {
            n = nets[continent];
            if (n == null) {
                final Continents cs = planet.continents;
                Progress.begin(Progress.RIVERS);
                try {
                    n = everyCore(() -> new RiverNet(s, model.settings.seaLevel(), continent, cs.cx[continent], cs.cz[continent], cs.bound[continent], planet.riverCell, this::riverNode, this::sampleNode, this::terrainHeight));
                } finally {
                    Progress.end(Progress.RIVERS);
                }
                nets[continent] = n;
            }
        }
        return n;
    }

    /** A river network node: the terrain without rivers, and its climate (rain shadow sampled exactly there). */
    private RiverNet.Node sampleNode(final int x, final int z) {
        final Column c = new Column();
        final TerrainModel.Scratch sc = new TerrainModel.Scratch();
        terrain(x, z, c, new Noise.Sample(), sc);
        final float[] sh = new float[3];
        planet.rainShadowAt(x, z, sh);
        final Climate.Out co = new Climate.Out();
        final float metres = c.elevation * 8000f / Math.max(400f, model.settings.mountainHeight());
        final float cf = c.continent >= 0f ? c.continent / 0.8f : c.continent / 0.35f;
        Climate.compute(planet, x, z, cf, metres, sh, co);
        return new RiverNet.Node(c.height - sc.hills, c.continent, c.continentId, co.rain, co.zone);
    }

    /** The column without rivers or lakes. */
    void terrain(final int x, final int z, final Column out, final Noise.Sample tmp, final TerrainModel.Scratch sc) {
        final TerrainSettings ts = model.settings;
        final Tmp t = tmps.get();
        final float mh = ts.mountainHeight();
        final int ms = ts.mountainScale();

        // plates and faults first: strike-slip faults shift everything finer than the continents
        planet.plates.query(x, z, t.hit);
        final Faults.Out fo = t.fo;
        faults.apply(t.hit, tmp, fo);

        final float wx = fbm(sub(s, 1), x, 0f, z, 0f, 8192, 3, 0.5f) * 1100f + fbm(sub(s, 3), x, 0f, z, 0f, 1024, 2, 0.5f) * 140f + fo.shiftX;
        final float wz = fbm(sub(s, 2), x, 0f, z, 0f, 8192, 3, 0.5f) * 1100f + fbm(sub(s, 4), x, 0f, z, 0f, 1024, 2, 0.5f) * 140f + fo.shiftZ;
        final float fwx = (float) Math.floor(wx), fwz = (float) Math.floor(wz);
        final int xi = x + (int) fwx, zi = z + (int) fwz;
        final float xf = wx - fwx, zf = wz - fwz;
        sc.xi = xi;
        sc.zi = zi;
        sc.xf = xf;
        sc.zf = zf;

        // continents: the planet's land masses, with coves, headlands and islets along the coasts (the field is a
        // fraction of a continent's radius, so the coast noise shrinks as continents grow to keep its size in blocks)
        final float cp = planet.continents.value(x, z, t.which);
        float c = cp >= 0f ? cp * 0.8f : cp * 0.35f;
        if (c > -0.2f)
            c += (fbm(sub(s, 14), xi, xf, zi, zf, 6144, 4, 0.55f) * 0.05f + fbm(sub(s, 18), xi, xf, zi, zf, 1024, 3, 0.5f) * 0.012f) / planet.scale;
        final float inland = smoothstep(0f, 0.35f, c);

        // a hotspot volcano in this cell, if any (a cone on land, a volcanic island at sea)
        final int vc = 6144 * ms;
        final int vcx = Math.floorDiv(x, vc), vcz = Math.floorDiv(z, vc);
        float vd = 2f, vh = 0f;
        if (TerrainModel.rnd(s, vcx, vcz, 110) < 0.035f) {
            final float vr = (650f + 850f * TerrainModel.rnd(s, vcx, vcz, 111)) * ms;
            vh = (0.3f + 0.45f * TerrainModel.rnd(s, vcx, vcz, 112)) * mh;
            final int px = vcx * vc + (int) (vr + TerrainModel.rnd(s, vcx, vcz, 113) * (vc - 2f * vr));
            final int pz = vcz * vc + (int) (vr + TerrainModel.rnd(s, vcx, vcz, 114) * (vc - 2f * vr));
            final float dx = x - px, dz = z - pz;
            vd = (float) Math.sqrt(dx * dx + dz * dz) / vr;
        }

        sc.plat = 0f;
        float hills = 0f;
        out.oldFault = 0;
        out.oldFaultAge = 0f;
        out.oldFaultDist = Float.MAX_VALUE;
        out.region = Regions.ROLLING;
        out.plains = 0f;
        float eOcean = 0f, eLand = 0f, hillN = 0f, M = fo.mountain, ridge = fo.ridge, river = 0f, rockW = fo.rockWeight;
        int rock = fo.rock;

        if (c < 0.02f) {
            final float slopeT = smoothstep(0.03f, 0.09f, -c);
            float depth = lerp(3f, 160f, smoothstep(0f, 0.03f, -c));
            depth = lerp(depth, ts.oceanDepth(), slopeT);
            depth -= slopeT * 45f * fbm(sub(s, 11), xi, xf, zi, zf, 2048, 3, 0.5f);
            final float sm = ridged(sub(s, 12), xi, xf, zi, zf, 4096, 3, tmp);
            final float chain = smoothstep(0.2f, 0.6f, fbm(sub(s, 13), xi, xf, zi, zf, 16384, 2, 0.5f));
            eOcean = -depth + smoothstep(0.72f, 1f, sm) * slopeT * chain * ts.oceanDepth() * 0.6f;
            // the plates: trenches, mid-ocean ridges, island arcs (only on the deep floor; the shelves stay shelves)
            eOcean += fo.sea * smoothstep(0.02f, 0.08f, -c);
            // archipelagos: clusters of small islands out at sea
            final float arch = smoothstep(0.25f, 0.6f, fbm(sub(s, 16), xi, xf, zi, zf, 24576, 2, 0.5f)) * smoothstep(0.005f, 0.04f, -c);
            if (arch > 0f) {
                final float isl = fbm(sub(s, 15), xi, xf, zi, zf, 2304, 3, 0.5f) + (arch - 1f) * 0.8f;
                if (isl > 0.18f) {
                    final float top = 5f + 60f * smoothstep(0.55f, 0.85f, isl) * (0.6f + 0.4f * fbm(sub(s, 17), xi, xf, zi, zf, 384, 2, 0.5f));
                    final float pedestal = lerp(eOcean, -24f, smoothstep(0.18f, 0.42f, isl));
                    eOcean = Math.max(eOcean, lerp(pedestal, top, smoothstep(0.42f, 0.62f, isl)));
                }
            }
            if (vd < 1f)
                eOcean = Math.max(eOcean, lerp(eOcean, vh * 0.3f, Faults.cone(vd, 0.9f)));
        }
        if (c > -0.02f) {
            final float landT = smoothstep(0f, 0.03f, c);
            hillN = fbm(sub(s, 21), xi, xf, zi, zf, 1536, 4, 0.5f);
            final float h01 = hillN * 0.5f + 0.5f;
            // what kind of country this is (wide regions, blending into each other over a few thousand blocks)
            final Regions.Out rg = t.rg;
            planet.regions.apply(x, z, rg);
            final float flat = rg.w[Regions.PLAINS], fjord = rg.w[Regions.FJORDS], table = rg.w[Regions.TABLELAND], high = rg.w[Regions.HIGHLANDS];
            out.region = rg.main;
            out.plains = flat;
            final float lowland = 2f + inland * 110f + h01 * h01 * 70f * (0.35f + inland) * landT * (1f - 0.85f * flat)
                + fbm(sub(s, 22), xi, xf, zi, zf, 256, 3, 0.5f) * (5f - 3f * flat);
            hills = hills(xi, xf, zi, zf, tmp) * smoothstep(0f, 0.012f, c) * (1f - 0.93f * flat - 0.75f * fjord - 0.55f * table);
            if (flat > 0f) // long swells one hardly notices
                hills += flat * 14f * (fbm(sub(s, 90), xi, xf, zi, zf, 7_168, 2, 0.5f) * 0.5f + 0.5f);
            // how much of the old mountains is left standing there
            final float keep = 1f - 0.96f * flat - 0.9f * fjord - 0.7f * table - 0.3f * high;
            // old worn highlands inside the continents, away from today's plate boundaries
            final float hiN = smoothstep(0.15f, 0.55f, fbm(sub(s, 70), xi, xf, zi, zf, 49_152 * ms, 3, 0.5f)) * inland * keep;
            float old = 0f;
            if (hiN > 0f) {
                final float rr = ridged(sub(s, 71), xi, xf, zi, zf, 6144 * ms, ms > 1 ? 6 : 5, tmp);
                old = hiN * 0.20f * mh * (0.35f + 0.65f * rr);
                M = Math.max(M, hiN * 0.55f);
                ridge = Math.max(ridge, hiN * rr * 0.7f);
                if (rock == 0 || hiN * 0.5f > rockW) {
                    rock = 3;
                    rockW = Math.max(rockW, hiN * 0.5f);
                }
            }
            // the seams of older plates: many more of them than active faults, each worn down for its own age
            final OldFaults.Out of = t.of;
            oldFaults.apply(x, z, tmp, of);
            final float quiet = landT * (1f - 0.75f * clamp(fo.mountain, 0f, 1f)) * keep;
            out.oldFault = of.kind;
            out.oldFaultAge = of.age;
            out.oldFaultDist = of.dist;
            if (quiet > 0f && of.land != 0f) {
                old += of.land * quiet;
                M = Math.max(M, of.mountain * quiet);
                ridge = Math.max(ridge, of.ridge * quiet);
                if (of.rockWeight * quiet > rockW) {
                    rock = of.rock;
                    rockW = of.rockWeight * quiet;
                }
            }
            old = Math.max(old, 3f - lowland); // worn valleys stay above the sea
            float shape = 0f;
            if (high > 0f) {
                // rounded ridges, long and broad, with wide valleys between them
                final float rr = smoothstep(0.08f, 0.9f, ridged(sub(s, 94), xi, xf, zi, zf, 5_120, 4, tmp));
                shape += high * landT * clamp(0.042f * mh, 180f, 500f) * (0.08f + 0.92f * rr);
                M = Math.max(M, high * rr * 0.42f);
                ridge = Math.max(ridge, high * rr * 0.4f);
                if (rock == 0) {
                    rock = 3;
                    rockW = high * rr * 0.4f;
                }
            }
            if (table > 0f) {
                // flat-topped steps with cliffs between them, cut by canyons
                final float v = smoothstep(-0.3f, 0.42f, fbm(sub(s, 95), xi, xf, zi, zf, 4_608, 3, 0.5f)) * 3f, fl = (float) Math.floor(v);
                final float step = (fl + smoothstep(0.86f, 1f, v - fl)) / 3f;
                final float canyon = 1f - smoothstep(0.012f, 0.06f, Math.abs(fbm(sub(s, 96), xi, xf, zi, zf, 5_120, 3, 0.5f)));
                shape += table * landT * clamp(0.022f * mh, 120f, 260f) * step * (1f - 0.9f * canyon);
                M = Math.max(M, table * 0.3f * step);
                ridge = Math.max(ridge, table * 0.45f * step);
                if (rock == 0 || rockW < table * 0.7f * step) {
                    rock = 4;
                    rockW = table * 0.7f * step;
                }
            }
            if (fjord > 0f) {
                final float n = Math.abs(fjordLine(xi, xf, zi, zf));
                // a flat floor, walls steepest at the foot, rounding off into the high ground
                final float wt = clamp((n - 0.05f) / 0.22f, 0f, 1f), wall = 1f - (float) Math.pow(1f - wt, 2.2);
                final float rr = ridged(sub(s, 93), xi, xf, zi, zf, 3_584, 5, tmp);
                // hanging side valleys, their floors half way up
                final float hang = smoothstep(0.03f, 0.3f, Math.abs(fbm(sub(s, 92), xi, xf, zi, zf, 2_900, 2, 0.5f)));
                final float top = lowland + clamp(0.10f * mh, 260f, 1_250f) * (0.45f + 0.55f * rr) * lerp(0.55f, 1f, hang);
                // near the coast the valleys lie below the sea; further in their floors rise to the land's own height
                final float arm = 0.15f / planet.scale;
                float floor = lerp(-130f, 12f, smoothstep(0.25f * arm, arm, c));
                floor = lerp(floor, Math.max(12f, 0.7f * lowland), smoothstep(arm, 3f * arm, c));
                shape += fjord * landT * (lerp(floor, top, wall) - lowland);
                M = Math.max(M, fjord * wall * 0.85f);
                ridge = Math.max(ridge, fjord * wall * (0.35f + 0.65f * rr));
                if (rockW < fjord * wall * 0.7f) {
                    rock = 3;
                    rockW = fjord * wall * 0.7f;
                }
            }
            sc.plat = table * 0.6f;
            old += shape;
            eLand = lowland + hills + old + fo.land * landT;
            // fault troughs and sags stay above the sea; only true basins (rift grabens, pull-aparts) may sink below it
            if (fo.land < 0f)
                eLand = Math.max(eLand, Math.min(lowland + hills + old, lerp(4f, -400f, fo.basin)));
            if (vd < 1f) {
                final float p = Faults.cone(vd, 1.7f) * (0.92f + 0.08f * fbm(sub(s, 62), xi, xf, zi, zf, 128, 2, 0.5f));
                final float v = lowland + hills * (1f - p) + vh * p;
                if (v > eLand) {
                    eLand = v;
                    rock = 5;
                    rockW = smoothstep(0f, 0.25f, p);
                }
                M = Math.max(M, smoothstep(0f, 0.3f, p));
                ridge = Math.max(ridge, 0.4f * smoothstep(0f, 0.3f, p));
            }

        } else if (vd < 1f) {
            rock = 5;
            rockW = smoothstep(0.6f, 0.9f, Faults.cone(vd, 0.9f));
        }

        final float e;
        if (c <= -0.02f) e = eOcean;
        else if (c >= 0.02f) e = eLand;
        else e = lerp(eOcean, eLand, smoothstep(-0.02f, 0.02f, c));

        out.height = ts.seaLevel() + e;
        out.elevation = e;
        out.continent = c;
        out.mountain = clamp(M, 0f, 1f);
        out.ridge = clamp(ridge, 0f, 1f);
        out.river = river;
        out.rock = rock;
        out.rockWeight = rockW;
        out.fault = fo.kind;
        out.faultDist = fo.faultDist;
        out.continentId = t.which[0];
        sc.hillN = hillN;
        sc.hills = c >= 0.02f ? hills : 0f;
        sc.inland = inland;
    }

    /** 0 along the valleys of the fjord country, further from 0 the higher up their walls. */
    private float fjordLine(final int xi, final float xf, final int zi, final float zf) {
        return fbm(sub(s, 91), xi, xf, zi, zf, 7_168, 3, 0.45f);
    }

    /**
     * Where to put the river network's node of the cell around (x, z): in fjord country the deepest of a few places near
     * by, so rivers keep to the valleys. Returns {x, z}.
     */
    private int[] riverNode(final int x, final int z) {
        final Tmp t = tmps.get();
        planet.regions.apply(x, z, t.rg);
        final int[] at = {x, z};
        if (t.rg.w[Regions.FJORDS] < 0.4f)
            return at;
        float best = Float.MAX_VALUE;
        final float reach = 0.13f * planet.riverCell;
        for (int k = 0; k < 24; k++) {
            final double a = k * 2.399963, d = reach * Math.sqrt(k / 23.0);
            final int px = x + (int) (d * Math.cos(a)), pz = z + (int) (d * Math.sin(a));
            final float wx = warp(1, 3, px, pz), wz = warp(2, 4, px, pz), fx = (float) Math.floor(wx), fz = (float) Math.floor(wz);
            final float n = Math.abs(fjordLine(px + (int) fx, wx - fx, pz + (int) fz, wz - fz));
            if (n < best) {
                best = n;
                at[0] = px;
                at[1] = pz;
            }
        }
        return at;
    }

    private float warp(final int k1, final int k2, final int x, final int z) {
        return fbm(sub(s, k1), x, 0f, z, 0f, 8192, 3, 0.5f) * 1100f + fbm(sub(s, k2), x, 0f, z, 0f, 1024, 2, 0.5f) * 140f;
    }

    /**
     * The small hills of the lowlands (blocks, about 0 to 230): gentle swells everywhere; rolling country, round
     * hills and long downs where the region is hilly; low knolls on top of it all.
     */
    private float hills(final int xi, final float xf, final int zi, final float zf, final Noise.Sample tmp) {
        final float rough = smoothstep(-0.45f, 0.4f, fbm(sub(s, 80), xi, xf, zi, zf, 28_672, 2, 0.5f));
        final float swell = fbm(sub(s, 81), xi, xf, zi, zf, 2_304, 2, 0.5f) * 0.5f + 0.5f;
        final float round = smoothstep(-0.28f, 0.62f, fbm(sub(s, 82), xi, xf, zi, zf, 820, 3, 0.45f));
        final float small = smoothstep(-0.3f, 0.55f, fbm(sub(s, 85), xi, xf, zi, zf, 410, 2, 0.45f));
        final float knolls = smoothstep(-0.2f, 0.7f, fbm(sub(s, 83), xi, xf, zi, zf, 210, 2, 0.5f));
        float h = 32f * swell * swell + lerp(38f, 92f, rough) * round * (0.35f + 0.65f * swell) + lerp(13f, 34f, rough) * small + lerp(6f, 13f, rough) * knolls;
        final float down = smoothstep(0.55f, 0.95f, rough);
        if (down > 0f) {
            final float rr = ridged(sub(s, 84), xi, xf, zi, zf, 1_900, 3, tmp);
            h += down * 55f * rr * rr;
        }
        return h;
    }

    /** Climate zone and the vanilla temperature and humidity parameters, after lakes. */
    void climate(final int x, final int z, final Column out, final TerrainModel.Scratch sc) {
        final Tmp t = tmps.get();
        planet.rainShadow(x, z, t.shadow);
        // heights to metres: the world's tallest belts stand for about 8000 m
        final float metres = out.elevation * 8000f / Math.max(400f, model.settings.mountainHeight());
        final float cf = out.continent >= 0f ? out.continent / 0.8f : out.continent / 0.35f;
        // from grove to grove (some 40 to 160 blocks) a little warmer or colder, wetter or drier
        final int gs = sub(s, 640);
        Climate.compute(planet, x, z, cf, metres, t.shadow, 1.4f * Noise.fbm(gs, x, 0f, z, 0f, 160, 3, 0.55f),
            1f + 0.1f * Noise.fbm(sub(gs, 1), x, 0f, z, 0f, 192, 3, 0.55f), t.co);
        out.seaC = t.co.tempC + 6.5f * Math.max(0f, metres) / 1000f;
        out.season = t.co.season;
        out.zone = t.co.zone;
        out.tempC = t.co.tempC;
        out.rain = t.co.rain;
        out.temperature = t.co.tParam;
        out.humidity = t.co.hParam;
        // the plains are grassland (vanilla's plains and savanna band), whatever grows round them
        if (out.plains > 0f && t.co.zone != Climate.DRY)
            out.humidity = lerp(out.humidity, clamp(out.humidity, -0.31f, -0.19f), smoothstep(0.25f, 0.6f, out.plains));
    }
}
