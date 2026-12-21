package dev.soulvoid.terravasta.core.terrain;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

import dev.soulvoid.terravasta.core.noise.Noise;
import dev.soulvoid.terravasta.core.planet.Climate;
import dev.soulvoid.terravasta.core.planet.Continents;
import dev.soulvoid.terravasta.core.planet.Faults;
import dev.soulvoid.terravasta.core.planet.OldFaults;
import dev.soulvoid.terravasta.core.planet.Planet;
import dev.soulvoid.terravasta.core.planet.Plates;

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
        final Climate.Out co = new Climate.Out();
        final float[] shadow = new float[3];
        final Civ.RoadHit road = new Civ.RoadHit();
        final int[] which = new int[1];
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

    private final java.util.Map<Civ.City, float[]> cityBoxes = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The buildings of cities and farms in a block area as boxes for the far terrain, those at least {@code minHeight}
     * tall. Builds the networks of the continents it touches. Stops when the sink returns false.
     */
    void farBuildings(final int minX, final int minZ, final int maxX, final int maxZ, final float minHeight, final TerrainModel.BuildingSink sink) {
        final Continents cs = planet.continents;
        for (int i = 0; i < cs.count; i++) {
            final float qx = clamp(cs.cx[i], minX, maxX), qz = clamp(cs.cz[i], minZ, maxZ);
            if (Math.hypot(qx - cs.cx[i], qz - cs.cz[i]) > cs.bound[i] + 4096f)
                continue;
            final Civ civ = civ(i);
            for (final Civ.City c : civ.cities) {
                final float e = c.reach;
                if (c.x + e < minX || c.x - e > maxX || c.z + e < minZ || c.z - e > maxZ)
                    continue;
                final float[] b = cityBoxes.computeIfAbsent(c, PlanetTerrain::cityBoxes);
                for (int k = 0; k < b.length; k += 7)
                    if (b[k + 3] >= minHeight && b[k] >= minX && b[k] < maxX && b[k + 1] >= minZ && b[k + 1] < maxZ
                        && !sink.building((int) b[k], (int) b[k + 1], b[k + 2], b[k + 3], (int) b[k + 4], (int) b[k + 5], (int) b[k + 6]))
                        return;
            }
            if (minHeight > 24f) // nothing in the country is that tall
                continue;
            final int k = civ.net.cell;
            for (int cz = Math.floorDiv(minZ, k); cz <= Math.floorDiv(maxZ, k); cz++)
                for (int cx = Math.floorDiv(minX, k); cx <= Math.floorDiv(maxX, k); cx++) {
                    final Rural u = civ.rural(cx, cz);
                    for (final Civ.Farm f : u.farms)
                        if (minHeight <= 14f && f.x0 + f.w > minX && f.x0 < maxX && f.z0 + f.d > minZ && f.z0 < maxZ)
                            FarmPlan.buildings(f, sink);
                    for (final Civ.Site b : u.sites)
                        if (b.x >= minX && b.x < maxX && b.z >= minZ && b.z < maxZ && !SitePlan.far(b, minHeight, sink))
                            return;
                }
        }
    }

    /** One box per standing building of a city: x, z, half width, height, wall colour, roof colour, shape. */
    private static float[] cityBoxes(final Civ.City c) {
        final CityPlan.Spot o = new CityPlan.Spot();
        final java.util.HashSet<Integer> seen = new java.util.HashSet<>();
        final java.util.ArrayList<float[]> list = new java.util.ArrayList<>();
        final int e = (int) Math.ceil(c.reach);
        for (int v = -e; v <= e; v += 4)
            for (int u = -e; u <= e; u += 4) {
                final int x = Math.round(c.x + u * c.cos - v * c.sin), z = Math.round(c.z + u * c.sin + v * c.cos);
                CityPlan.spot(c, x, z, o);
                if (o.kind != 4 || !seen.add(o.seed))
                    continue;
                final float cu = o.ou + o.fw * 0.5f, cv = o.ov + o.fd * 0.5f;
                final float h = o.collapsed ? 3f + 0.1f * o.h : o.cut ? 0.8f * o.h : o.h;
                final int wall = o.district == CityPlan.TOWERS ? mix(rgb(o.frame), rgb(o.glass)) : rgb(o.wall);
                final int shape = o.district == CityPlan.HOUSES && !o.collapsed ? 0 : 1;
                list.add(new float[] {c.x + cu * c.cos - cv * c.sin, c.z + cu * c.sin + cv * c.cos, (o.fw + o.fd) * 0.25f, h, wall,
                    o.district == CityPlan.HOUSES ? rgb(o.roof) : darker(wall), shape});
            }
        final float[] out = new float[list.size() * 7];
        for (int i = 0; i < list.size(); i++)
            System.arraycopy(list.get(i), 0, out, i * 7, 7);
        return out;
    }

    private static int rgb(final int mat) {
        return switch (Mat.id(mat)) {
            case Mat.LIGHT_GRAY_CONCRETE -> 0x9A9A94;
            case Mat.WHITE_CONCRETE -> 0xCFD5D6;
            case Mat.GRAY_CONCRETE -> 0x36393D;
            case Mat.POLISHED_ANDESITE -> 0x84868A;
            case Mat.BRICKS, Mat.BRICK_STAIRS -> 0x966153;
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
        for (int dz = 0; dz < 16; dz++)
            for (int dx = 0; dx < 16; dx++) {
                final int x = x0 + dx, z = z0 + dz;
                final Column col = model.column(x, z);
                if (col.continentId < 0)
                    continue;
                final Civ civ = civ(col.continentId);
                final boolean wet = col.riverKind != 0 || col.lakeLevel == col.lakeLevel || col.height < sea;
                if (col.city != 0) {
                    final Civ.City c = civ.city(x, z);
                    if (c != null && !wet && Math.abs(col.height - c.ground) < 0.6f)
                        CityPlan.build(c, x, z, sp[0], sp[1], sink);
                    continue;
                }
                if (col.farm != 0) {
                    final Civ.Farm f = civ.farm(x, z);
                    if (f != null && !wet && Math.abs(col.height - f.ground) < 0.6f)
                        FarmPlan.build(f, x, z, sink);
                    continue;
                }
                final Civ.Tile t = civ.tile(x, z);
                if (col.road > 0f) {
                    final float ground = col.height, water = col.lakeLevel == col.lakeLevel ? col.lakeLevel : Float.NaN;
                    Civ.roads(t, x, z, rd);
                    if (rd.cls >= 0)
                        RoadPlan.build(sub(s, 90), model, civ, x, z, rd, ground, col.height < sea ? Math.max(sea, water == water ? water : sea) : water, sink);
                    continue;
                }
                if (col.site != 0) {
                    final Civ.Site b = Civ.site(t, x, z);
                    if (b != null && !wet && Math.abs(col.height - b.ground) < 0.6f)
                        SitePlan.build(b, x, z, sink);
                    continue;
                }
                if (t.fences.length > 0 && !wet) {
                    if (fences == null)
                        fences = new RoadPlan.Fences(model, civ, x0, z0);
                    fences.build(t, x, z, sink);
                }
            }
    }

    private final Civ[] civs;

    Civ civ(final int continent) {
        Civ c = civs[continent];
        if (c != null)
            return c;
        final RiverNet net = net(continent);
        synchronized (netLocks[continent]) {
            c = civs[continent];
            if (c == null) {
                c = new Civ(s, model.settings.seaLevel(), continent, net, this::terrainHeight, this::land, model::lakeRisk);
                civs[continent] = c;
            }
        }
        return c;
    }

    /** True if something built lies within {@code margin} blocks of (x, z) (keeps lakes away from it). */
    boolean occupied(final int x, final int z, final float margin) {
        final int cell = tmps.get().cell;
        final int ci = cell >= 1024 ? -1 : planet.continents.nearest(x, z);
        return ci >= 0 && civ(ci).occupied(x, z, margin, cell == 0);
    }

    /** See {@link TerrainModel#farRoad}. */
    float farRoad(final int x, final int z, final int cell) {
        final int ci = planet.continents.nearest(x, z);
        return ci < 0 || net(ci) == null ? 0f : civ(ci).farRoad(x, z, cell);
    }

    /** See {@link TerrainModel#farCity}. Only for continents whose cities are known already: far samples must stay cheap. */
    float farCity(final int x, final int z, final int cell, final int continent, final float[] sky) {
        return continent < 0 || continent >= civs.length || civs[continent] == null ? 0f : civs[continent].farCity(x, z, cell, sky);
    }

    String cityShape(final int x, final int z) {
        final int ci = planet.continents.nearest(x, z);
        final Civ.City c = ci < 0 ? null : civ(ci).city(x, z);
        return c == null ? null : Civ.City.SHAPES[c.shape];
    }

    boolean built(final int x, final int z, final float margin) {
        final int ci = planet.continents.nearest(x, z);
        return ci >= 0 && civ(ci).occupied(x, z, margin, true, true);
    }

    int cityGround(final int x, final int z, final int continent) {
        if (continent < 0)
            return 0;
        final Civ.City c = civ(continent).city(x, z);
        if (c == null)
            return 0;
        final CityPlan.Spot o = spots.get()[0];
        CityPlan.spot(c, x, z, o);
        return o.kind;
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

    /** Terrain and climate at (x, z), without rivers, lakes or anything built. */
    private void land(final int x, final int z, final Column out) {
        final TerrainModel.Scratch sc = new TerrainModel.Scratch();
        out.lakeLevel = Float.NaN;
        terrain(x, z, out, new Noise.Sample(), sc);
        climate(x, z, out, sc);
    }

    /** The city nearest to (x, z) on any continent, as {x, z, ground}; null if the planet has none. Builds the networks it needs. */
    float[] nearestCity(final int x, final int z) {
        float[] best = null;
        double bd = Double.MAX_VALUE;
        final var cs = planet.continents;
        // continents in order of their bounding circle's distance: stop once none can hold a nearer city
        final Integer[] order = new Integer[cs.count];
        final double[] lo = new double[cs.count];
        for (int i = 0; i < cs.count; i++) {
            order[i] = i;
            lo[i] = Math.max(0.0, Math.hypot(x - cs.cx[i], z - cs.cz[i]) - cs.bound[i]);
        }
        java.util.Arrays.sort(order, (a, b) -> Double.compare(lo[a], lo[b]));
        for (final int i : order) {
            if (lo[i] >= bd)
                break;
            for (final Civ.City c : civ(i).cities) {
                final double d = Math.hypot(x - c.x, z - c.z);
                if (d < bd) {
                    bd = d;
                    best = new float[] {c.x, c.z, c.ground};
                }
            }
        }
        return best;
    }

    private float terrainHeight(final int x, final int z) {
        final Column c = new Column();
        terrain(x, z, c, new Noise.Sample(), new TerrainModel.Scratch());
        return c.height;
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
                n = new RiverNet(s, model.settings.seaLevel(), continent, cs.cx[continent], cs.cz[continent], cs.bound[continent], planet.riverCell, this::sampleNode, this::terrainHeight);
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

        float hills = 0f;
        out.oldFault = 0;
        out.oldFaultAge = 0f;
        out.oldFaultDist = Float.MAX_VALUE;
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
            final float lowland = 2f + inland * 110f + h01 * h01 * 70f * (0.35f + inland) * landT
                + fbm(sub(s, 22), xi, xf, zi, zf, 256, 3, 0.5f) * 5f;
            hills = hills(xi, xf, zi, zf, tmp) * smoothstep(0f, 0.012f, c);
            // old worn highlands inside the continents, away from today's plate boundaries
            final float hiN = smoothstep(0.15f, 0.55f, fbm(sub(s, 70), xi, xf, zi, zf, 49_152 * ms, 3, 0.5f)) * inland;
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
            final float quiet = landT * (1f - 0.75f * clamp(fo.mountain, 0f, 1f));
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
        sc.plat = 0f;
        sc.inland = inland;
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
        Climate.compute(planet, x, z, cf, metres, t.shadow, t.co);
        out.zone = t.co.zone;
        out.tempC = t.co.tempC;
        out.rain = t.co.rain;
        out.temperature = t.co.tParam;
        out.humidity = t.co.hParam;
    }
}
