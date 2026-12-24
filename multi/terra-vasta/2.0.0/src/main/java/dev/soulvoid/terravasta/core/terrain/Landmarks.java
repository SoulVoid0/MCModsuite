package dev.soulvoid.terravasta.core.terrain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

import dev.soulvoid.terravasta.core.planet.Climate;

/**
 * Finds the nearest of anything the mod builds, for {@code /locate}: cities, towns, the public places and villages in the
 * cities, farms, lone buildings, road tunnels and bridges. Nothing of it is stored; what may lie near is worked out from
 * the nearest squares of the map outwards until nothing nearer can follow.
 */
public final class Landmarks {

    /** Names of what can be looked for, as in {@code terravasta:<name>}. */
    public static final String[] NAMES = {"abandoned_city", "abandoned_town", "city_village", "shopping_mall", "shopping_center", "city_park",
        "police_station", "fire_station", "hospital", "skyscraper", "apartment_building", "city_house", "farm", "log_cabin", "lodge", "lookout_tower",
        "cottage_ruin", "chapel_ruin", "shack", "country_house", "mud_brick_hut", "service_station", "well", "road_tunnel", "road_bridge",
        "city_church", "domed_hall", "stone_high_rise", "pagoda", "metro_station"};

    static final int CITY = 0, TOWN = 1, VILLAGE = 2, MALL = 3, SHOPS = 4, PARK = 5, POLICE = 6, FIRE = 7, HOSPITAL = 8, TOWER = 9, FLATS = 10, HOUSE = 11,
        FARM = 12, SITE = 13, TUNNEL = 23, BRIDGE = 24, CHURCH = 25, PAGODA = 28, METRO = 29;
    private static final int[] PLACES = {PublicPlan.VILLAGE, PublicPlan.MALL, PublicPlan.SHOPS, PublicPlan.PARK, PublicPlan.POLICE, PublicPlan.FIRE, PublicPlan.HOSPITAL};

    /** The style of the cities in which the buildings from {@link #CHURCH} on stand. */
    private static final int[] STYLE = {CityStyle.EUROPEAN, CityStyle.MEDITERRANEAN, CityStyle.EASTERN, CityStyle.ASIAN};

    /** Squares of countryside looked through on one continent at most, and for how long: the server waits for the answer. */
    private static final int MOST = 900;
    /** The same for lodges: cells without woods cost next to nothing. */
    private static final int FAR = 40_000;
    private static final long PATIENCE = 12_000_000_000L;

    /** Index of a name in {@link #NAMES}, or -1. */
    public static int kind(final String name) {
        for (int i = 0; i < NAMES.length; i++)
            if (NAMES[i].equals(name))
                return i;
        return -1;
    }

    private final int kind, x, z;
    private double best = Double.MAX_VALUE;
    private float[] found;

    private Landmarks(final int kind, final int x, final int z) {
        this.kind = kind;
        this.x = x;
        this.z = z;
    }

    private synchronized void offer(final double px, final double pz, final double y) {
        final double d = Math.hypot(px - x, pz - z);
        if (d < best) {
            best = d;
            found = new float[] {(float) px, (float) pz, (float) y};
        }
    }

    /** The nearest of a kind to (x, z) as {x, z, ground} (a public place: and x, z of the middle of its front), or null if there is none within reach. */
    static float[] nearest(final PlanetTerrain t, final int kind, final int x, final int z) {
        final Landmarks l = new Landmarks(kind, x, z);
        final long end = System.nanoTime() + PATIENCE;
        final var cs = t.planet.continents;
        // continents in order of their bounding circle's distance: stop once none can hold a nearer one. The circles overlap:
        // the one this is on comes first, or the time would run out over others
        final int here = cs.nearest(x, z);
        for (final int i : sorted(cs.count, k -> k == here ? -1.0 : Math.max(0.0, Math.hypot(x - cs.cx[k], z - cs.cz[k]) - cs.bound[k]))) {
            if (Math.max(0.0, Math.hypot(x - cs.cx[i], z - cs.cz[i]) - cs.bound[i]) >= l.best || kind > CITY && System.nanoTime() > end)
                break;
            final Civ civ = t.civ(i);
            if (kind == CITY)
                for (final Civ.City c : civ.cities)
                    l.offer(c.x, c.z, c.ground);
            else if (kind >= VILLAGE && kind <= HOUSE || kind >= CHURCH)
                l.inCities(civ, end);
            else
                l.inCountry(civ, end);
        }
        return l.found;
    }

    private static int[] sorted(final int n, final java.util.function.IntToDoubleFunction by) {
        return IntStream.range(0, n).boxed().sorted(Comparator.comparingDouble(by::applyAsDouble)).mapToInt(Integer::intValue).toArray();
    }

    // ------------------------------------------------------------------ in the cities

    private void inCities(final Civ civ, final long end) {
        for (final int i : sorted(civ.cities.length, k -> away(civ.cities[k]))) {
            final Civ.City c = civ.cities[i];
            if (away(c) >= best || found != null && System.nanoTime() > end)
                return;
            if (kind >= CHURCH && kind <= PAGODA && c.style != STYLE[kind - CHURCH])
                continue;
            // its squares of street blocks, from the nearest outwards
            final int n = PublicPlan.CELL, ku = Math.floorDiv(c.bn, n) + 1, kv = Math.floorDiv(c.bnv, n) + 1, w = 2 * ku + 1;
            final double u = c.u(x, z), v = c.v(x, z), su = n * c.pu, sv = n * c.pv;
            final java.util.function.IntToDoubleFunction far = k -> {
                final double u0 = (k % w - ku) * su, v0 = (k / w - kv) * sv;
                return Math.hypot(Math.max(0, Math.max(u0 - u, u - u0 - su)), Math.max(0, Math.max(v0 - v, v - v0 - sv)));
            };
            final CityPlan.Spot o = new CityPlan.Spot();
            for (final int k : sorted(w * (2 * kv + 1), far)) {
                if (far.applyAsDouble(k) >= best)
                    break;
                final int bu = (k % w - ku) * n, bv = (k / w - kv) * n;
                if (kind == METRO)
                    stations(c, bu, bv);
                else if (kind < TOWER) {
                    for (final PublicPlan.Place p : PublicPlan.cell(c, bu, bv).places())
                        if (p.kind == PLACES[kind - VILLAGE]) {
                            final double was = best;
                            offer(p.x(p.w / 2.0, p.d / 2.0), p.z(p.w / 2.0, p.d / 2.0), c.ground);
                            if (best < was) // and the middle of its front
                                found = new float[] {found[0], found[1], found[2], (float) p.x(p.w / 2.0, 0), (float) p.z(p.w / 2.0, 0)};
                        }
                } else
                    buildings(c, bu, bv, o);
            }
        }
    }

    private double away(final Civ.City c) {
        return Math.max(0.0, Math.hypot(x - c.x, z - c.z) - c.reach);
    }

    private void stations(final Civ.City c, final int bu0, final int bv0) {
        for (int bv = bv0; bv < bv0 + PublicPlan.CELL; bv++)
            for (int bu = bu0; bu < bu0 + PublicPlan.CELL; bu++)
                for (int q = 0; q < 2; q++) {
                    final double[] at = CityTunnels.way(c, q == 0, q == 0 ? bu : bv, q == 0 ? bv : bu);
                    if (at != null)
                        offer(at[0], at[1], c.ground);
                }
    }

    private void buildings(final Civ.City c, final int bu0, final int bv0, final CityPlan.Spot o) {
        final int district = kind >= CHURCH ? CityPlan.LANDMARK : kind == TOWER ? CityPlan.TOWERS : kind == FLATS ? CityPlan.APARTMENTS : CityPlan.HOUSES;
        for (int bv = bv0; bv < bv0 + PublicPlan.CELL; bv++)
            for (int bu = bu0; bu < bu0 + PublicPlan.CELL; bu++) {
                final float at = c.block(bu, bv);
                if (at != at)
                    continue;
                for (int j = 1; j < 6; j++)
                    for (int i = 1; i < 6; i++) {
                        final double u = (bu + i / 6.0) * c.pu, v = (bv + j / 6.0) * c.pv;
                        CityPlan.spot(c, (int) Math.floor(c.x + u * c.cos - v * c.sin), (int) Math.floor(c.z + u * c.sin + v * c.cos), o);
                        if (o.kind == 4 && o.district == district && !o.collapsed && (kind < CHURCH || o.special == kind - CHURCH + 1))
                            offer(CityPlan.worldX(c, o, o.fw / 2f, o.fd / 2f) + 0.5, CityPlan.worldZ(c, o, o.fw / 2f, o.fd / 2f) + 0.5, c.ground);
                    }
            }
    }

    // ------------------------------------------------------------------ in the country

    private void inCountry(final Civ civ, final long end) {
        final int cell = civ.net.cell, w = civ.net.nx;
        final double[] far = new double[w * civ.net.nz];
        final List<Integer> land = new ArrayList<>();
        for (int k = 0; k < far.length; k++)
            if (civ.net.land[k] && grows(civ.net.zone[k])) {
                final double x0 = (double) (k % w + civ.net.ox) * cell, z0 = (double) (k / w + civ.net.oz) * cell;
                far[k] = Math.hypot(Math.max(0, Math.max(x0 - x, x - x0 - cell)), Math.max(0, Math.max(z0 - z, z - z0 - cell)));
                if (far[k] < best)
                    land.add(k);
            }
        land.sort(Comparator.comparingDouble(k -> far[k]));
        final int step = 12; // at a time
        for (int n = 0; n < Math.min(kind == SITE + SitePlan.LODGE ? FAR : MOST, land.size()); n += step) {
            if (far[land.get(n)] >= best || System.nanoTime() > end)
                return;
            IntStream.range(n, Math.min(n + step, land.size())).parallel().forEach(i -> {
                final int k = land.get(i);
                if (far[k] < best)
                    look(civ, k % w + civ.net.ox, k / w + civ.net.oz);
            });
        }
    }

    /** Whether what is looked for occurs in a climate zone at all: huts of mud stand in dry country, lodges never do. */
    private boolean grows(final int zone) {
        return kind == SITE + SitePlan.ADOBE ? zone == Climate.DRY : kind != SITE + SitePlan.LODGE || zone != Climate.DRY;
    }

    /** Whether lodges can stand in a cell: they are built in the woods only (see {@link Rural}). */
    private static boolean woods(final Civ civ, final int cx, final int cz) {
        final int cell = civ.net.cell;
        final Column c = new Column();
        for (int k = 0; k < 5; k++) {
            final float a = k == 4 ? 0.5f : (k & 1) == 0 ? 0.2f : 0.8f, b = k == 4 ? 0.5f : k < 2 ? 0.2f : 0.8f;
            civ.land.at((int) ((cx + a) * cell), (int) ((cz + b) * cell), c);
            if (c.zone != Climate.DRY && c.zone != Climate.POLAR && (c.humidity > 0.08f || c.temperature < -0.2f))
                return true;
        }
        return false;
    }

    private void look(final Civ civ, final int cx, final int cz) {
        if (kind >= TUNNEL) {
            final int cell = civ.net.cell;
            for (final RoadNet.Road r : civ.roads.near((cx + 0.5) * cell, (cz + 0.5) * cell, cell / 2f))
                for (int i = 0; i < r.x.length; i++)
                    if (kind == TUNNEL ? RoadNet.under(r.cover[i]) >= 1f : r.cover[i] < -Civ.BANK - 3f)
                        offer(r.x[i], r.z[i], r.y[i]);
            return;
        }
        if (kind == SITE + SitePlan.LODGE && !woods(civ, cx, cz))
            return;
        final Rural r = civ.rural(cx, cz);
        if (kind == TOWN)
            for (final Civ.City c : r.towns)
                offer(c.x, c.z, c.ground);
        else if (kind == FARM)
            for (final Civ.Farm f : r.farms)
                offer(f.x0 + f.w / 2.0, f.z0 + f.d / 2.0, f.ground);
        else
            for (final Civ.Site s : r.sites)
                if (s.kind == kind - SITE)
                    offer(s.x, s.z, s.ground);
    }
}
