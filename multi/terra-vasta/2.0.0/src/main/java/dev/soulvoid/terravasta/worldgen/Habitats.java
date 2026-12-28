package dev.soulvoid.terravasta.worldgen;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

import dev.soulvoid.terravasta.TerraVasta;
import dev.soulvoid.terravasta.core.noise.Noise;
import dev.soulvoid.terravasta.core.terrain.Geo;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;

/**
 * Planet worlds have no biomes: every finished chunk is {@code terravasta:earth} from top to bottom. What grows somewhere
 * goes by where on the planet it is. For that, this asks what the installed biomes (vanilla's and those of any mod, Biomes
 * O' Plenty through TerraBlender included) would put into such a climate, on that side of the world. That "habitat" is
 * only ever used on the server: it places the plants and the top layer of the ground while a chunk generates, and tells
 * game rules that ask for a biome (which wolf, what a villager wears) what the country is like. It has no edges: the kinds
 * of country run into one another grove by grove.
 */
public final class Habitats {

    public static final ResourceKey<Biome> EARTH = ResourceKey.create(Registries.BIOME, TerraVasta.id("earth"));

    /** Implemented by MultiNoiseBiomeSource (mixin.HabitatSourceMixin). */
    public interface Linked {
        void terravasta$habitats(Habitats h);

        // nullable
        Habitats terravasta$habitats();
    }

    public final TerrainModel model;
    public final Geo geo;
    private final MultiNoiseBiomeSource source;
    private final Climate.Sampler climate;
    /** What takes a biome's place on the side of the world (x 2, + 1 in the south) where its plants are not at home. */
    private final Map<Holder<Biome>, Holder<Biome>[]> instead = new IdentityHashMap<>();
    /** Swamps and the like, which dig pools: not between houses, where {@link #lawn} grows. */
    private final java.util.Set<Holder<Biome>> pools = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    // nullable
    private final Holder<Biome> lawn;
    // nullable
    private final Holder<Biome> tunnels;
    private final PalettedContainerRO<Holder<Biome>> earth;
    /** The earth of the server in this game, whose registry is not the client's; null on a client of another server. */
    // nullable
    public static volatile Biome local;

    private static final class Mine {
        boolean asking;
        final Long2ObjectOpenHashMap<Holder<Biome>> known = new Long2ObjectOpenHashMap<>();
        int cx = Integer.MIN_VALUE, cz;
        long[] tunnels;
    }

    private final ThreadLocal<Mine> mine = ThreadLocal.withInitial(Mine::new);

    private Habitats(final TerrainModel model, final MultiNoiseBiomeSource source, final Climate.Sampler climate, final Registry<Biome> registry) {
        this.model = model;
        this.geo = model.geo();
        this.source = source;
        this.climate = climate;
        this.tunnels = registry.getHolder(TerraVasta.id("city_tunnels")).orElse(null);
        local = registry.getOrThrow(EARTH);
        this.earth = SharedSections.ofOne(new PalettedContainer<>(registry.asHolderIdMap(), registry.getHolderOrThrow(EARTH),
            PalettedContainer.Strategy.SECTION_BIOMES));
        final Map<String, Holder<Biome>> vanilla = new HashMap<>();
        for (final Holder<Biome> b : source.possibleBiomes())
            b.unwrapKey().filter(k -> k.location().getNamespace().equals("minecraft")).ifPresent(k -> vanilla.put(k.location().getPath(), b));
        this.lawn = vanilla.get("plains");
        for (final Holder<Biome> b : source.possibleBiomes()) {
            final String path = b.unwrapKey().map(k -> k.location().getPath()).orElse("");
            if (has(path, "swamp", "marsh", "wetland", "bog", "floodplain", "fen", "bayou", "mire", "muskeg", "hot_springs", "lush_desert"))
                pools.add(b);
            Holder<Biome>[] to = null;
            for (int i = 0; i < 6; i++) {
                final String name = foreign(path, i >> 1, (i & 1) != 0);
                final Holder<Biome> r = name == null ? null : vanilla.get(name);
                if (r == null || r == b)
                    continue;
                if (to == null)
                    to = holders(6);
                to[i] = r;
            }
            if (to != null)
                instead.put(b, to);
        }
    }

    @SuppressWarnings("unchecked")
    private static Holder<Biome>[] holders(final int n) {
        return new Holder[n];
    }

    /** What grows instead of {@code path} on this side of the world, null where that is at home. */
    private static String foreign(final String path, final int side, final boolean south) {
        // the far west: giant trees, red rock, maples, cypress swamps, prairies
        if (side != Geo.WEST) {
            if (has(path, "redwood", "old_growth_pine", "old_growth_spruce"))
                return "taiga";
            if (has(path, "badlands"))
                return "desert";
            if (path.contains("maple"))
                return path.contains("snowy") ? "snowy_taiga" : "forest";
            if (has(path, "aspen", "seasonal"))
                return "forest";
            if (has(path, "bayou"))
                return "swamp";
            if (has(path, "prairie", "pumpkin", "sunflower"))
                return "plains";
        }
        // the middle: heather, lavender, the shores of a warm inland sea
        if (side != Geo.MIDDLE) {
            if (has(path, "lavender", "moor", "highland"))
                return "plains";
            if (path.contains("mediterranean"))
                return "forest";
            if (path.contains("dark_forest"))
                return "forest";
        }
        // the east: cherries, bamboo
        if (side != Geo.EAST) {
            if (path.contains("cherry"))
                return "meadow";
            if (path.contains("snowblossom"))
                return "snowy_taiga";
            if (path.contains("bamboo"))
                return "jungle";
            if (path.contains("jade"))
                return "windswept_forest";
        }
        if (side == Geo.WEST && path.contains("savanna"))
            return "sparse_jungle";
        if (side != Geo.WEST && path.contains("jacaranda"))
            return "forest";
        // birches, and trees that stand in snow, are of the north; the ends of the south are bare ice
        if (south) {
            if (path.contains("birch"))
                return "forest";
            if (has(path, "snowy_taiga", "snowy_conifer", "snowy_fir", "tundra", "muskeg", "auroral"))
                return "snowy_plains";
        }
        return null;
    }

    private static boolean has(final String path, final String... words) {
        for (final String w : words)
            if (path.contains(w))
                return true;
        return false;
    }

    /** Called for every level as it is made, before it has any chunk. */
    public static void link(final ServerLevel level) {
        if (level.dimension() == Level.NETHER || !(level.getChunkSource().getGenerator().getBiomeSource() instanceof MultiNoiseBiomeSource src))
            return;
        final TerrainModel m = TerraWorlds.model(level);
        final Registry<Biome> r = level.registryAccess().registryOrThrow(Registries.BIOME);
        ((Linked) src).terravasta$habitats(m == null || m.geo() == null || r.getHolder(EARTH).isEmpty() ? null
            : new Habitats(m, src, level.getChunkSource().randomState().sampler(), r));
    }

    // nullable: worlds with biomes
    public static Habitats of(final BiomeSource source) {
        return source instanceof Linked l ? l.terravasta$habitats() : null;
    }

    // nullable
    public static Habitats of(final ServerLevel level) {
        return of(level.getChunkSource().getGenerator().getBiomeSource());
    }

    /** The biomes of every section of a finished chunk. */
    public PalettedContainerRO<Holder<Biome>> earth() {
        return earth;
    }

    /** What the biome source answers at a biome cell. Null when it should answer for itself (it is asked from here). */
    public Holder<Biome> answer(final int qx, final int qy, final int qz, final Climate.Sampler sampler) {
        final Mine m = mine.get();
        if (m.asking)
            return null;
        final int x = (qx << 2) + 2, z = (qz << 2) + 2;
        // mods divide the world into regions with lines between them: look the region up a little off, now here, now there
        final int s = model.s ^ 0x3b1d;
        final int dx = Math.round(44f * Noise.fbm(s, x, 0f, z, 0f, 96, 3, 0.6f)), dz = Math.round(44f * Noise.fbm(s ^ 0x5a5a, x, 0f, z, 0f, 96, 3, 0.6f));
        final Climate.TargetPoint t = sampler.sample(qx, qy, qz);
        final Climate.Sampler here = new Climate.Sampler(constant(t.temperature()), constant(t.humidity()), constant(t.continentalness()),
            constant(t.erosion()), constant(t.depth()), constant(t.weirdness()), java.util.List.of());
        final Holder<Biome> b;
        m.asking = true;
        try {
            b = source.getNoiseBiome(qx + dx, qy, qz + dz, here);
        } finally {
            m.asking = false;
        }
        if (lawn != null && pools.contains(b) && model.built(x, z, 8f))
            return lawn;
        final Holder<Biome>[] to = instead.get(b);
        if (to == null)
            return b;
        final Holder<Biome> r = to[geo.side(x) * 2 + (z > 0 ? 1 : 0)];
        return r == null ? b : r;
    }

    private static DensityFunction constant(final long quantized) {
        return DensityFunctions.constant(Climate.unquantizeCoord(quantized));
    }

    /** The habitat at a biome cell of a finished chunk. */
    public Holder<Biome> at(final int qx, final int qy, final int qz) {
        final Mine m = mine.get();
        final long k = (long) (qx & 0xffffff) << 40 | (long) (qz & 0xffffff) << 16 | qy & 0xffff;
        Holder<Biome> b = m.known.get(k);
        if (b != null)
            return b;
        if (tunnels != null) {
            final int cx = qx >> 2, cz = qz >> 2;
            if (m.cx != cx || m.cz != cz) {
                m.tunnels = model.tunnels(cx << 4, cz << 4);
                m.cx = cx;
                m.cz = cz;
            }
            if (m.tunnels != null) {
                final long rows = m.tunnels[(qz & 3) << 2 | qx & 3];
                if (rows != TerrainModel.NO_TUNNEL && qy >= (int) (rows >> 32) && qy <= (int) rows)
                    b = tunnels;
            }
        }
        if (b == null)
            b = source.getNoiseBiome(qx, qy, qz, climate);
        if (m.known.size() > 16_384)
            m.known.clear();
        m.known.put(k, b);
        return b;
    }
}
