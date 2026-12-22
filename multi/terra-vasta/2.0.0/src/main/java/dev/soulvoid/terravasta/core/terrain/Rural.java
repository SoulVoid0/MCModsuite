package dev.soulvoid.terravasta.core.terrain;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import dev.soulvoid.terravasta.core.noise.Noise;
import dev.soulvoid.terravasta.core.planet.Climate;
import dev.soulvoid.terravasta.core.terrain.Civ.City;
import dev.soulvoid.terravasta.core.terrain.Civ.Farm;
import dev.soulvoid.terravasta.core.terrain.Civ.Fence;
import dev.soulvoid.terravasta.core.terrain.Civ.Site;
import dev.soulvoid.terravasta.core.terrain.RoadNet.Road;

/**
 * The countryside of one cell of the river network (12 km across on a vast planet): hamlets at road junctions, small
 * towns beside the roads far from the cities, side roads that branch off into the empty country between the main ones,
 * service stations on the highways, a farm here and there, and lone buildings scattered through the woods and plains
 * (log cabins, lodges, lookout towers, ruined cottages and chapels, shacks). Nothing stands alone: every town, farm and
 * building has a road or lane that leads to the nearest road, or to a lane that does, and what cannot be reached is not
 * built. Everything lies inside the cell, so cells never depend on each other. Immutable once built.
 */
final class Rural {

    final Farm[] farms;
    final Site[] sites;
    /** The lanes, and the side roads (country roads) of this cell. */
    final Road[] lanes;
    final City[] towns;

    private final Civ civ;
    private final int s, sea;
    private final double x0, z0, x1, z1;
    private final List<Farm> farmList = new ArrayList<>();
    private final List<Site> siteList = new ArrayList<>();
    private final List<Road> laneList = new ArrayList<>(), sideList = new ArrayList<>();
    private final List<City> townList = new ArrayList<>();
    /** The main roads near the cell and its own side roads. */
    private final List<Road> roads;
    private final List<City> near = new ArrayList<>();
    private final Column tmp = new Column();

    /** Longest lane (straight-line blocks); nothing is built farther from every road. */
    private static final float LANE_MAX = 3_600f;
    /** Lone buildings are looked for on a grid of this many cells across the river cell. */
    private static final int GRID = 7;

    Rural(final Civ civ, final int cx, final int cz) {
        this.civ = civ;
        this.sea = civ.sea;
        this.s = Noise.hash3(sub(civ.s, 50), cx, 1, cz);
        final int cell = civ.net.cell;
        x0 = (double) cx * cell;
        z0 = (double) cz * cell;
        x1 = x0 + cell;
        z1 = z0 + cell;
        final int gx = cx - civ.net.ox, gz = cz - civ.net.oz;
        boolean land = false;
        for (int dz = -1; dz <= 1; dz++)
            for (int dx = -1; dx <= 1; dx++) {
                final int ax = gx + dx, az = gz + dz;
                land |= ax >= 0 && az >= 0 && ax < civ.net.nx && az < civ.net.nz && civ.net.land[az * civ.net.nx + ax];
            }
        if (!land) {
            roads = new ArrayList<>();
        } else {
            for (final City c : civ.cities)
                if (c.x > x0 - 14_000 - c.reach && c.x < x1 + 14_000 + c.reach && c.z > z0 - 14_000 - c.reach && c.z < z1 + 14_000 + c.reach)
                    near.add(c);
            roads = new ArrayList<>(civ.roads.near((x0 + x1) / 2, (z0 + z1) / 2, cell / 2f + 60f));
            if (gx >= 0 && gz >= 0 && gx < civ.net.nx && gz < civ.net.nz) {
                hamlet(gz * civ.net.nx + gx);
                towns();
                sideRoads(civ.net.zone[gz * civ.net.nx + gx]);
            }
            stations();
            farms();
            loneBuildings();
        }
        farms = farmList.toArray(new Farm[0]);
        sites = siteList.toArray(new Site[0]);
        towns = townList.toArray(new City[0]);
        laneList.addAll(sideList);
        lanes = laneList.toArray(new Road[0]);
    }

    private static float rnd(final int seed, final int k) {
        return (hash(sub(seed, k)) >>> 8) * 0x1.0p-24f;
    }

    private boolean inside(final double x, final double z, final float margin) {
        return x > x0 + margin && x < x1 - margin && z > z0 + margin && z < z1 - margin;
    }

    // ------------------------------------------------------------------ hamlets and service stations

    /** A handful of houses along the roads that meet at a junction. */
    private void hamlet(final int node) {
        final RoadNet rn = civ.roads;
        if (!rn.open[node] || rn.cityAt[node] >= 0 || rn.degree(node) < 2)
            return;
        final int zone = civ.net.zone[node];
        if (rnd(s, 1) > (zone == Climate.POLAR ? 0.08f : zone == Climate.DRY ? 0.2f : 0.45f))
            return;
        final float crowd = 0.35f + 0.45f * rnd(s, 2);
        boolean chapel = rnd(s, 3) < 0.6f, station = rnd(s, 4) < 0.5f, well = true;
        for (int dir = 0; dir < 8; dir++) {
            if (rn.cls(node, dir) < 0)
                continue;
            final Road r = rn.road(rn.edge(node, dir));
            final boolean fwd = dir < 4; // the junction is the road's first or its last point
            final int n = r.x.length;
            for (int k = 1; k <= 7 && k + 1 < n; k++) {
                final int i = fwd ? k : n - 1 - k, j = fwd ? k + 1 : n - 2 - k;
                if (!r.open(i))
                    break;
                for (int side = -1; side <= 1; side += 2) {
                    final int h = Noise.hash3(s, dir * 16 + k, 2, side);
                    if (rnd(h, 1) > crowd * (1.15f - 0.1f * k))
                        continue;
                    final float p = rnd(h, 2);
                    int kind = p < 0.5f ? SitePlan.HOUSE : p < 0.7f ? SitePlan.COTTAGE : p < 0.9f ? SitePlan.SHACK : SitePlan.CABIN;
                    if (zone == Climate.DRY)
                        kind = p < 0.75f ? SitePlan.ADOBE : SitePlan.SHACK;
                    if (well && k > 1 && p > 0.55f) {
                        kind = SitePlan.WELL;
                        well = false;
                    } else if (chapel && k > 1) {
                        kind = SitePlan.CHAPEL;
                        chapel = false;
                    } else if (station && r.cls > 0) {
                        kind = SitePlan.STATION;
                        station = false;
                    }
                    final double tx = r.x[j] - r.x[i], tz = r.z[j] - r.z[i];
                    beside(r, i, tx, tz, side, kind, h, zone, 5f + 8f * rnd(h, 3));
                }
            }
        }
    }

    /** Service stations now and then along the highways. */
    private void stations() {
        for (final Road r : roads) {
            if (r.cls != RoadNet.HIGHWAY)
                continue;
            for (int i = 20; i + 20 < r.x.length; i += 40) {
                if (!r.open(i) || !inside(r.x[i], r.z[i], 60f))
                    continue;
                final int h = Noise.hash3(civ.s, (int) Math.floor(r.x[i]), 3, (int) Math.floor(r.z[i]));
                if (rnd(h, 1) < 0.3f)
                    beside(r, i, r.x[i + 1] - r.x[i], r.z[i + 1] - r.z[i], rnd(h, 2) < 0.5f ? 1 : -1, SitePlan.STATION, h, civ.net.zone[node(r.x[i], r.z[i])], 10f);
            }
        }
    }

    private int node(final double x, final double z) {
        return civ.roads.node(x, z);
    }

    /** Puts a building next to point i of a road, facing it, with a short lane to it. */
    private void beside(final Road r, final int i, final double tx, final double tz, final int side, final int kind, final int seed, final int zone,
                        final float gap) {
        final double tl = Math.hypot(tx, tz), nx = -tz / tl * side, nz = tx / tl * side; // away from the road
        // the building faces the road, as nearly as one of the four directions can
        final int rot = Math.abs(nx) > Math.abs(nz) ? (nx > 0 ? 1 : 3) : (nz > 0 ? 2 : 0);
        final int a = SitePlan.halfWidth(kind), b = SitePlan.halfDepth(kind);
        final double off = RoadNet.HALF[r.cls] + gap + ((rot & 1) == 0 ? a * Math.abs(nx) + b * Math.abs(nz) : b * Math.abs(nx) + a * Math.abs(nz));
        final int x = (int) Math.floor(r.x[i] + nx * off), z = (int) Math.floor(r.z[i] + nz * off);
        final Site t = fit(x, z, kind, rot, seed, zone, 9f, r.y[i]);
        if (t == null || Math.abs(t.ground - r.y[i]) > 3f + 0.15f * (float) off)
            return;
        join(t, 400f);
    }

    // ------------------------------------------------------------------ small towns

    /** At most this many towns in a cell, those at the end of side roads not counted. */
    private static final int TOWNS = 3;

    /** Towns beside the roads, out of sight of the cities. */
    private void towns() {
        for (final Road r : List.copyOf(roads))
            for (int i = 10; i + 10 < r.x.length && townList.size() < TOWNS; i += 10) {
                if (!r.open(i) || !inside(r.x[i], r.z[i], 120f))
                    continue;
                final int h = Noise.hash3(civ.s, (int) Math.floor(r.x[i]), 8, (int) Math.floor(r.z[i]));
                final int zone = civ.net.zone[node(r.x[i], r.z[i])];
                if (rnd(h, 1) > (zone == Climate.POLAR ? 0.012f : zone == Climate.DRY ? 0.04f : zone == Climate.TEMPERATE ? 0.1f : 0.08f))
                    continue;
                final int side = rnd(h, 2) < 0.5f ? 1 : -1;
                if (!townBeside(r, i, side, h, zone))
                    townBeside(r, i, -side, sub(h, 9), zone);
            }
    }

    private boolean townBeside(final Road r, final int i, final int side, final int seed, final int zone) {
        final double tx = r.x[i + 1] - r.x[i - 1], tz = r.z[i + 1] - r.z[i - 1], tl = Math.hypot(tx, tz), nx = -tz / tl * side, nz = tx / tl * side;
        final City plan = plan(seed, zone, (float) tx, (float) tz);
        // as near the road as its houses allow, and a little farther
        for (float off = 40f; off < plan.reach + 80f; off += 8f) {
            final int x = (int) Math.floor(r.x[i] + nx * off), z = (int) Math.floor(r.z[i] + nz * off);
            if (roadThrough(plan, x, z, r))
                continue;
            off += 40f * rnd(seed, 5);
            return town(plan, (int) Math.floor(r.x[i] + nx * off), (int) Math.floor(r.z[i] + nz * off), r.y[i], 500f);
        }
        return false;
    }

    /** A town of at least three street blocks and ten houses, most of them small. */
    private static City plan(final int seed, final int zone, final float alongX, final float alongZ) {
        final float k = rnd(seed, 4);
        for (float size = 52f + 118f * k * k; ; size += 12f) {
            final City c = City.town(0, 0, size, 0, seed, zone, alongX, alongZ);
            if (c.size() >= 3 && CityPlan.houses(c) >= 10)
                return c;
        }
    }

    /** True if a road runs over the level ground of a town laid out at (x, z). */
    private static boolean roadThrough(final City plan, final int x, final int z, final Road r) {
        final float m = plan.reach + 20f;
        if (r.minX > x + m || r.maxX < x - m || r.minZ > z + m || r.maxZ < z - m)
            return false;
        final int n = Math.max(1, Math.round(r.step / 11f));
        for (int i = 0; i + 1 < r.x.length; i++) {
            if (Math.abs(r.x[i] - x) > m + r.step || Math.abs(r.z[i] - z) > m + r.step)
                continue;
            for (int k = 0; k < n; k++)
                if (plan.t(r.x[i] + (r.x[i + 1] - r.x[i]) * k / n - x + plan.x, r.z[i] + (r.z[i + 1] - r.z[i]) * k / n - z + plan.z) < 1.03f + 0.007f * RoadNet.HALF[r.cls])
                    return true;
        }
        return false;
    }

    /**
     * Builds a town laid out as {@code plan} at (x, z) with a road of its own to the nearest road, at most {@code max}
     * blocks away: on fairly level dry land, clear of everything else. {@code road}: height of the road it lies beside, NaN
     * if none is near. False if the place will not do.
     */
    private boolean town(final City plan, final int x, final int z, final float road, final float max) {
        final float reach = plan.reach;
        if (!inside(x, z, reach + 30f) || civ.lakes.cost(x, z) > 0f)
            return false;
        for (final City c : near)
            if (Math.hypot(x - c.x, z - c.z) < c.reach + reach + (c.town ? 1_800f : 2_500f))
                return false;
        for (final Site b : siteList)
            if (Math.hypot(x - b.x, z - b.z) < reach + 24f)
                return false;
        for (final Road r : roads)
            if (roadThrough(plan, x, z, r))
                return false;
        for (final Road r : laneList)
            if (roadThrough(plan, x, z, r))
                return false;
        float sum = 0f, lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        int n = 0;
        for (int k = 0; k < 49; k++) {
            final int dx = Math.round((k % 7 - 3) * reach / 3f), dz = Math.round((k / 7 - 3) * reach / 3f), px = x + dx, pz = z + dz;
            if (plan.t(plan.x + dx, plan.z + dz) > 1.2f)
                continue;
            final float g = civ.heights.at(px, pz);
            sum += g;
            n++;
            lo = Math.min(lo, g);
            hi = Math.max(hi, g);
            if (hi - lo > 22f + 0.05f * reach || lo < sea + 4f || wet(px, pz, g) || civ.lakes.cost(px, pz) > 0f)
                return false;
        }
        final City c = plan.at(x, z, Math.round(road == road ? lerp(sum / n, road, 0.25f) : sum / n));
        // the road: out along the main street that leads most nearly to the nearest road
        final double[] to = nearest(x, z, reach + max);
        if (to == null)
            return false;
        final int k = c.gateTowards((float) (to[0] - x), (float) (to[1] - z));
        final double ax = c.axisX(k), az = c.axisZ(k);
        final float g = c.gate[k];
        final double[] end = nearest(x + ax * (g + 12f), z + az * (g + 12f), max);
        if (end == null)
            return false;
        final List<double[]> through = new ArrayList<>();
        through.add(new double[] {x, z});
        through.add(new double[] {x + ax * g, z + az * g});
        if (end[3] > 40f)
            through.add(new double[] {x + ax * (g + 16f), z + az * (g + 16f)});
        through.add(new double[] {end[0], end[1]});
        final Road out = civ.roads.country(through, through.size() - 1, c.ground, g + 4f, (float) end[2], c.seed, obstacles(null, null));
        if (Math.abs(c.ground - end[2]) > 0.13f * (end[3] + 8f) || !goodSide(out, c, g, false, true, max < 1_000f ? 9f : 1e9f))
            return false;
        townList.add(c);
        near.add(c);
        addRoad(out);
        return true;
    }

    // ------------------------------------------------------------------ side roads

    private void addRoad(final Road r) {
        sideList.add(r);
        roads.add(r);
    }

    /**
     * Country roads that leave the main ones for the emptiest parts of the cell: some end in a town, some at a lone
     * building, others go on until they meet the next road.
     */
    private void sideRoads(final int zone) {
        final float many = zone == Climate.POLAR ? 1.2f : zone == Climate.DRY ? 2.2f : zone == Climate.TEMPERATE ? 4.2f : 3.4f;
        final int n = Math.round(many * (0.6f + 0.7f * rnd(s, 200)));
        for (int k = 0; k < n; k++) {
            final int h = sub(s, 210 + k);
            // farthest from every road
            double bx = 0, bz = 0;
            double[] from = null;
            float best = 0f;
            for (int q = 0; q < 22; q++) {
                final double x = x0 + 400 + (x1 - x0 - 800) * rnd(h, 2 * q + 1), z = z0 + 400 + (z1 - z0 - 800) * rnd(h, 2 * q + 2);
                final double[] end = nearest(x, z, 6_000f);
                if (end == null || end[3] < 900f)
                    continue;
                final float score = (float) Math.min(end[3], 4_000f) * (0.5f + 0.5f * rnd(h, 60 + q));
                if (score <= best)
                    continue;
                final float g = civ.heights.at((int) x, (int) z);
                if (g < sea + 5f || Math.abs(g - end[2]) > 0.12f * end[3] || inCity(x, z) || civ.lakes.cost(x, z) > 0f || wet((int) x, (int) z, g))
                    continue;
                best = score;
                bx = x;
                bz = z;
                from = end;
            }
            if (from == null)
                continue;
            final float kind = rnd(h, 90);
            final int px = (int) Math.floor(bx), pz = (int) Math.floor(bz);
            if (kind < 0.45f && town(plan(h, zone, rnd(h, 91) - 0.5f, rnd(h, 92) - 0.5f), px, pz, Float.NaN, 6_000f))
                continue;
            final List<double[]> through = new ArrayList<>();
            through.add(new double[] {from[0], from[1]});
            through.add(new double[] {bx, bz});
            final double[] on = kind < 0.75f ? onward(bx, bz, from) : null;
            if (on != null) {
                through.add(new double[] {on[0], on[1]});
                final Road r = civ.roads.country(through, 1, (float) from[2], 0f, (float) on[2], h, obstacles(null, null));
                if (goodSide(r, null, 0f, true, true, 1e9f)) {
                    addRoad(r);
                    continue;
                }
                through.remove(2);
            }
            // to a building at its end, which looks back along the road
            final double dx = bx - from[0], dz = bz - from[1], dl = Math.hypot(dx, dz);
            final Site b = lone((int) Math.floor(bx + dx / dl * 34), (int) Math.floor(bz + dz / dl * 34), sub(h, 93));
            if (b == null)
                continue;
            final Road r = civ.roads.country(through, 1, (float) from[2], 0f, b.ground, h, obstacles(b, null));
            if (!goodSide(r, null, 0f, true, false, 1e9f) || crosses(r, b, 4f))
                continue;
            addRoad(r);
            final int rot = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? 1 : 3) : (dz > 0 ? 2 : 0);
            final Site t = fit(b.x, b.z, b.kind, rot, b.seed, b.zone, 8f, Float.NaN);
            if (t == null || !join(t, 300f)) { // a road to nowhere is not worth building
                roads.remove(roads.size() - 1);
                sideList.remove(sideList.size() - 1);
            }
        }
    }

    /** The nearest road from (x, z) in any direction but back towards {@code from}, or null. */
    private double[] onward(final double x, final double z, final double[] from) {
        final double fx = from[0] - x, fz = from[1] - z, fl = Math.hypot(fx, fz);
        double best = 5_000.0 * 5_000.0;
        double[] o = null;
        for (final Road r : roads)
            for (int i = 1; i + 1 < r.x.length; i++) {
                final double dx = r.x[i] - x, dz = r.z[i] - z, d = dx * dx + dz * dz;
                if (d < best && d > 600 * 600 && (dx * fx + dz * fz) / (Math.sqrt(d) * fl) < 0.1 && r.open(i) && inside(r.x[i], r.z[i], 40f) && !inCity(r.x[i], r.z[i])) {
                    best = d;
                    o = new double[] {r.x[i], r.z[i], r.y[i], Math.sqrt(d)};
                }
            }
        return o;
    }

    /**
     * True if a finished side road keeps to open ground and meets other roads only where it begins or ends on one.
     *
     * @param town the town it starts in (up to {@code gate} blocks from its first point), or null
     * @param deep how far it may run under the ground
     */
    private boolean goodSide(final Road r, final City town, final float gate, final boolean fromRoad, final boolean toRoad, final float deep) {
        if (r.deepest() > deep)
            return false;
        final int n = r.x.length;
        for (int i = 0; i < n; i++) {
            final double x = r.x[i], z = r.z[i];
            final float ds = i * r.step, de = (n - 1 - i) * r.step;
            if (!inside(x, z, 12f) || civ.lakes.cost(x, z) > 0f)
                return false;
            if (town != null) {
                if (ds > gate + 8f && town.t(x, z) < 0.9f)
                    return false;
                if (ds <= gate)
                    continue;
            }
            if (inCity(x, z))
                return false;
            for (final Site b : siteList)
                if (b.dist(x, z) < 9f)
                    return false;
            if (fromRoad && ds < 60f || toRoad && de < 60f)
                continue;
            for (final Road q : roads)
                if (q.dist(x, z, 40f, null) < 40f)
                    return false;
            for (final Road q : laneList)
                if (q.dist(x, z, 24f, null) < 24f)
                    return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ farms

    private void farms() {
        for (final Road r : roads)
            for (int i = 6; i + 6 < r.x.length; i += 5) {
                if (!r.open(i) || !inside(r.x[i], r.z[i], 130f))
                    continue;
                final int h = Noise.hash3(civ.s, (int) Math.floor(r.x[i]), 4, (int) Math.floor(r.z[i]));
                final int zone = civ.net.zone[node(r.x[i], r.z[i])];
                if (zone == Climate.POLAR)
                    continue;
                float city = 0f;
                for (final City c : near)
                    if (!c.town)
                        city = Math.max(city, smoothstep(8_000f, 2_500f, (float) Math.hypot(c.x - r.x[i], c.z - r.z[i])));
                final float fertile = fbm(sub(civ.s, 51), (int) r.x[i], 0f, (int) r.z[i], 0f, 9_000, 2, 0.5f);
                float p = 0.009f + 0.07f * smoothstep(0.02f, 0.4f, fertile) + 0.02f * city;
                p *= zone == Climate.DRY ? 0.15f : zone == Climate.CONTINENTAL ? 0.7f : 1f;
                for (int side = -1; side <= 1; side += 2)
                    if (rnd(h, 10 + side) < p)
                        farm(r, i, side, Noise.hash3(h, side, 5, 0));
            }
    }

    /** Farms keep this far from each other. */
    private static final float FARM_SPACE = 900f;

    private void farm(final Road r, final int i, final int side, final int seed) {
        final double tx = r.x[i + 1] - r.x[i], tz = r.z[i + 1] - r.z[i], tl = Math.hypot(tx, tz);
        final double nx = -tz / tl * side, nz = tx / tl * side;
        final int w = 108 + (int) (76 * rnd(seed, 1)), d = 96 + (int) (64 * rnd(seed, 2));
        final double off = RoadNet.HALF[r.cls] + 13f + 16f * rnd(seed, 3) + 0.5 * w * Math.abs(nx) + 0.5 * d * Math.abs(nz);
        final int fx = (int) Math.floor(r.x[i] + nx * off - 0.5 * w), fz = (int) Math.floor(r.z[i] + nz * off - 0.5 * d);
        if (!inside(fx, fz, 40f) || !inside(fx + w, fz + d, 40f))
            return;
        // the yard lies in the corner nearest the road, its gate towards it
        final boolean east = Math.abs(nx) < 0.3 ? rnd(seed, 4) < 0.5f : nx < 0, south = Math.abs(nz) < 0.3 ? rnd(seed, 5) < 0.5f : nz < 0;
        final int corner = (east ? 1 : 0) | (south ? 2 : 0);
        Farm f = new Farm(fx, fz, w, d, 0, seed, corner);
        for (final Farm o : farmList)
            if (Math.hypot(fx - o.x0, fz - o.z0) < FARM_SPACE)
                return;
        for (final Site b : siteList)
            if (f.dist(b.x, b.z) < 30f + Math.max(b.hx, b.hz))
                return;
        for (final Road q : roads)
            if (touches(q, f, 9f))
                return;
        for (final Road q : laneList)
            if (touches(q, f, 9f))
                return;
        for (final City c : near)
            if (c.town && f.dist(c.x, c.z) < c.reach)
                return;
        for (final City c : near)
            for (int k = 0; k < 9; k++)
                if (Math.hypot(fx - c.x, fz - c.z) < c.reach + 300f && c.t(fx + k % 3 * 0.5 * w, fz + k / 3 * 0.5 * d) < 1.32f)
                    return;
        float sum = 0f, lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        for (int k = 0; k < 25; k++) {
            final int x = fx + k % 5 * w / 4, z = fz + k / 5 * d / 4;
            final float g = civ.heights.at(x, z);
            lo = Math.min(lo, g);
            hi = Math.max(hi, g);
            sum += g;
            if (hi - lo > 26f || lo < sea + 3f || (k & 1) == 0 && wet(x, z, g))
                return;
        }
        f = new Farm(fx, fz, w, d, Math.round(sum / 25f), seed, corner);
        // the lane: out of the gate and to the road
        final double gx = FarmPlan.wx(f, 23) + (east ? 0.0 : 1.0), gz = FarmPlan.wz(f, 0) + 0.5;
        final float out = south ? 1f : -1f;
        final double[] end = nearest(gx, gz + 12f * out, 420f);
        if (end == null)
            return;
        final Road lane = civ.roads.lane(gx, gz + out, 0f, out, f.ground, end[0], end[1], (float) end[2], seed, obstacles(null, f));
        if (!good(lane, null, f))
            return;
        farmList.add(f);
        laneList.add(lane);
    }

    /** True if a road runs within {@code margin} blocks of a farm. */
    private static boolean touches(final Road r, final Farm f, final float margin) {
        final float m = margin + RoadNet.HALF[r.cls];
        if (r.minX - m > f.x0 + f.w || r.maxX + m < f.x0 || r.minZ - m > f.z0 + f.d || r.maxZ + m < f.z0)
            return false;
        for (int i = 0; i + 1 < r.x.length; i++)
            for (int k = 0; k < 2; k++)
                if (f.dist(r.x[i] + 0.5 * k * (r.x[i + 1] - r.x[i]), r.z[i] + 0.5 * k * (r.z[i + 1] - r.z[i])) < m + 0.2f * r.step)
                    return true;
        return false;
    }

    /** True where a river (or its valley) cuts into ground of height {@code g}. */
    private boolean wet(final int x, final int z, final float g) {
        tmp.height = g;
        tmp.elevation = g - sea;
        tmp.lakeLevel = Float.NaN;
        tmp.riverKind = 0;
        tmp.river = 0f;
        tmp.continent = 0.5f;
        civ.net.apply(x, z, tmp);
        return tmp.riverKind != 0 || tmp.lakeLevel == tmp.lakeLevel || tmp.height < g - 1.5f;
    }

    // ------------------------------------------------------------------ lone buildings

    private void loneBuildings() {
        final List<Site> cand = new ArrayList<>();
        final List<Float> dist = new ArrayList<>();
        final float sub = (float) (x1 - x0) / GRID;
        for (int gz = 0; gz < GRID; gz++)
            for (int gx = 0; gx < GRID; gx++) {
                final int h = Noise.hash3(s, gx, 6, gz);
                if (rnd(h, 1) > 0.85f)
                    continue;
                for (int k = 0; k < 4; k++) {
                    final int x = (int) Math.floor(x0 + (gx + 0.06 + 0.88 * rnd(h, 10 + 3 * k)) * sub), z = (int) Math.floor(z0 + (gz + 0.06 + 0.88 * rnd(h, 11 + 3 * k)) * sub);
                    final Site t = lone(x, z, Noise.hash3(h, k, 7, 0));
                    if (t == null)
                        continue;
                    final double[] end = nearest(x, z, 1e9f);
                    cand.add(t);
                    dist.add(end == null ? Float.MAX_VALUE : (float) end[3]);
                    break;
                }
            }
        // those nearest the roads first: the others' lanes may branch off theirs
        while (!cand.isEmpty()) {
            int b = 0;
            for (int i = 1; i < cand.size(); i++)
                if (dist.get(i) < dist.get(b))
                    b = i;
            final Site c = cand.remove(b);
            dist.remove(b);
            // facing the way its lane will come
            final double[] end = nearest(c.x, c.z, LANE_MAX);
            int rot = c.rot;
            if (end != null) {
                final double dx = end[0] - c.x, dz = end[1] - c.z;
                rot = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? 3 : 1) : (dz > 0 ? 0 : 2);
            }
            final Site t = fit(c.x, c.z, c.kind, rot, c.seed, c.zone, 8f, Float.NaN);
            if (t != null)
                join(t, LANE_MAX);
        }
    }

    /** What would stand at (x, z), by climate and vegetation; null if nothing can. */
    private Site lone(final int x, final int z, final int seed) {
        if (!inside(x, z, 60f))
            return null;
        final float g = civ.heights.at(x, z);
        if (g < sea + 4f || civ.lakes.cost(x, z) > 0f || wet(x, z, g))
            return null;
        final Column c = tmp;
        civ.land.at(x, z, c);
        final float p = rnd(seed, 1);
        final int kind, zone = c.zone;
        if (zone == Climate.POLAR) {
            if (p > 0.4f)
                return null;
            kind = p < 0.25f ? SitePlan.CABIN : SitePlan.SHACK;
        } else if (zone == Climate.DRY) {
            if (p > 0.6f)
                return null;
            kind = p < 0.42f ? SitePlan.ADOBE : p < 0.54f ? SitePlan.SHACK : SitePlan.COTTAGE;
        } else if (c.humidity > 0.08f || c.temperature < -0.2f) {
            // woods: log cabins above all
            kind = p < 0.46f ? SitePlan.CABIN : p < 0.60f ? SitePlan.LODGE : p < 0.73f ? SitePlan.LOOKOUT : p < 0.85f ? SitePlan.COTTAGE
                : p < 0.92f ? SitePlan.CHAPEL : SitePlan.SHACK;
        } else {
            kind = p < 0.28f ? SitePlan.HOUSE : p < 0.5f ? SitePlan.COTTAGE : p < 0.66f ? SitePlan.SHACK : p < 0.8f ? SitePlan.CABIN
                : p < 0.92f ? SitePlan.CHAPEL : SitePlan.LOOKOUT;
        }
        return fit(x, z, kind, (int) (rnd(seed, 2) * 4f) & 3, seed, zone, 8f, Float.NaN);
    }

    /** The building at (x, z) on level ground of its own, or null if the place is too steep, wet or taken. */
    private Site fit(final int x, final int z, final int kind, final int rot, final int seed, final int zone, final float relief, final float road) {
        Site t = new Site(x, z, 0, kind, rot, seed, zone);
        if (!inside(x, z, 40f))
            return null;
        for (final City c : near)
            if (Math.hypot(x - c.x, z - c.z) < c.reach + 200f && c.t(x, z) < 1.4f)
                return null;
        for (final Farm f : farmList)
            if (f.dist(x, z) < 26f + Math.max(t.hx, t.hz))
                return null;
        for (final Site b : siteList)
            if (Math.abs(b.x - x) < b.hx + t.hx + 5 && Math.abs(b.z - z) < b.hz + t.hz + 5)
                return null;
        for (final Road r : roads)
            if (crosses(r, t, 3f))
                return null;
        for (final Road r : laneList)
            if (crosses(r, t, 3f))
                return null;
        float sum = 0f, lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        for (int k = 0; k < 9; k++) {
            final int px = x + (k % 3 - 1) * (t.hx + 1), pz = z + (k / 3 - 1) * (t.hz + 1);
            final float g = civ.heights.at(px, pz);
            sum += g;
            lo = Math.min(lo, g);
            hi = Math.max(hi, g);
            if (hi - lo > relief || lo < sea + 3f || wet(px, pz, g))
                return null;
        }
        float g = sum / 9f;
        if (road == road) // beside a road: partly on its grade already
            g = lerp(g, road, 0.4f);
        t = new Site(x, z, Math.round(g), kind, rot, seed, zone);
        return t;
    }

    /** True if a road passes over a building's plot, or within {@code margin} blocks of it. */
    private static boolean crosses(final Road r, final Site t, final float margin) {
        final float m = margin + RoadNet.HALF[r.cls];
        if (r.minX - m > t.x + t.hx || r.maxX + m < t.x - t.hx || r.minZ - m > t.z + t.hz || r.maxZ + m < t.z - t.hz)
            return false;
        for (int i = 0; i + 1 < r.x.length; i++) {
            if (t.dist(r.x[i], r.z[i]) > m + r.step)
                continue;
            for (int k = 0; k < 8; k++)
                if (t.dist(r.x[i] + 0.125 * k * (r.x[i + 1] - r.x[i]), r.z[i] + 0.125 * k * (r.z[i + 1] - r.z[i])) < m)
                    return true;
        }
        return false;
    }

    /** Joins a building to the nearest road or lane and adds both; without a road in reach there is no building. */
    private boolean join(final Site t, final float max) {
        final int fx = t.faceX(), fz = t.faceZ();
        final int depth = SitePlan.halfDepth(t.kind);
        final double ax = t.x + 0.5 + fx * (depth + 1.0), az = t.z + 0.5 + fz * (depth + 1.0);
        final double[] end = nearest(ax, az, max);
        if (end == null)
            return false;
        final Road lane = civ.roads.lane(ax, az, fx, fz, t.ground, end[0], end[1], (float) end[2], t.seed, obstacles(t, null));
        if (!good(lane, t, null))
            return false;
        siteList.add(t);
        laneList.add(lane);
        return true;
    }

    // ------------------------------------------------------------------ lanes

    /** The nearest point of a road or lane inside this cell: {x, z, bed height, distance}; null beyond {@code max}. */
    private double[] nearest(final double x, final double z, final float max) {
        double best = (double) max * max;
        double[] o = null;
        for (int l = 0; l < 2; l++)
            for (final Road r : l == 0 ? roads : laneList)
                for (int i = 0; i < r.x.length; i++) {
                    final double dx = r.x[i] - x, dz = r.z[i] - z, d = dx * dx + dz * dz;
                    if (d < best && r.open(i) && inside(r.x[i], r.z[i], 2f) && !inCity(r.x[i], r.z[i])) {
                        best = d;
                        o = new double[] {r.x[i], r.z[i], r.y[i], 0};
                    }
                }
        if (o != null)
            o[3] = Math.sqrt(best);
        return o;
    }

    private boolean inCity(final double x, final double z) {
        for (final City c : near)
            if (Math.hypot(x - c.x, z - c.z) < c.reach + 100f && c.t(x, z) < 0.95f)
                return true;
        return false;
    }

    private RoadNet.Obstacle obstacles(final Site self, final Farm own) {
        return (x, z) -> {
            if (!inside(x, z, 30f) || inCity(x, z))
                return 40_000f;
            float c = 0f;
            for (final Farm f : farmList)
                if (f.dist(x, z) < 14f)
                    c += 6_000f;
            if (own != null && own.dist(x, z) < 4f)
                c += 6_000f;
            for (final Site b : siteList)
                if (b.dist(x, z) < 6f)
                    c += 4_000f;
            if (self != null && self.dist(x, z) < 2f)
                c += 4_000f;
            return c;
        };
    }

    /** True if a finished lane keeps to open ground: inside the cell, off farms, plots, city blocks and lakes. */
    private boolean good(final Road r, final Site self, final Farm own) {
        if (r.deepest() > 12f)
            return false; // a dirt track goes round a hill, not under it
        for (int i = 0; i < r.x.length; i++) {
            final double x = r.x[i], z = r.z[i];
            if (!inside(x, z, 1f) || inCity(x, z) || civ.lakes.cost(x, z) > 0f)
                return false;
            for (final Farm f : farmList)
                if (f.dist(x, z) < 4f)
                    return false;
            if (own != null && i > 0 && own.dist(x, z) < 1f)
                return false;
            for (final Site b : siteList)
                if (b != self && b.dist(x, z) < 3f)
                    return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ fences

    private static final int FENCE_CELL = 640;

    /**
     * The old fences that may pass through a block area: each cell of 640 blocks may hold one parcel of wood or
     * pasture once fenced off, four to six sides with some of them gone.
     */
    static Fence[] fences(final Civ civ, final int x0, final int z0, final int x1, final int z1) {
        final List<Fence> out = new ArrayList<>();
        for (int cz = Math.floorDiv(z0, FENCE_CELL); cz <= Math.floorDiv(z1, FENCE_CELL); cz++)
            for (int cx = Math.floorDiv(x0, FENCE_CELL); cx <= Math.floorDiv(x1, FENCE_CELL); cx++) {
                final int h = Noise.hash3(sub(civ.s, 60), cx, 1, cz);
                if (rnd(h, 1) > 0.42f)
                    continue;
                final int mx = cx * FENCE_CELL + FENCE_CELL / 2 + (int) (80f * (rnd(h, 2) - 0.5f)), mz = cz * FENCE_CELL + FENCE_CELL / 2 + (int) (80f * (rnd(h, 3) - 0.5f));
                final int gx = Math.floorDiv(mx, civ.net.cell) - civ.net.ox, gz = Math.floorDiv(mz, civ.net.cell) - civ.net.oz;
                if (gx < 0 || gz < 0 || gx >= civ.net.nx || gz >= civ.net.nz)
                    continue;
                final int zone = civ.net.zone[gz * civ.net.nx + gx];
                if (zone == Climate.POLAR || zone == Climate.DRY && rnd(h, 4) < 0.7f)
                    continue;
                final float g = civ.heights.at(mx, mz);
                if (g < sea(civ) + 3f || g > sea(civ) + 900f)
                    continue;
                final int n = 4 + (int) (rnd(h, 5) * 2.4f);
                final float size = 90f + 170f * rnd(h, 6), turn = rnd(h, 7) * 6.2831855f, squash = 0.6f + 0.4f * rnd(h, 8);
                final float m = rnd(h, 9);
                final int mat = m < 0.42f ? (zone == Climate.CONTINENTAL ? Mat.SPRUCE_FENCE : Mat.OAK_FENCE) : m < 0.6f ? Mat.SPRUCE_FENCE : m < 0.8f ? Mat.COBBLE_WALL : Mat.MOSSY_COBBLE_WALL;
                final int[] px = new int[n], pz = new int[n];
                for (int k = 0; k < n; k++) {
                    final double a = turn + 6.2831855 * (k + 0.5 * (rnd(h, 20 + k) - 0.5)) / n;
                    final double r = size * (0.8 + 0.2 * rnd(h, 30 + k));
                    px[k] = mx + (int) Math.round(Math.cos(a) * r);
                    pz[k] = mz + (int) Math.round(Math.sin(a) * r * squash);
                }
                for (int k = 0; k < n; k++) {
                    if (rnd(h, 40 + k) < 0.18f)
                        continue; // a whole side gone
                    final int j = (k + 1) % n;
                    if (Math.min(px[k], px[j]) <= x1 && Math.max(px[k], px[j]) >= x0 && Math.min(pz[k], pz[j]) <= z1 && Math.max(pz[k], pz[j]) >= z0)
                        out.add(new Fence(px[k], pz[k], px[j], pz[j], mat, sub(h, 50 + k)));
                }
            }
        return out.toArray(new Fence[0]);
    }

    private static int sea(final Civ civ) {
        return civ.sea;
    }
}
