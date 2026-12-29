package dev.soulvoid.terravasta.core.terrain;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import dev.soulvoid.terravasta.core.noise.Noise;
import dev.soulvoid.terravasta.core.planet.Planet;

/**
 * The Terra Vasta world shape: a 2D heightfield (continents, abyssal ocean floors, shelves, seamount islands, mountain
 * ranges, plateaus, hills and rivers) plus climate fields derived from it.
 *
 * <p>Mirrored in {@code tv_terrain.glsl} for the GPU far-terrain renderer. Keep both in sync: any change here must be
 * made there too (TerrainModelTest prints reference values the client self-check compares against).
 */
public final class TerrainModel {

    private static final Map<Key, TerrainModel> MODELS = new ConcurrentHashMap<>();

    private record Key(long seed, TerrainSettings settings) {}

    public static TerrainModel get(final long seed, final TerrainSettings settings) {
        return MODELS.computeIfAbsent(new Key(seed, settings), k -> new TerrainModel(k.seed, k.settings));
    }

    /** Lets go of every world (a big continent takes about a hundred megabytes). Whoever still uses one keeps it. */
    public static void forget() {
        MODELS.clear();
    }

    public final long seed;
    /** 32-bit seed used by every noise layer (the GPU gets this one). */
    public final int s;
    public final TerrainSettings settings;

    private final int tPeriod, hPeriod, wPeriod;
    private final ThreadLocal<Cache> cache = ThreadLocal.withInitial(Cache::new);
    private final PlanetTerrain planet;
    private final Geo geo;

    private TerrainModel(final long seed, final TerrainSettings settings) {
        this.seed = seed;
        this.s = foldSeed(seed);
        this.settings = settings;
        this.tPeriod = Math.max(64, Math.round(40960 * settings.biomeScale()));
        this.hPeriod = Math.max(64, Math.round(32768 * settings.biomeScale()));
        this.wPeriod = Math.max(64, Math.round(16384 * settings.biomeScale()));
        this.planet = settings.shape() >= 3 ? new PlanetTerrain(this) : null;
        this.geo = planet == null ? null : new Geo(this);
    }

    /** Position on the planet and the climate that goes with it; null in worlds that are not planets (those have biomes). */
    public Geo geo() {
        return geo;
    }

    PlanetTerrain planetTerrain() {
        return planet;
    }

    /**
     * The ruins in the 16 x 16 columns from (x0, z0): abandoned cities, roads and bridges (shape 3; nothing in older
     * shapes). Deterministic; any thread.
     */
    public void ruins(final int x0, final int z0, final Mat.Sink sink) {
        if (planet != null)
            planet.ruins(x0, z0, sink);
    }

    /** In {@link #tunnels}: none here. */
    public static final long NO_TUNNEL = CityTunnels.NONE;

    /**
     * For each of the 4 x 4 biome cells of the chunk from (x0, z0), x first, the rows of cells (counted from height 0) that
     * belong to the tunnels under a city: lowest in the upper half, highest in the lower, or {@link #NO_TUNNEL}. Null if the
     * whole chunk has none.
     */
    public long[] tunnels(final int x0, final int z0) {
        return planet == null ? null : planet.tunnels(x0, z0);
    }

    /** Receives one far-terrain building box: centre, half width, height, wall and roof colours (RGB), shape. */
    public interface BuildingSink {
        boolean building(int x, int z, float halfWidth, float height, int wall, int roof, int shape);
    }

    /**
     * Shape 3: the buildings of the abandoned cities and farms in a block area, at least {@code minHeight} tall, as
     * boxes for the far terrain. Nothing in older shapes.
     */
    public void farBuildings(final int minX, final int minZ, final int maxX, final int maxZ, final float minHeight, final BuildingSink sink) {
        if (planet != null)
            planet.farBuildings(minX, minZ, maxX, maxZ, minHeight, sink);
    }

    /** Shape 3: the abandoned cities of the continent around (x, z) as {x, z, radius, ground} rows; none elsewhere. */
    public float[][] cities(final int x, final int z) {
        if (planet == null)
            return new float[0][];
        final int ci = planet.planet.continents.nearest(x, z);
        if (ci < 0)
            return new float[0][];
        final Civ.City[] cs = planet.civ(ci).cities;
        final float[][] out = new float[cs.length][];
        for (int i = 0; i < cs.length; i++)
            out[i] = new float[] {cs[i].x, cs[i].z, cs[i].r, cs[i].ground};
        return out;
    }

    /** Shape 3: the farmsteads within about {@code range} blocks of (x, z) as {x0, z0, width, depth, ground} rows. */
    public int[][] farms(final int x, final int z, final int range) {
        if (planet == null)
            return new int[0][];
        final int ci = planet.planet.continents.nearest(x, z);
        if (ci < 0)
            return new int[0][];
        final java.util.List<int[]> out = new java.util.ArrayList<>();
        planet.civ(ci).around(x, z, range, u -> {
            for (final Civ.Farm f : u.farms)
                out.add(new int[] {f.x0, f.z0, f.w, f.d, f.ground});
        });
        return out.toArray(new int[0][]);
    }

    /** Shape 3: the lone buildings within about {@code range} blocks of (x, z) as {x, z, ground, kind, facing} rows. */
    public int[][] buildings(final int x, final int z, final int range) {
        final int ci = planet == null ? -1 : planet.planet.continents.nearest(x, z);
        if (ci < 0)
            return new int[0][];
        final java.util.List<int[]> out = new java.util.ArrayList<>();
        planet.civ(ci).around(x, z, range, u -> {
            for (final Civ.Site b : u.sites)
                out.add(new int[] {b.x, b.z, b.ground, b.kind, b.rot});
        });
        return out.toArray(new int[0][]);
    }

    /** Names of the building kinds of {@link #buildings}. */
    public static String buildingName(final int kind) {
        return SitePlan.NAMES[kind];
    }

    /** Shape 3's planet (null in older shapes). */
    public Planet planet() {
        return planet == null ? null : planet.planet;
    }

    /**
     * The column without lakes, by shape (2 or 3). Clears the marks only some columns get (cities, roads, water), so a
     * reused column (the lake rims') never carries them over from an earlier one.
     */
    private void base(final int x, final int z, final Column out, final Noise.Sample tmp, final Scratch sc) {
        clearBuilt(out);
        out.lakeLevel = Float.NaN;
        out.riverKind = 0;
        if (planet != null)
            planet.base(x, z, out, tmp, sc);
        else
            continentalBase(x, z, out, tmp, sc);
    }

    private static void clearBuilt(final Column out) {
        out.city = 0;
        out.road = 0f;
        out.roadClass = 0;
        out.roadDist = Float.MAX_VALUE;
        out.farm = 0;
        out.site = 0;
        out.tunnel = 0;
        out.smooth = 0f;
    }

    public static int foldSeed(final long seed) {
        return Noise.hash((int) seed ^ Noise.hash((int) (seed >>> 32)));
    }

    /** Cached column at block (x, z). The returned object is reused by this thread: copy what you keep. */
    public Column column(final int x, final int z) {
        final Cache c = cache.get();
        if (c.farCell != 0) {
            final int at = ((x * 0x1f1f1f1f) ^ (z * 0x5bd1e995)) >>> (32 - Cache.FAR_BITS);
            Column f = c.far[at];
            if (f == null)
                f = c.far[at] = new Column();
            else if (c.farValid[at] == c.farTurn && f.x == x && f.z == z)
                return f;
            compute(x, z, f, c.tmp);
            c.farValid[at] = c.farTurn;
            return f;
        }
        final int slot = ((x * 0x1f1f1f1f) ^ (z * 0x5bd1e995)) >>> (32 - Cache.BITS);
        Column col = c.cols[slot];
        if (col == null) {
            col = c.cols[slot] = new Column();
        } else if (c.valid[slot] && col.x == x && col.z == z) {
            return col;
        }
        compute(x, z, col, c.tmp);
        c.valid[slot] = true;
        return col;
    }

    /**
     * Far-terrain mode for this thread, for samples every {@code cell} blocks: in planet worlds, cells of 1024 blocks or
     * more leave out rivers, lakes, cities and roads. They are finer than a texel there, and drawing the whole planet
     * would otherwise build every continent's river and road networks. Cells of 128 blocks and more leave out what is
     * smaller than they are: roads (see {@link #farRoad}), lone buildings, fences. Columns made in this mode bypass the
     * cache (so world generation never sees them). Pair with {@link #endFar}.
     */
    public void beginFar(final int cell) {
        if (planet != null && cell >= 128) {
            final Cache c = cache.get();
            c.farCell = cell;
            c.farTurn++;
            planet.far(cell);
        }
    }

    public void endFar() {
        if (planet != null) {
            cache.get().farCell = 0;
            planet.far(0);
        }
    }

    /** {@link #column} in far-terrain mode for {@code cell} (see {@link #beginFar}). Reused by this thread. */
    public Column farColumn(final int x, final int z, final int cell) {
        beginFar(cell);
        try {
            return column(x, z);
        } finally {
            endFar();
        }
    }

    /**
     * Shape 3: how much of a far-terrain cell of {@code cell} blocks centred at (x, z) a country road or highway takes
     * up, 0..1, a little more than life size so roads can be made out from afar; negative for a dirt lane (small cells
     * only). 0 for cells of 1024 blocks and up.
     */
    public float farRoad(final int x, final int z, final int cell) {
        return planet == null || cell >= 1024 ? 0f : planet.farRoad(x, z, cell);
    }

    /**
     * Shape 3: the share (0..1) of a big far-terrain cell of {@code cell} blocks centred at (x, z) that a city covers;
     * {@code sky[0]} is set to the mean height of its buildings there. One sample per cell would miss narrow cities.
     */
    float farCity(final int x, final int z, final int cell, final int continent, final float[] sky) {
        return planet == null ? 0f : planet.farCity(x, z, cell, continent, sky);
    }

    /** {@link #farCity} for the small towns along the roads, for cells of 128 to 256 blocks. */
    float farTown(final int x, final int z, final int cell, final int continent) {
        return planet == null || cell > 256 || continent < 0 ? 0f : planet.civ(continent).farTown(x, z, cell);
    }

    /** Shape 3: the small towns within about {@code range} blocks of (x, z) as {x, z, ground, reach, street blocks} rows. */
    public int[][] towns(final int x, final int z, final int range) {
        final int ci = planet == null ? -1 : planet.planet.continents.nearest(x, z);
        if (ci < 0)
            return new int[0][];
        final java.util.List<int[]> out = new java.util.ArrayList<>();
        planet.civ(ci).around(x, z, range, u -> {
            for (final Civ.City c : u.towns)
                out.add(new int[] {c.x, c.z, c.ground, (int) c.reach, c.size()});
        });
        return out.toArray(new int[0][]);
    }

    /** Shape 3: where main roads within {@code range} blocks of (x, z) enter a tunnel: {x, z, road Y, dx, dz} rows, (dx, dz) leading in (x 100). */
    public int[][] tunnels(final int x, final int z, final int range) {
        final java.util.List<int[]> out = new java.util.ArrayList<>();
        final int ci = planet == null ? -1 : planet.planet.continents.nearest(x, z);
        if (ci >= 0)
            for (final RoadNet.Road r : planet.civ(ci).roads.near(x, z, range))
                for (int i = 1; i + 4 < r.x.length; i++)
                    if (r.open(i - 1) && RoadNet.under(r.cover[i]) <= 0.5f && RoadNet.under(r.cover[i + 1]) > 0.5f && r.cover[i + 3] > 30f) {
                        final double dx = r.x[i + 1] - r.x[i], dz = r.z[i + 1] - r.z[i], l = Math.max(1e-3, Math.hypot(dx, dz));
                        out.add(new int[] {(int) r.x[i], (int) r.z[i], Math.round(r.y[i]), (int) (100 * dx / l), (int) (100 * dz / l)});
                    }
        return out.toArray(new int[0][]);
    }

    /**
     * Shape 3: a place to start on, on a highway outside a city near (x, z): {x, z, block Y of the road surface, yaw
     * towards the city}; null in older shapes or if there is no such road.
     */
    public float[] roadStart(final int x, final int z) {
        return planet == null ? null : planet.roadStart(x, z);
    }

    /**
     * Planet worlds (shape 3): start in the temperate zone, on the continent nearest the middle latitudes (and nearest
     * x = 0), at inland lowland; null if none is found.
     */
    public int[] temperateStart() {
        if (planet() == null)
            return null;
        final dev.soulvoid.terravasta.core.planet.Continents cs = planet().continents;
        final Integer[] order = new Integer[cs.count];
        for (int i = 0; i < cs.count; i++)
            order[i] = i;
        java.util.Arrays.sort(order, java.util.Comparator.comparingDouble(
            i -> Math.abs(Math.abs(cs.cz[i]) / (double) planet().half - 0.45) + Math.abs(cs.cx[i]) / (4.0 * planet().half)));
        // the bare land and its climate are enough: a whole column would lay out the rivers, cities and roads of every
        // continent that is looked at (up to half a minute each)
        final Column c = new Column();
        for (int fine = 0; fine < 2; fine++)
            for (final int i : order) {
                final int step = fine == 1 ? 2048 : Math.max(2048, (int) cs.radius[i] / 64);
                for (int r = 0; r <= (int) cs.radius[i]; r += step) {
                    final int n = Math.max(1, (int) Math.ceil(2 * Math.PI * r / step));
                    for (int k = 0; k < n; k++) {
                        final double a = k * 2 * Math.PI / n;
                        final int x = (int) (cs.cx[i] + Math.cos(a) * r), z = (int) (cs.cz[i] + Math.sin(a) * r);
                        planet.land(x, z, c);
                        if (c.zone == dev.soulvoid.terravasta.core.planet.Climate.TEMPERATE && c.continent > 0.1f && c.elevation > 3f
                            && c.elevation < 320f && c.mountain < 0.3f)
                            return new int[] {x, z};
                    }
                }
            }
        return null;
    }

    /**
     * Cost for roads and buildings of a place where a (big) lake of one of the lake cells may lie: 0 where none can.
     */
    float lakeRisk(final double x, final double z) {
        final int cell = LAKE_CELL[0], cx = (int) Math.floor(x / cell), cz = (int) Math.floor(z / cell);
        if (rnd(s, cx, cz, 100) >= LAKE_CHANCE[0])
            return 0f;
        final float r = LAKE_R0[0] + LAKE_R1[0] * rnd(s, cx, cz, 101);
        final double dx = x - (cx * cell + (int) (1.5f * r + rnd(s, cx, cz, 102) * (cell - 3f * r)));
        final double dz = z - (cz * cell + (int) (1.5f * r + rnd(s, cx, cz, 103) * (cell - 3f * r)));
        return dx * dx + dz * dz < 1.5f * r * 1.5f * r ? 2_500f : 0f;
    }

    /** Shape 3: true if a city, road, farm or lone building lies within {@code margin} blocks of (x, z). */
    public boolean built(final int x, final int z, final float margin) {
        return planet != null && planet.built(x, z, margin);
    }

    /** What lies at (x, z) in a city: 0 nothing, 1 street, 2 pavement, 3 open lot, 4 building. */
    int cityGround(final int x, final int z, final int continent) {
        return planet == null ? 0 : planet.cityGround(x, z, continent);
    }

    /** Shape 3: where highways and country roads within {@code range} blocks of (x, z) cross water: {x, z} rows. */
    public int[][] bridges(final int x, final int z, final int range) {
        final java.util.List<int[]> out = new java.util.ArrayList<>();
        final int ci = planet == null ? -1 : planet.planet.continents.nearest(x, z);
        if (ci >= 0)
            for (final RoadNet.Road r : planet.civ(ci).roads.near(x, z, range)) {
                boolean on = false;
                for (int i = 0; i < r.x.length; i++) {
                    final Column c = column((int) Math.floor(r.x[i]), (int) Math.floor(r.z[i]));
                    final boolean w = c.lakeLevel > c.height;
                    if (w && !on)
                        out.add(new int[] {c.x, c.z});
                    on = w;
                }
            }
        return out.toArray(new int[0][]);
    }

    /** Shape 3: the outline of the city at (x, z), such as "star" or "crescent"; null where there is none. */
    public String cityShape(final int x, final int z) {
        return planet == null ? null : planet.cityShape(x, z);
    }

    /** Shape 3: the abandoned city nearest to (x, z) as {x, z, ground level}, or null (other shapes, or no cities). */
    public float[] nearestCity(final int x, final int z) {
        return nearestLandmark(Landmarks.CITY, x, z);
    }

    /** Shape 3: the nearest of a kind of {@link Landmarks} to (x, z) as {x, z, ground level}, or null if there is none within reach. */
    public float[] nearestLandmark(final int kind, final int x, final int z) {
        return planet == null || kind < 0 ? null : Landmarks.nearest(planet, kind, x, z);
    }

    public float height(final int x, final int z) {
        return column(x, z).height;
    }

    private static final class Cache {
        static final int BITS = 12;
        final Column[] cols = new Column[1 << BITS];
        final boolean[] valid = new boolean[1 << BITS];
        final Noise.Sample tmp = new Noise.Sample();
        // shape 2: the column being computed, a column for lake rim samples, and lakes per cell
        final Scratch scratch = new Scratch(), rimScratch = new Scratch();
        final Column rim = new Column();
        final Lake[] lakes = new Lake[64], farLakes = new Lake[64];
        // far-terrain mode (cells of 128 blocks or more, 0 off): a few columns, good until the mode ends
        static final int FAR_BITS = 6;
        int farCell, farTurn;
        final int[] farValid = new int[1 << FAR_BITS];
        final Column[] far = new Column[1 << FAR_BITS];
    }

    /** Values of a shape-2 column the climate needs after the lakes are applied. */
    static final class Scratch {
        Scratch() {}

        int xi, zi;
        float xf, zf, hillN, plat, inland;
        /** Height the small hills add to the land (left out of the river network's nodes, see PlanetTerrain). */
        float hills;
    }

    /** A lake (or pond) of one lake cell. */
    private static final class Lake {
        int grid, cx, cz, lx, lz;
        boolean present, levelDone;
        float radius, depth, level;
    }

    /** Full computation (no cache). Mirrored in GLSL. */
    public void compute(final int x, final int z, final Column out, final Noise.Sample tmp) {
        final TerrainSettings ts = settings;
        out.x = x;
        out.z = z;
        out.cavStrength = Float.NaN;
        out.cavLayer = Integer.MIN_VALUE;
        out.lakeLevel = Float.NaN;
        out.rock = 0;
        out.rockWeight = 0f;
        clearBuilt(out);
        if (ts.continental()) {
            computeContinental(x, z, out, tmp);
            return;
        }

        // --- domain warp (integer + fraction keeps CPU and GPU exact far from the origin)
        final float wx = fbm(sub(s, 1), x, 0f, z, 0f, 8192, 3, 0.5f) * 1100f
            + fbm(sub(s, 3), x, 0f, z, 0f, 1024, 2, 0.5f) * 140f;
        final float wz = fbm(sub(s, 2), x, 0f, z, 0f, 8192, 3, 0.5f) * 1100f
            + fbm(sub(s, 4), x, 0f, z, 0f, 1024, 2, 0.5f) * 140f;
        final float fwx = (float) Math.floor(wx);
        final float fwz = (float) Math.floor(wz);
        final int xi = x + (int) fwx;
        final int zi = z + (int) fwz;
        final float xf = wx - fwx;
        final float zf = wz - fwz;

        // --- continents
        final float c = fbm(sub(s, 10), xi, xf, zi, zf, ts.continentPeriod(), 5, 0.5f) * 1.35f + ts.landBias();
        final float inland = smoothstep(0f, 0.45f, c);

        float eOcean = 0f, eLand = 0f;
        float hillN = 0f, M = 0f, R = 0f, plateau = 0f, river = 0f;

        if (c < 0.02f) {
            final float slopeT = smoothstep(0.035f, 0.11f, -c);
            float depth = lerp(3f, 140f, smoothstep(0f, 0.04f, -c));
            depth = lerp(depth, ts.oceanDepth(), slopeT);
            depth -= slopeT * 45f * fbm(sub(s, 11), xi, xf, zi, zf, 2048, 3, 0.5f);
            final float sm = ridged(sub(s, 12), xi, xf, zi, zf, 4096, 3, tmp);
            final float chain = smoothstep(0.2f, 0.6f, fbm(sub(s, 13), xi, xf, zi, zf, 16384, 2, 0.5f));
            final float peak = smoothstep(0.72f, 1f, sm) * slopeT * chain * (ts.oceanDepth() + 260f);
            eOcean = -depth + peak;
        }
        if (c > -0.02f) {
            final float landT = smoothstep(0f, 0.035f, c);
            plateau = smoothstep(0.45f, 0.75f, fbm(sub(s, 20), xi, xf, zi, zf, 6144, 2, 0.5f)) * inland * 220f;
            final float base = 2f + inland * 160f + plateau;
            hillN = fbm(sub(s, 21), xi, xf, zi, zf, 1536, 4, 0.5f);
            final float h01 = hillN * 0.5f + 0.5f;
            final float hills = h01 * h01 * 80f * (0.35f + inland);
            final float detail = fbm(sub(s, 22), xi, xf, zi, zf, 256, 3, 0.5f) * 5f;
            final int ms = ts.mountainScale();
            final float mm = fbm(sub(s, 23), xi, xf, zi, zf, 12288 * ms, 3, 0.5f);
            M = smoothstep(-0.08f, 0.30f, mm) * smoothstep(-0.01f, 0.14f, c);
            if (M > 0f) {
                R = ridged(sub(s, 24), xi, xf, zi, zf, 4096 * ms, ms > 1 ? 8 : 7, tmp);
                final float rangeVar = 0.7f + 0.45f * (fbm(sub(s, 25), xi, xf, zi, zf, 16384 * ms, 2, 0.5f) * 0.5f + 0.5f);
                final float rn = smoothstep(0.12f, 0.62f, R);
                eLand = (float) Math.pow(M, 1.2) * ts.mountainHeight() * (float) Math.pow(rn, 1.4) * rangeVar + M * 140f * R;
            }
            eLand += base + hills * landT + detail;

            // rivers: a channel down to below sea level inside a wider valley; they avoid the big ranges
            final float rv = Math.abs(fbm(sub(s, 30), xi, xf, zi, zf, 6144, 3, 0.5f));
            final float w = 0.010f + 0.008f * inland;
            final float channel = 1f - smoothstep(0f, w, rv);
            final float valley = 1f - smoothstep(0f, w * 7f, rv);
            final float k = (1f - smoothstep(0.25f, 0.6f, M)) * smoothstep(0.01f, 0.05f, c);
            final float valleyBed = Math.min(eLand, Math.max(-2f, eLand * 0.3f));
            eLand = lerp(eLand, valleyBed, valley * k);
            eLand = lerp(eLand, -6f, channel * k);
            river = channel * k;
        }

        final float e;
        if (c <= -0.02f) e = eOcean;
        else if (c >= 0.02f) e = eLand;
        else e = lerp(eOcean, eLand, smoothstep(-0.02f, 0.02f, c));

        final float height = clamp(ts.seaLevel() + e, ts.floorY(), ts.ceilingY());
        out.height = height;
        out.elevation = height - ts.seaLevel();
        out.continent = c;
        out.mountain = M;
        out.ridge = R;
        out.river = river;
        out.roughness = out.elevation > 8f ? 4f + 28f * M * R : 2f;

        // --- climate (vanilla multi-noise parameter ranges)
        float t = fbm(sub(s, 40), xi, xf, zi, zf, tPeriod, 2, 0.4f) * 1.3f;
        t -= Math.max(0f, out.elevation - 300f) / 800f;
        out.temperature = clamp(t, -1f, 1f);
        out.humidity = clamp(fbm(sub(s, 41), xi, xf, zi, zf, hPeriod, 2, 0.4f) * 1.3f, -1f, 1f);

        final float cp;
        if (c < 0f) {
            if (out.elevation < 0f) {
                final float depth = -out.elevation;
                cp = depth > 400f ? lerp(-0.6f, -0.95f, smoothstep(400f, 1800f, depth)) : (depth > 25f ? -0.32f : -0.17f);
            } else {
                final boolean mushroom = fbm(sub(s, 44), xi, xf, zi, zf, 8192, 1, 0.5f) > 0.55f;
                cp = mushroom ? -1.1f : (out.elevation < 5f ? -0.15f : 0.05f);
            }
        } else if (c < 0.02f && out.elevation < 6f) {
            cp = -0.15f;
        } else {
            cp = lerp(-0.10f, 0.95f, smoothstep(0.02f, 0.5f, c));
        }
        out.continentalness = cp;

        float er = 0.55f - 1.5f * M * (0.4f + 0.6f * R) - 0.35f * (hillN * 0.5f + 0.5f) * inland
            + 0.2f * fbm(sub(s, 42), xi, xf, zi, zf, 4096, 2, 0.5f) - plateau / 220f * 0.5f;
        out.erosion = clamp(er, -1f, 1f);

        final float sign = fbm(sub(s, 43), xi, xf, zi, zf, wPeriod, 2, 0.5f) >= 0f ? 1f : -1f;
        final float ridge01 = clamp(M * R * 1.3f + (hillN * 0.5f + 0.5f) * 0.35f, 0f, 1f);
        float mag = Math.max(0.12f, 0.6667f * ridge01);
        mag *= 1f - clamp(river * 1.5f, 0f, 1f);
        out.weirdness = sign * mag;
    }

    // ---------------------------------------------------------------- shape 2: continents (Terra Vasta 1.6)

    /** Random 0..1 for a cell, value k. Mirrored in GLSL (tv_rnd). */
    static float rnd(final int seed, final int cx, final int cz, final int k) {
        return (Noise.hash2(sub(seed, k), cx, cz) >>> 8) * 0x1.0p-24f;
    }

    /**
     * Ridged noise with one axis stretched three times (alongX: ridges run along x), for fold mountains: long parallel
     * ridges. Integer division keeps it exact on the GPU.
     */
    private static float ridgedStretch(final int seed, final int xi, final float xf, final int zi, final float zf, final int period,
                                       final int octaves, final boolean alongX, final Noise.Sample tmp) {
        if (alongX)
            return ridged(seed, Math.floorDiv(xi, 3), (Math.floorMod(xi, 3) + xf) / 3f, zi, zf, period, octaves, tmp);
        return ridged(seed, xi, xf, Math.floorDiv(zi, 3), (Math.floorMod(zi, 3) + zf) / 3f, period, octaves, tmp);
    }

    /** Volcano cone profile 0..1 at normalised distance d from the vent (pow = flank shape), with a summit crater. */
    private static float cone(final float d, final float pow) {
        final float cr = 0.07f;
        if (d < cr) {
            final float q = d / cr;
            return (float) Math.pow(1f - cr, pow) - 0.10f * (1f - q * q);
        }
        return (float) Math.pow(1f - d, pow);
    }

    private void computeContinental(final int x, final int z, final Column out, final Noise.Sample tmp) {
        final TerrainSettings ts = settings;
        final Cache cc = cache.get();
        final Scratch sc = cc.scratch;
        base(x, z, out, tmp, sc);
        final boolean lake = cc.farCell < 1024 && lakes(x, z, out, tmp, cc);

        final float height = clamp(out.height, ts.floorY(), ts.ceilingY());
        out.height = height;
        out.elevation = height - ts.seaLevel();
        if (!lake)
            out.roughness = (1f - out.smooth) * (out.elevation > 8f ? 4f + 28f * out.mountain * out.ridge : 2f);

        // --- climate (as shape 1)
        final int xi = sc.xi, zi = sc.zi;
        final float xf = sc.xf, zf = sc.zf, c = out.continent, M = out.mountain, R = out.ridge;
        if (planet != null) {
            planet.climate(x, z, out, sc);
        } else {
            float t = fbm(sub(s, 40), xi, xf, zi, zf, tPeriod, 2, 0.4f) * 1.3f;
            t -= Math.max(0f, out.elevation - 300f) / 800f;
            out.temperature = clamp(t, -1f, 1f);
            out.humidity = clamp(fbm(sub(s, 41), xi, xf, zi, zf, hPeriod, 2, 0.4f) * 1.3f, -1f, 1f);
        }
        final float cp;
        if (c < 0f) {
            if (out.elevation < 0f) {
                final float depth = -out.elevation;
                cp = depth > 400f ? lerp(-0.6f, -0.95f, smoothstep(400f, 1800f, depth)) : (depth > 25f ? -0.32f : -0.17f);
            } else {
                final boolean mushroom = fbm(sub(s, 44), xi, xf, zi, zf, 8192, 1, 0.5f) > 0.62f;
                cp = mushroom ? -1.1f : (out.elevation < 5f ? -0.15f : 0.05f);
            }
        } else if (planet != null && out.elevation < -3f && !lake && out.riverKind == 0) {
            cp = out.elevation < -25f ? -0.32f : -0.17f; // arms of the sea: fjords, sunken rifts
        } else if (c < 0.02f && out.elevation < 6f) {
            cp = -0.15f;
        } else {
            cp = lerp(-0.10f, 0.95f, smoothstep(0.02f, 0.4f, c));
        }
        out.continentalness = cp;
        final float er = 0.55f - 1.5f * M * (0.4f + 0.6f * R) - 0.35f * (sc.hillN * 0.5f + 0.5f) * sc.inland
            + 0.2f * fbm(sub(s, 42), xi, xf, zi, zf, 4096, 2, 0.5f) - sc.plat * 0.5f;
        out.erosion = clamp(er, -1f, 1f);
        final float sign = fbm(sub(s, 43), xi, xf, zi, zf, wPeriod, 2, 0.5f) >= 0f ? 1f : -1f;
        final float ridge01 = clamp(M * R * 1.3f + (sc.hillN * 0.5f + 0.5f) * 0.35f, 0f, 1f);
        float mag = Math.max(0.12f, 0.6667f * ridge01);
        mag *= 1f - clamp(out.river * 1.5f, 0f, 1f);
        out.weirdness = sign * mag;
    }

    /**
     * Shape 2 without lakes: continents a few hundred thousand blocks across in a world ocean, archipelagos and
     * volcanic islands, and mountain provinces of five kinds. Writes height (not clamped), elevation, continent,
     * mountain, ridge, river and rock. Mirrored in GLSL (tv_base2).
     */
    private void continentalBase(final int x, final int z, final Column out, final Noise.Sample tmp, final Scratch sc) {
        final TerrainSettings ts = settings;
        final float wx = fbm(sub(s, 1), x, 0f, z, 0f, 8192, 3, 0.5f) * 1100f
            + fbm(sub(s, 3), x, 0f, z, 0f, 1024, 2, 0.5f) * 140f;
        final float wz = fbm(sub(s, 2), x, 0f, z, 0f, 8192, 3, 0.5f) * 1100f
            + fbm(sub(s, 4), x, 0f, z, 0f, 1024, 2, 0.5f) * 140f;
        final float fwx = (float) Math.floor(wx);
        final float fwz = (float) Math.floor(wz);
        final int xi = x + (int) fwx;
        final int zi = z + (int) fwz;
        final float xf = wx - fwx;
        final float zf = wz - fwz;
        sc.xi = xi;
        sc.zi = zi;
        sc.xf = xf;
        sc.zf = zf;

        // continents, with bays, peninsulas and offshore islets along the coasts
        final float c = fbm(sub(s, 10), xi, xf, zi, zf, ts.continentPeriod(), 6, 0.5f) * 1.35f + ts.landBias()
            + fbm(sub(s, 14), xi, xf, zi, zf, 6144, 4, 0.55f) * 0.10f;
        final float inland = smoothstep(0f, 0.35f, c);
        final float mh = ts.mountainHeight();
        final int ms = ts.mountainScale();

        // the volcano of this cell, if any (a cone on land, a volcanic island at sea)
        final int vc = 4096 * ms;
        final int vcx = Math.floorDiv(x, vc), vcz = Math.floorDiv(z, vc);
        float vd = 2f, vh = 0f;
        if (rnd(s, vcx, vcz, 110) < 0.14f) {
            final float vr = (650f + 850f * rnd(s, vcx, vcz, 111)) * ms;
            vh = (0.3f + 0.45f * rnd(s, vcx, vcz, 112)) * mh;
            final int px = vcx * vc + (int) (vr + rnd(s, vcx, vcz, 113) * (vc - 2f * vr));
            final int pz = vcz * vc + (int) (vr + rnd(s, vcx, vcz, 114) * (vc - 2f * vr));
            final float dx = x - px, dz = z - pz;
            vd = (float) Math.sqrt(dx * dx + dz * dz) / vr;
        }

        float eOcean = 0f, eLand = 0f, hillN = 0f, M = 0f, ridge = 0f, plat = 0f, river = 0f, rockW = 0f;
        int rock = 0;

        if (c < 0.02f) {
            final float slopeT = smoothstep(0.03f, 0.09f, -c);
            float depth = lerp(3f, 160f, smoothstep(0f, 0.03f, -c));
            depth = lerp(depth, ts.oceanDepth(), slopeT);
            depth -= slopeT * 45f * fbm(sub(s, 11), xi, xf, zi, zf, 2048, 3, 0.5f);
            final float sm = ridged(sub(s, 12), xi, xf, zi, zf, 4096, 3, tmp);
            final float chain = smoothstep(0.2f, 0.6f, fbm(sub(s, 13), xi, xf, zi, zf, 16384, 2, 0.5f));
            eOcean = -depth + smoothstep(0.72f, 1f, sm) * slopeT * chain * ts.oceanDepth() * 0.8f;
            // archipelagos: clusters of small islands out at sea
            final float arch = smoothstep(0.2f, 0.55f, fbm(sub(s, 16), xi, xf, zi, zf, 24576, 2, 0.5f)) * smoothstep(0.005f, 0.04f, -c);
            if (arch > 0f) {
                final float isl = fbm(sub(s, 15), xi, xf, zi, zf, 2304, 3, 0.5f) + (arch - 1f) * 0.8f;
                if (isl > 0.18f) {
                    final float top = 5f + 60f * smoothstep(0.55f, 0.85f, isl) * (0.6f + 0.4f * fbm(sub(s, 17), xi, xf, zi, zf, 384, 2, 0.5f));
                    final float pedestal = lerp(eOcean, -24f, smoothstep(0.18f, 0.42f, isl));
                    eOcean = Math.max(eOcean, lerp(pedestal, top, smoothstep(0.42f, 0.62f, isl)));
                }
            }
            if (vd < 1f)
                eOcean = Math.max(eOcean, lerp(eOcean, vh * 0.3f, cone(vd, 0.9f)));
        }
        if (c > -0.02f) {
            final float landT = smoothstep(0f, 0.03f, c);
            hillN = fbm(sub(s, 21), xi, xf, zi, zf, 1536, 4, 0.5f);
            final float h01 = hillN * 0.5f + 0.5f;
            final float lowland = 2f + inland * 110f + h01 * h01 * 70f * (0.35f + inland) * landT
                + fbm(sub(s, 22), xi, xf, zi, zf, 256, 3, 0.5f) * 5f;
            final float mm = fbm(sub(s, 23), xi, xf, zi, zf, 12288 * ms, 3, 0.5f);
            M = smoothstep(-0.08f, 0.30f, mm) * smoothstep(-0.01f, 0.12f, c);
            float relief = 0f;
            if (M > 0f) {
                // what kind of mountains this province has
                final float pa = smoothstep(-0.12f, 0.12f, fbm(sub(s, 50), xi, xf, zi, zf, 32768 * ms, 2, 0.5f));
                final float pb = smoothstep(-0.12f, 0.12f, fbm(sub(s, 51), xi, xf, zi, zf, 32768 * ms, 2, 0.5f));
                final float wFold = pa * pb, wFault = pa * (1f - pb), wDome = (1f - pa) * pb, wPlat = (1f - pa) * (1f - pb);
                final float m12 = (float) Math.pow(M, 1.2);
                if (wFold > 0f) {
                    // fold mountains: long parallel ridges, the ridge noise stretched along the strike
                    final float o = smoothstep(-0.15f, 0.15f, fbm(sub(s, 52), xi, xf, zi, zf, 65536 * ms, 1, 0.5f));
                    final int oct = ms > 1 ? 8 : 7;
                    float rf = 0f;
                    if (o > 0f)
                        rf += o * ridgedStretch(sub(s, 24), xi, xf, zi, zf, 4096 * ms, oct, true, tmp);
                    if (o < 1f)
                        rf += (1f - o) * ridgedStretch(sub(s, 24), xi, xf, zi, zf, 4096 * ms, oct, false, tmp);
                    final float rangeVar = 0.7f + 0.45f * (fbm(sub(s, 25), xi, xf, zi, zf, 16384 * ms, 2, 0.5f) * 0.5f + 0.5f);
                    final float rn = smoothstep(0.12f, 0.62f, rf);
                    relief += wFold * (m12 * mh * (float) Math.pow(rn, 1.4) * rangeVar + M * 140f * rf);
                    ridge += wFold * rf;
                }
                if (wFault > 0f) {
                    // fault-block ranges: tilted blocks, a long gentle back slope and a steep scarp, side by side
                    final int p = 2400 * ms;
                    final float sh = fbm(sub(s, 53), xi, xf, zi, zf, 6144 * ms, 2, 0.5f) * p * 0.8f;
                    final float fsh = (float) Math.floor(sh);
                    final int u = xi + (int) fsh;
                    final float t = (Math.floorMod(u, p) + xf + (sh - fsh)) / p;
                    final int blk = Math.floorDiv(u, p);
                    final float hb = 0.55f + 0.45f * (fbm(sub(s, 54), blk * 977, 0f, zi, zf, 8192 * ms, 2, 0.5f) * 0.5f + 0.5f);
                    final float prof = smoothstep(0f, 0.8f, t) * (1f - smoothstep(0.86f, 1f, t));
                    relief += wFault * (m12 * mh * 0.6f * hb * prof + M * 40f * fbm(sub(s, 58), xi, xf, zi, zf, 512, 2, 0.5f));
                    ridge += wFault * (0.35f + 0.5f * prof);
                }
                if (wDome > 0f) {
                    // domes: broad, rounded uplifts
                    final float dv = smoothstep(-0.05f, 0.55f, fbm(sub(s, 55), xi, xf, zi, zf, 5120 * ms, 2, 0.4f));
                    relief += wDome * m12 * mh * 0.5f * (1f - (1f - dv) * (1f - dv));
                    ridge += wDome * 0.2f;
                }
                if (wPlat > 0f) {
                    // plateaus: flat-topped mesas in steps, cut by canyons
                    final float v = smoothstep(-0.15f, 0.35f, fbm(sub(s, 56), xi, xf, zi, zf, 4096 * ms, 3, 0.5f)) * 4f;
                    final float fl = (float) Math.floor(v);
                    final float terr = (fl + smoothstep(0.72f, 1f, v - fl)) * 0.25f;
                    final float canyon = 1f - smoothstep(0f, 0.045f, Math.abs(fbm(sub(s, 57), xi, xf, zi, zf, 3072 * ms, 3, 0.5f)));
                    relief += wPlat * m12 * mh * 0.42f * terr * (1f - 0.85f * canyon);
                    ridge += wPlat * 0.6f;
                    plat = wPlat * M;
                }
                float wMax = wFold;
                rock = 1;
                if (wFault > wMax) { wMax = wFault; rock = 2; }
                if (wDome > wMax) { wMax = wDome; rock = 3; }
                if (wPlat > wMax) { wMax = wPlat; rock = 4; }
                rockW = M * wMax;
            }
            eLand = lowland + relief;
            if (vd < 1f) {
                final float p = cone(vd, 1.7f) * (0.92f + 0.08f * fbm(sub(s, 62), xi, xf, zi, zf, 128, 2, 0.5f));
                final float v = lowland + vh * p;
                if (v > eLand) {
                    eLand = v;
                    rock = 5;
                    rockW = smoothstep(0f, 0.25f, p);
                }
                M = Math.max(M, smoothstep(0f, 0.3f, p));
                ridge = Math.max(ridge, 0.4f * smoothstep(0f, 0.3f, p));
            }

            // rivers, as shape 1
            final float rv = Math.abs(fbm(sub(s, 30), xi, xf, zi, zf, 6144, 3, 0.5f));
            final float w = 0.010f + 0.008f * inland;
            final float channel = 1f - smoothstep(0f, w, rv);
            final float valley = 1f - smoothstep(0f, w * 7f, rv);
            final float k = (1f - smoothstep(0.25f, 0.6f, M)) * smoothstep(0.01f, 0.05f, c);
            final float valleyBed = Math.min(eLand, Math.max(-2f, eLand * 0.3f));
            eLand = lerp(eLand, valleyBed, valley * k);
            eLand = lerp(eLand, -6f, channel * k);
            river = channel * k;
        } else if (vd < 1f) {
            rock = 5;
            rockW = smoothstep(0.6f, 0.9f, cone(vd, 0.9f));
        }

        final float e;
        if (c <= -0.02f) e = eOcean;
        else if (c >= 0.02f) e = eLand;
        else e = lerp(eOcean, eLand, smoothstep(-0.02f, 0.02f, c));

        out.height = ts.seaLevel() + e;
        out.elevation = e;
        out.continent = c;
        out.mountain = M;
        out.ridge = clamp(ridge, 0f, 1f);
        out.river = river;
        out.rock = rock;
        out.rockWeight = rockW;
        sc.hillN = hillN;
        sc.plat = plat;
        sc.inland = inland;
    }

    // lakes and ponds: grid cell size, chance, radius range, depth
    private static final int[] LAKE_CELL = {3072, 512};
    private static final float[] LAKE_CHANCE = {0.45f, 0.35f}, LAKE_R0 = {140f, 10f}, LAKE_R1 = {520f, 30f};
    private static final float[] RIM_X = {1f, 0.70710677f, 0f, -0.70710677f, -1f, -0.70710677f, 0f, 0.70710677f};
    private static final float[] RIM_Z = {0f, 0.70710677f, 1f, 0.70710677f, 0f, -0.70710677f, -1f, -0.70710677f};

    /**
     * Puts the column into the lake or pond whose shore it is near (shape 2): water level, lake bed, banks. Returns
     * whether it did.
     */
    private boolean lakes(final int x, final int z, final Column out, final Noise.Sample tmp, final Cache cc) {
        if (out.lakeLevel == out.lakeLevel || out.riverKind != 0)
            return false; // in a big lake or a river already
        for (int g = 0; g < 2; g++) {
            final int cell = LAKE_CELL[g];
            final int cx = Math.floorDiv(x, cell), cz = Math.floorDiv(z, cell);
            if (rnd(s, cx, cz, 100 + 10 * g) >= LAKE_CHANCE[g])
                continue;
            final float r = LAKE_R0[g] + LAKE_R1[g] * rnd(s, cx, cz, 101 + 10 * g);
            final int lx = cx * cell + (int) (1.5f * r + rnd(s, cx, cz, 102 + 10 * g) * (cell - 3f * r));
            final int lz = cz * cell + (int) (1.5f * r + rnd(s, cx, cz, 103 + 10 * g) * (cell - 3f * r));
            final float dx = x - lx, dz = z - lz;
            final float d = (float) Math.sqrt(dx * dx + dz * dz);
            if (d >= 1.45f * r)
                continue;
            final Lake lake = lake(g, cx, cz, lx, lz, r, tmp, cc);
            if (!lake.present)
                continue;
            final float q = d / (r * (0.85f + 0.25f * fbm(sub(s, 104 + 10 * g), x, 0f, z, 0f, g == 0 ? 256 : 48, 2, 0.5f)));
            if (q >= 1.3f)
                continue;
            final float level = lake.level;
            final float base = out.height;
            float h;
            if (q < 1f) {
                final float bed = level + 1.5f - (lake.depth + 1.5f) * Math.min(1f, (1f - q * q) * 2.5f);
                h = Math.min(base, bed);
                out.lakeLevel = level;
            } else {
                // banks: a gentle shore down to the water, and a bank that holds the water in where the land is lower
                h = level + 1.5f + (base - level - 1.5f) * smoothstep(1f, 1.3f, q);
            }
            out.height = h;
            out.elevation = h - settings.seaLevel();
            out.river = 0f;
            out.roughness = 0f;
            return true;
        }
        return false;
    }

    /** The lake of cell (g, cx, cz): absent unless its centre is low land with a shore all round (cached per thread). */
    private Lake lake(final int g, final int cx, final int cz, final int lx, final int lz, final float r, final Noise.Sample tmp,
                      final Cache cc) {
        final int slot = (Noise.hash2(g, cx, cz) >>> 26) & 63;
        final Lake[] lakes = cc.farCell == 0 ? cc.lakes : cc.farLakes;
        Lake k = lakes[slot];
        if (k == null)
            k = lakes[slot] = new Lake();
        if (k.levelDone && k.grid == g && k.cx == cx && k.cz == cz)
            return k;
        k.grid = g;
        k.cx = cx;
        k.cz = cz;
        k.lx = lx;
        k.lz = lz;
        k.radius = r;
        k.levelDone = true;
        k.present = false;
        final Column col = cc.rim;
        final int sea = settings.seaLevel();
        base(lx, lz, col, tmp, cc.rimScratch);
        if (col.continent < 0.03f || col.mountain > 0.45f || col.rock == 5 || col.river > 0.02f || col.height < sea + 4f
            || col.lakeLevel == col.lakeLevel || col.riverKind != 0 || col.city != 0 || col.road > 0f || planet != null && planet.occupied(lx, lz, 1.5f * r))
            return k;
        // a stream between the points below would run through the lake in a trench, lower or higher than its water
        if (planet != null && planet.riverNear(col.continentId, lx, lz, 1.45f * r))
            return k;
        final float centre = col.height;
        float level = Float.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            base(lx + (int) Math.floor(RIM_X[i] * 1.15f * r + 0.5f), lz + (int) Math.floor(RIM_Z[i] * 1.15f * r + 0.5f), col,
                tmp, cc.rimScratch);
            if (col.lakeLevel == col.lakeLevel || col.riverKind != 0)
                return k;
            level = Math.min(level, col.height);
        }
        level = (float) Math.floor(level) - 1f;
        if (level < sea + 3f || centre > level + 10f + 0.08f * r)
            return k;
        k.level = level;
        k.depth = g == 0 ? 5f + 0.05f * r : 2f + 0.1f * r;
        k.present = true;
        return k;
    }

    // ---------------------------------------------------------------- 3D density (server only)

    /**
     * Final density at a block: positive = solid. Linear in y away from the surface band, so Minecraft's cell
     * interpolation reproduces the heightfield exactly.
     */
    public double density(final int x, final int y, final int z) {
        final Column col = column(x, z);
        final float h = col.height;
        double d = h - y;
        final float a = col.roughness;
        if (Math.abs(d) < a + 8f) {
            d += a * grad3(sub(s, 60), x / 48.0, y / 32.0, z / 48.0)
                + a * 0.4f * grad3(sub(s, 61), x / 17.0, y / 13.0, z / 17.0);
        }
        double dens = d / 8.0;
        // no cave mouths under roads, buildings and fields
        if (settings.caves() && d > 6 + 9 * col.smooth && y > settings.minY() + 10) {
            if (d < 260)
                dens = Math.min(dens, caves(x, y, z, d, col));
            if (massiveCaves && d > 40 && y > settings.minY() + 48)
                dens = Math.min(dens, caverns(x, y, z, col));
        }
        return Math.max(-64.0, Math.min(64.0, dens));
    }

    /**
     * Y of the top solid block of column (x, z) as chunks are really built: the density is worked out at the corners
     * of cells of 4 x 8 x 4 blocks and interpolated between them, so the ground can differ by a block or two from
     * {@link Column#height} where overhang noise is at work.
     */
    int top(final int x, final int z) {
        final int cx = Math.floorDiv(x, 4) * 4, cz = Math.floorDiv(z, 4) * 4;
        final float fx = (x - cx) / 4f, fz = (z - cz) / 4f;
        float hi = -Float.MAX_VALUE, a = 0f, mean = 0f;
        for (int k = 0; k < 4; k++) {
            final Column c = column(cx + 4 * (k & 1), cz + 4 * (k >> 1));
            hi = Math.max(hi, c.height);
            a = Math.max(a, c.roughness);
            mean += c.height * ((k & 1) == 0 ? 1f - fx : fx) * ((k >> 1) == 0 ? 1f - fz : fz);
        }
        if (a == 0f)
            return (int) Math.ceil(mean) - 1;
        double lo = 0, up = 0;
        int cell = Integer.MIN_VALUE;
        for (int y = (int) Math.ceil(hi + 1.6f * a + 1f); y > hi - 64f - 3f * a; y--) {
            final int cy = Math.floorDiv(y, 8);
            if (cy != cell) {
                cell = cy;
                lo = layer(cx, cy * 8, cz, fx, fz);
                up = layer(cx, cy * 8 + 8, cz, fx, fz);
            }
            if (lo + (up - lo) * (y - cy * 8) / 8.0 > 0.0)
                return y;
        }
        return (int) Math.ceil(mean) - 1;
    }

    private double layer(final int cx, final int y, final int cz, final float fx, final float fz) {
        return (density(cx, y, cz) * (1f - fx) + density(cx + 4, y, cz) * fx) * (1f - fz) + (density(cx, y, cz + 4) * (1f - fx) + density(cx + 4, y, cz + 4) * fx) * fz;
    }

    private double caves(final int x, final int y, final int z, final double depthBelow, final Column col) {
        // entrances stay rare: fade caves out near the surface, and keep them well away from sea floors
        final double fadeDepth = col.elevation < 0f || !Float.isNaN(col.lakeLevel) ? 40.0 : 10.0;
        final double fade = Math.max(0.0, fadeDepth - depthBelow) * 0.25 + Math.max(0.0, depthBelow - 200.0) * 0.05;
        // spaghetti tunnels
        final float a = grad3(sub(s, 70), x / 70.0, y / 40.0, z / 70.0);
        final float b = grad3(sub(s, 71), x / 70.0, y / 40.0, z / 70.0);
        final double tunnels = (Math.abs(a) + Math.abs(b) - 0.075) * 14.0;
        // cheese caverns
        final float ch = grad3(sub(s, 72), x / 140.0, y / 70.0, z / 140.0) + 0.3f * grad3(sub(s, 73), x / 40.0, y / 30.0, z / 40.0);
        final double cheese = (0.52 - ch) * 9.0;
        return Math.min(tunnels, cheese) + fade;
    }

    /**
     * Huge caverns with stone pillars and tunnel networks around them. They sit in layers every {@link #CAV_SPACING}
     * blocks from the world bottom up to a few hundred blocks under the surface, so every depth of a tall world has
     * caves; most regions have each layer (a big cavern where it is strong, smaller pockets and tunnels where it is
     * weak). Set by the server config.
     */
    public static volatile boolean massiveCaves = true;
    /** Layer spacing of shape 1 worlds; shape 2 layers are closer together ({@link #cavSpacing}). */
    public static final int CAV_SPACING = 640;
    /** Highest a layer's band reaches above its centre: cavern (1.25 x half height) plus the tunnels around it. */
    private static final float CAV_MAX_HALF = 90f, CAV_TUNNELS = 60f, CAV_WOBBLE = 40f;

    private float cavBase() {
        return settings.continental() ? settings.minY() + 130f : settings.minY() + 200f;
    }

    /** Blocks between cavern layers. */
    public int cavSpacing() {
        return settings.continental() ? 380 : CAV_SPACING;
    }

    /**
     * How much bigger layer k's caverns are than those just under the surface (shape 2): they grow the deeper they lie,
     * up to 2.5 times as tall and wide 1600 blocks under sea level and further down.
     */
    private float cavGrow(final int k) {
        if (!settings.continental())
            return 1f;
        final float depth = settings.seaLevel() - (cavBase() + k * cavSpacing());
        return 1f + Math.min(1.5f, Math.max(0f, depth) / 1600f) * 1.0f;
    }

    /** Fills col.cav* for layer k under this column; false when that layer has no cavern here. */
    private boolean cavernLayer(final int x, final int z, final int k, final Column col) {
        if (col.cavLayer != k || Float.isNaN(col.cavStrength)) {
            final float g = cavGrow(k);
            final float st = fbm(sub(s, 80 + (k % 13)), x + k * 10007, 0f, z - k * 7001, 0f, Math.round(900 * g), 2, 0.5f);
            col.cavY = cavBase() + k * cavSpacing() + CAV_WOBBLE * fbm(sub(s, 84), x + k * 3307, 0f, z, 0f, 700, 2, 0.5f);
            col.cavHalf = (20f + (CAV_MAX_HALF - 20f) * smoothstep(0.08f, 0.45f, st)) * g;
            col.cavStrength = st;
            col.cavLayer = k;
        }
        // never close to the surface: a cavern band must stay sealed under at least ~120 blocks of rock
        return col.cavStrength >= (settings.continental() ? -0.22f : -0.12f)
            && col.cavY + 1.25f * col.cavHalf + CAV_TUNNELS < col.height - 120f;
    }

    /**
     * Cavern layers under a column: for each, out[2i] = centre Y, out[2i + 1] = half height. Returns the count (out
     * must hold 2 x 64 floats).
     */
    public int cavernLayers(final int x, final int z, final float[] out) {
        if (!massiveCaves || !settings.caves())
            return 0;
        final Column col = column(x, z);
        int n = 0;
        for (int k = 0; k < 64 && cavBase() + k * cavSpacing() - CAV_WOBBLE < col.height - 120f; k++)
            if (cavernLayer(x, z, k, col)) {
                out[2 * n] = col.cavY;
                out[2 * n + 1] = col.cavHalf;
                n++;
            }
        return n;
    }

    /**
     * Vertical extent (below and above the centre) a cavern layer of this half height can carve, tunnels included.
     * The cavern itself ends at 1.25 x half; the tunnel term in {@link #caverns} gains 0.12 per block past half, which
     * outweighs its most negative noise value (-0.08 x 14 = -1.12) beyond 9.4 blocks. Nothing is carved past this, so
     * the fill only looks at sections inside it (it used to look at a band 60 blocks wider, mostly solid rock).
     */
    public static float cavernReach(final float half) {
        return Math.max(1.25f * half, half + 10f) + 8f;
    }

    private double caverns(final int x, final int y, final int z, final Column col) {
        final int spacing = cavSpacing();
        final int k = Math.round((y - cavBase()) / spacing);
        if (k < 0)
            return 64.0;
        final float g = cavGrow(k);
        if (Math.abs(y - (cavBase() + k * spacing)) > 1.25f * CAV_MAX_HALF * g + CAV_TUNNELS + CAV_WOBBLE)
            return 64.0;
        if (!cavernLayer(x, z, k, col))
            return 64.0;
        final float dy = Math.abs(y - col.cavY);
        if (dy > 1.25f * col.cavHalf + CAV_TUNNELS)
            return 64.0;
        // tunnels winding around and into the cavern, fading out away from it
        final float a = grad3(sub(s, 90), x / 60.0, y / 34.0, z / 60.0);
        final float b = grad3(sub(s, 91), x / 60.0, y / 34.0, z / 60.0);
        double out = (Math.abs(a) + Math.abs(b) - 0.08) * 14.0 + Math.max(0.0, dy - col.cavHalf) * 0.12;
        final float v = dy / col.cavHalf;
        if (v <= 1.25f) {
            final float n = 0.35f * grad3(sub(s, 81), x / (220.0 * g), y / (90.0 * g), z / (220.0 * g))
                + 0.14f * grad3(sub(s, 82), x / 50.0, y / 30.0, z / 50.0)
                + 0.06f * grad3(sub(s, 85), x / 16.0, y / 12.0, z / 16.0);
            final double open = settings.continental() ? (0.36 - col.cavStrength) * 2.6 : (0.28 - col.cavStrength) * 3.0;
            double cav = (v * v - 1.0 + open - n) * 14.0;
            // pillars and stalactite columns, so a cavern reads as a cave and not an empty void
            final float pil = Math.abs(grad3(sub(s, 83), x / 40.0, y / 300.0, z / 40.0));
            cav = Math.max(cav, (0.06 - pil) * 40.0);
            out = Math.min(out, cav);
        }
        return out;
    }

    /** Height for initial_density / preliminary surface (no 3D noise). */
    public double initialDensity(final int x, final int y, final int z) {
        return Math.max(-64.0, Math.min(64.0, (column(x, z).height - y) / 8.0));
    }
}
