package dev.soulvoid.terravasta.core.terrain;

import static dev.soulvoid.terravasta.core.noise.Noise.*;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import dev.soulvoid.terravasta.core.noise.Noise;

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

    public final long seed;
    /** 32-bit seed used by every noise layer (the GPU gets this one). */
    public final int s;
    public final TerrainSettings settings;

    private final int tPeriod, hPeriod, wPeriod;
    private final ThreadLocal<Cache> cache = ThreadLocal.withInitial(Cache::new);

    private TerrainModel(final long seed, final TerrainSettings settings) {
        this.seed = seed;
        this.s = foldSeed(seed);
        this.settings = settings;
        this.tPeriod = Math.max(64, Math.round(40960 * settings.biomeScale()));
        this.hPeriod = Math.max(64, Math.round(32768 * settings.biomeScale()));
        this.wPeriod = Math.max(64, Math.round(16384 * settings.biomeScale()));
    }

    public static int foldSeed(final long seed) {
        return Noise.hash((int) seed ^ Noise.hash((int) (seed >>> 32)));
    }

    /** Cached column at block (x, z). The returned object is reused by this thread: copy what you keep. */
    public Column column(final int x, final int z) {
        final Cache c = cache.get();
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

    public float height(final int x, final int z) {
        return column(x, z).height;
    }

    private static final class Cache {
        static final int BITS = 12;
        final Column[] cols = new Column[1 << BITS];
        final boolean[] valid = new boolean[1 << BITS];
        final Noise.Sample tmp = new Noise.Sample();
    }

    /** Full computation (no cache). Mirrored in GLSL. */
    public void compute(final int x, final int z, final Column out, final Noise.Sample tmp) {
        final TerrainSettings ts = settings;
        out.x = x;
        out.z = z;
        out.cavStrength = Float.NaN;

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
        if (settings.caves() && d > 6 && y > settings.minY() + 10) {
            if (d < 260)
                dens = Math.min(dens, caves(x, y, z, d, col));
            if (massiveCaves && d > 40 && y > settings.minY() + 48)
                dens = Math.min(dens, caverns(x, y, z, d, col));
        }
        return Math.max(-64.0, Math.min(64.0, dens));
    }

    private double caves(final int x, final int y, final int z, final double depthBelow, final Column col) {
        // entrances stay rare: fade caves out near the surface, and keep them well away from sea floors
        final double fadeDepth = col.elevation < 0f ? 40.0 : 10.0;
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

    /** Huge caverns, hundreds of blocks wide and tall, with stone pillars holding up the roof. Set by the server config. */
    public static volatile boolean massiveCaves = true;

    /** Per column (cached on the column): where cavern regions are, how high they reach and at what depth they sit. */
    private void cavernColumn(final int x, final int z, final Column col) {
        if (Float.isNaN(col.cavStrength)) {
            final float st = fbm(sub(s, 80), x, 0f, z, 0f, 1400, 2, 0.5f);
            final float lo = settings.minY() + 120f, hi = Math.max(lo, col.height - 160f);
            col.cavY = lerp(lo, hi, 0.5f + 0.5f * fbm(sub(s, 84), x, 0f, z, 0f, 3000, 2, 0.5f));
            col.cavHalf = 40f + 380f * smoothstep(0.08f, 0.45f, st);
            col.cavStrength = st;
        }
    }

    /**
     * Y range a massive cavern can carve under a column: out[0] (low) .. out[1] (high), or low > high when none. The
     * fast chunk fill must run the full noise over this range, or caverns get cut off at chunk edges.
     */
    public void cavernRange(final int x, final int z, final float[] out) {
        out[0] = 1f;
        out[1] = 0f;
        if (!massiveCaves || !settings.caves())
            return;
        final Column col = column(x, z);
        cavernColumn(x, z, col);
        if (col.cavStrength < 0.02f)
            return;
        out[0] = Math.max(settings.minY() + 48f, col.cavY - 1.25f * col.cavHalf - 8f);
        out[1] = Math.min(col.height - 40f, col.cavY + 1.25f * col.cavHalf + 8f);
    }

    private double caverns(final int x, final int y, final int z, final double depthBelow, final Column col) {
        cavernColumn(x, z, col);
        if (col.cavStrength < 0.02f)
            return 64.0;
        final float v = Math.abs(y - col.cavY) / col.cavHalf;
        if (v > 1.25f)
            return 64.0;
        final float n = 0.35f * grad3(sub(s, 81), x / 300.0, y / 120.0, z / 300.0)
            + 0.12f * grad3(sub(s, 82), x / 60.0, y / 40.0, z / 60.0);
        double cav = (v * v - 1.0 + (0.28 - col.cavStrength) * 3.0 - n) * 14.0;
        if (cav > 4.0)
            return 64.0;
        // pillars and stalactite columns, so a cavern reads as a cave and not an empty void
        final float pil = Math.abs(grad3(sub(s, 83), x / 45.0, y / 500.0, z / 45.0));
        cav = Math.max(cav, (0.06 - pil) * 40.0);
        // closed roof near the surface: only a few deep shafts break through
        return cav + Math.max(0.0, 70.0 - depthBelow) * 0.3;
    }

    /** Height for initial_density / preliminary surface (no 3D noise). */
    public double initialDensity(final int x, final int y, final int z) {
        return Math.max(-64.0, Math.min(64.0, (column(x, z).height - y) / 8.0));
    }
}
