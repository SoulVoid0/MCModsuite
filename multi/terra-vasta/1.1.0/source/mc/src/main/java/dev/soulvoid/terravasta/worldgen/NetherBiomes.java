package dev.soulvoid.terravasta.worldgen;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;

import dev.soulvoid.terravasta.Config;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;

/**
 * The nether's biome map follows the overworld's at 1:8, so a portal leads to a matching place and the borders line
 * up: the nether biome at (x, z) comes from the overworld's surface biome at (8x, 8z), by climate:
 * hot and dry (desert, badlands, savanna) basalt deltas, jungle / swamp / mangrove crimson forest, forest and taiga
 * warped forest, cold (snow, ice, peaks) soul sand valley, everything else (plains, oceans, rivers...) nether wastes.
 * Only the biomes change; the nether's terrain is its own.
 */
public final class NetherBiomes {

    /** Set on the nether's biome source (mixin.NetherBiomeSourceMixin). */
    public interface Linked {
        void terravasta$link(NetherBiomes link);

        NetherBiomes terravasta$linked();
    }

    private final BiomeSource overworld;
    private final Climate.Sampler sampler;
    private final TerrainModel model;
    private final Holder<Biome> wastes, crimson, warped, soul, basalt;
    /** Biomes O' Plenty's nether biomes (null when it is not installed). */
    private final Holder<Biome> inferno, chasm, undergrowth, heap, abyss;
    private final ThreadLocal<Long2ObjectOpenHashMap<Holder<Biome>>> cache = ThreadLocal.withInitial(Long2ObjectOpenHashMap::new);

    private NetherBiomes(final BiomeSource overworld, final Climate.Sampler sampler, final TerrainModel model,
                         final Holder<Biome> wastes, final Holder<Biome> crimson, final Holder<Biome> warped,
                         final Holder<Biome> soul, final Holder<Biome> basalt, final java.util.Map<String, Holder<Biome>> bop) {
        this.overworld = overworld;
        this.sampler = sampler;
        this.model = model;
        this.wastes = wastes;
        this.crimson = crimson;
        this.warped = warped;
        this.soul = soul;
        this.basalt = basalt;
        this.inferno = bop.get("erupting_inferno");
        this.chasm = bop.get("crystalline_chasm");
        this.undergrowth = bop.get("undergrowth");
        this.heap = bop.get("visceral_heap");
        this.abyss = bop.get("withered_abyss");
    }

    /** Called once the levels exist: links the nether to the overworld when the overworld is Terra Vasta terrain. */
    public static void link(final MinecraftServer server) {
        final ServerLevel ow = server.overworld();
        final ServerLevel nether = server.getLevel(Level.NETHER);
        if (ow == null || nether == null || !(nether.getChunkSource().getGenerator().getBiomeSource() instanceof MultiNoiseBiomeSource src))
            return;
        final TerrainModel model = TerraWorlds.model(ow);
        if (model == null || !Config.netherMatchesOverworld()) {
            ((Linked) src).terravasta$link(null);
            return;
        }
        // the nether's own biomes, from its source (no registry lookups: the same on every version)
        Holder<Biome> wastes = null, crimson = null, warped = null, soul = null, basalt = null;
        final java.util.Map<String, Holder<Biome>> bop = new java.util.HashMap<>();
        for (final Holder<Biome> h : src.possibleBiomes()) {
            final ResourceKey<Biome> k = h.unwrapKey().orElse(null);
            if (k != null && k.location().getNamespace().equals("biomesoplenty"))
                bop.put(k.location().getPath(), h);
            if (Biomes.NETHER_WASTES.equals(k)) wastes = h;
            else if (Biomes.CRIMSON_FOREST.equals(k)) crimson = h;
            else if (Biomes.WARPED_FOREST.equals(k)) warped = h;
            else if (Biomes.SOUL_SAND_VALLEY.equals(k)) soul = h;
            else if (Biomes.BASALT_DELTAS.equals(k)) basalt = h;
        }
        if (wastes == null || crimson == null || warped == null || soul == null || basalt == null) {
            dev.soulvoid.terravasta.TerraVasta.LOGGER.warn("[Terra Vasta] the nether does not have the five vanilla biomes: its biomes are left as they are");
            ((Linked) src).terravasta$link(null);
            return;
        }
        ((Linked) src).terravasta$link(new NetherBiomes(ow.getChunkSource().getGenerator().getBiomeSource(),
//#if MC >= 260300
//$$            ow.getChunkSource().randomState().createClimateSampler(net.minecraft.world.level.levelgen.densityfunction.SamplerContext.EMPTY_UNCACHED),
//#else
            ow.getChunkSource().randomState().sampler(),
//#endif
            model, wastes, crimson, warped, soul, basalt, bop));
        dev.soulvoid.terravasta.TerraVasta.LOGGER.info("[Terra Vasta] nether biomes follow the overworld at 1:8");
    }

    /** The nether biome at quart position (qx, qz) (biomes are the same at every height). */
    public Holder<Biome> biome(final int qx, final int qz) {
        final Long2ObjectOpenHashMap<Holder<Biome>> c = cache.get();
        final long key = ((long) qx << 32) | (qz & 0xffffffffL);
        Holder<Biome> b = c.get(key);
        if (b == null) {
            if (c.size() > 8192)
                c.clear();
            b = map(surface(qx * 8, qz * 8));
            c.put(key, b);
        }
        return b;
    }

    /** The overworld surface biome the nether quart column (qx, qz) comes from. */
    public Holder<Biome> overworldFor(final int qx, final int qz) {
        return surface(qx * 8, qz * 8);
    }

    /** The overworld's biome at the surface of quart column (qx, qz). */
    private Holder<Biome> surface(final int qx, final int qz) {
        final int x = (qx << 2) + 2, z = (qz << 2) + 2;
        final int y = (int) Math.floor(Math.max(model.height(x, z), model.settings.seaLevel() - 1));
//#if MC >= 260300
//$$        return overworld.createResolver(sampler).getNoiseBiome(qx, y >> 2, qz);
//#else
        return overworld.getNoiseBiome(qx, y >> 2, qz, sampler);
//#endif
    }

    private Holder<Biome> map(final Holder<Biome> ow) {
        final String path = ow.unwrapKey().map(k -> k.location().getPath()).orElse("");
        final float t = ow.value().getBaseTemperature();
        if (has(path, "ocean", "river", "beach", "shore"))
            return wastes;
        // Biomes O' Plenty: its own nether biomes under its own overworld biomes
        if (inferno != null && has(path, "volcan"))
            return inferno;
        if (chasm != null && has(path, "crag", "jade", "cliff"))
            return chasm;
        if (undergrowth != null && has(path, "fungal", "mystic", "mushroom"))
            return undergrowth;
        if (heap != null && has(path, "bog", "bayou", "marsh", "wetland", "muskeg", "floodplain"))
            return heap;
        if (abyss != null && has(path, "dead", "wasteland"))
            return abyss;
        if (t >= 1.5f || has(path, "desert", "badlands", "mesa", "savanna", "dune"))
            return basalt;
        if (has(path, "jungle", "swamp", "mangrove", "bamboo", "rainforest", "marsh", "bayou"))
            return crimson;
        if (t < 0.15f || has(path, "snow", "frozen", "ice", "peak", "glacier", "tundra"))
            return soul;
        if (has(path, "forest", "taiga", "grove", "woods", "woodland"))
            return warped;
        return wastes;
    }

    private static boolean has(final String path, final String... words) {
        for (final String w : words)
            if (path.contains(w))
                return true;
        return false;
    }
}
