package dev.soulvoid.terravasta.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import dev.soulvoid.terravasta.TerraVasta;


import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.configurations.HugeMushroomFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.core.HolderSet;


/**
 * What a biome looks like from far away, read from the biome itself (so modded biomes work): its top and sea floor
 * blocks, grass / foliage / water colours, temperature (snow line) and the trees its vegetation features place, with
 * how many per chunk. Pure registry reads, safe off the render thread; colours of blocks are resolved on the render
 * thread ({@link BlockLook}).
 */
public final class BiomeLook {

    public static final int SHAPE_ROUND = 0, SHAPE_CONE = 1, SHAPE_FLAT = 2;

    public record Tree(BlockState log, BlockState leaves, float height, float radius, int shape, double perChunk) {}

    public final String key;
    public final BlockState top, floor;
    public final float temperature;
    public final boolean precipitation;
    public final int grass, foliage, water;
    public final List<Tree> trees;
    /** Trees per 16 x 16 blocks, all kinds. */
    public final double perChunk;

    private BiomeLook(final String key, final BlockState top, final BlockState floor, final float temperature, final boolean precipitation,
                      final int grass, final int foliage, final int water, final List<Tree> trees) {
        this.key = key;
        this.top = top;
        this.floor = floor;
        this.temperature = temperature;
        this.precipitation = precipitation;
        this.grass = grass;
        this.foliage = foliage;
        this.water = water;
        this.trees = trees;
        double d = 0;
        for (final Tree t : trees)
            d += t.perChunk;
        this.perChunk = d;
    }

    /** The same country where the climate gives it these colours (planet worlds). */
    BiomeLook in(final int grass, final int foliage, final int water) {
        return new BiomeLook(key, top, floor, temperature, precipitation, grass, foliage, water, trees);
    }

    /** Fraction of the ground covered by tree crowns (for far rings that show forests as colour only). */
    public float canopy() {
        double a = 0;
        for (final Tree t : trees)
            a += t.perChunk * Math.PI * (t.radius + 0.5) * (t.radius + 0.5) / 256.0;
        return (float) Math.min(0.92, a);
    }

    public static BiomeLook of(final Holder<Biome> holder) {
        final Biome b = holder.value();
        final String key = holder.unwrapKey().map(k -> k.location().toString()).orElse("unknown");
        final String path = key.toLowerCase(Locale.ROOT);
        BlockState top = Blocks.GRASS_BLOCK.defaultBlockState();
        BlockState floor = Blocks.GRAVEL.defaultBlockState();
        if (holder.is(BiomeTags.IS_BADLANDS) || has(path, "badlands", "mesa", "canyon"))
            top = Blocks.RED_SAND.defaultBlockState();
        else if (holder.is(BiomeTags.IS_BEACH) || tag(holder, "is_desert") || tag(holder, "is_sandy") || has(path, "desert", "dune", "beach", "sand"))
            top = path.contains("snowy") ? Blocks.SNOW_BLOCK.defaultBlockState() : Blocks.SAND.defaultBlockState();
        else if (tag(holder, "is_mushroom") || path.contains("mushroom"))
            top = Blocks.MYCELIUM.defaultBlockState();
        else if (has(path, "ice_spikes", "glacier", "frozen_peaks"))
            top = Blocks.PACKED_ICE.defaultBlockState();
        else if (has(path, "stony", "stone", "rock", "jagged", "crag", "cliff"))
            top = Blocks.STONE.defaultBlockState();
        else if (path.contains("mangrove") || has(path, "mud", "bog"))
            top = Blocks.MUD.defaultBlockState();
        else if (path.contains("gravel"))
            top = Blocks.GRAVEL.defaultBlockState();
        else if (path.contains("old_growth") && has(path, "taiga", "spruce", "pine"))
            top = Blocks.PODZOL.defaultBlockState();
        else if (has(path, "volcan", "ash", "basalt"))
            top = Blocks.BASALT.defaultBlockState();
        else if (has(path, "snowy", "snow", "tundra"))
            top = Blocks.SNOW_BLOCK.defaultBlockState();
        if (has(path, "warm", "lukewarm", "tropical", "coral", "reef") || holder.is(BiomeTags.IS_BEACH) || top.is(Blocks.SAND) || top.is(Blocks.RED_SAND))
            floor = Blocks.SAND.defaultBlockState();
        else if (holder.is(BiomeTags.IS_RIVER) || has(path, "swamp", "marsh", "lake"))
            floor = Blocks.CLAY.defaultBlockState();
        else if (top.is(Blocks.MUD))
            floor = Blocks.MUD.defaultBlockState();
        final List<Tree> trees = trees(b);
        if (System.getenv("TV_SCENES") != null)
            TerraVasta.LOGGER.info("[TV auto] far trees of {}: {}", key, trees.stream()
                .map(t -> net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(t.log().getBlock()).getPath() + "/" + t.shape() + "/" + String.format(Locale.ROOT, "%.1f", t.perChunk())).toList());

        return new BiomeLook(key, top, floor, b.getBaseTemperature(), b.hasPrecipitation(),



            b.getGrassColor(0.0, 0.0), b.getFoliageColor(), b.getWaterColor(), trees);
    }

    private static boolean has(final String path, final String... words) {
        for (final String w : words)
            if (path.contains(w))
                return true;
        return false;
    }

    private static boolean tag(final Holder<Biome> h, final String path) {
        try {
            return h.is(TagKey.create(Registries.BIOME, TerraVasta.id("c", path)));
        } catch (final RuntimeException e) {
            return false;
        }
    }

    // ---------------------------------------------------------------- trees

    private static List<Tree> trees(final Biome b) {
        final List<Tree> out = new ArrayList<>();





        List<HolderSet<PlacedFeature>> steps = b.getGenerationSettings().features();
        // Dynamic Trees swaps the trees of every biome for one feature that knows by itself what grows where: go by the
        // biome as it was before that, or plains and peaks would all get the same number of oaks
        if (dynamicTrees(steps))
            steps = b.modifiableBiomeInfo().getOriginalBiomeInfo().generationSettings().features();
        final int idx = GenerationStep.Decoration.VEGETAL_DECORATION.ordinal();
        if (steps.size() <= idx)
            return out;
        for (final Holder<PlacedFeature> pf : steps.get(idx)) {
            try {
                final PlacedFeature p = pf.value();
                final List<Tree> kinds = new ArrayList<>();



                p.feature().value().getFeatures().forEach(cf -> {

                    Tree t;
                    try {
                        t = tree(cf, pf);
                    } catch (final RuntimeException e) {
                        t = null; // one unreadable kind must not drop the others of this feature
                    }
                    if (t != null && kinds.size() < 8)
                        kinds.add(t);
                });
                if (kinds.isEmpty())
                    continue;
                final double count = count(p.placement()) / kinds.size();
                if (count <= 0.0)
                    continue;
                for (final Tree t : kinds)
                    out.add(new Tree(t.log, t.leaves, t.height, t.radius, t.shape, count));
            } catch (final RuntimeException e) {
                // a modded feature we cannot read: no far trees from it
            }
        }
        // merge identical kinds, keep the four most common
        final List<Tree> merged = new ArrayList<>();
        for (final Tree t : out) {
            boolean found = false;
            for (int i = 0; i < merged.size(); i++) {
                final Tree m = merged.get(i);
                if (m.log == t.log && m.leaves == t.leaves && m.shape == t.shape && Math.abs(m.height - t.height) < 3f) {
                    merged.set(i, new Tree(m.log, m.leaves, (m.height + t.height) * 0.5f, (m.radius + t.radius) * 0.5f, m.shape,
                        m.perChunk + t.perChunk));
                    found = true;
                    break;
                }
            }
            if (!found)
                merged.add(t);
        }
        merged.sort((a, c) -> Double.compare(c.perChunk, a.perChunk));
        return merged.size() > 4 ? new ArrayList<>(merged.subList(0, 4)) : merged;



    }



    private static boolean dynamicTrees(final List<HolderSet<PlacedFeature>> steps) {
        for (final HolderSet<PlacedFeature> step : steps)
            for (final Holder<PlacedFeature> pf : step)
                try {
                    final ResourceLocation k = BuiltInRegistries.FEATURE.getKey(pf.value().feature().value().feature());
                    if (k != null && k.getNamespace().equals("dynamictrees") && k.getPath().contains("tree"))
                        return true;
                } catch (final RuntimeException e) {
                    // an unreadable feature: not this one
                }
        return false;
    }

    /** A block from a feature's provider; there is no world here, so one that needs it throws and the feature is skipped. */
    private static BlockState state(final net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider p, final RandomSource r) {



        return p.getState(r, BlockPos.ZERO);

    }

    private static Tree tree(final ConfiguredFeature<?, ?> cf, final Holder<PlacedFeature> pf) {
        final RandomSource r = RandomSource.create(0x7eeL);
        if (cf.config() instanceof TreeConfiguration tc && (tc.trunkPlacer == null || tc.foliagePlacer == null))
            return moddedTree(cf, tc, r);
        if (cf.config() instanceof TreeConfiguration tc) {
            final BlockState log = state(tc.trunkProvider, r);
            final BlockState leaves = state(tc.foliageProvider, r);
            float h = 0f, rad = 0f;
            for (int i = 0; i < 8; i++) {
                final int th = tc.trunkPlacer.getTreeHeight(r);
                h += th;
                rad += tc.foliagePlacer.foliageRadius(r, th);
            }
            h /= 8f;
            rad /= 8f;
            final String tp = placerType(tc.foliagePlacer);
            final int shape = tp.contains("spruce") || tp.contains("pine") ? SHAPE_CONE : tp.contains("acacia") ? SHAPE_FLAT : SHAPE_ROUND;
            return new Tree(log, leaves, Math.max(3f, h + 1f), Math.max(1f, rad + (tp.contains("fancy") ? 1f : 0f)), shape, 0);
        }
        if (cf.config() instanceof HugeMushroomFeatureConfiguration hm)



            return new Tree(state(hm.stemProvider, r), state(hm.capProvider, r), 7f, 3f, SHAPE_FLAT, 0);

        final ResourceLocation fk = BuiltInRegistries.FEATURE.getKey(cf.feature());
        final String fp = fk == null ? "" : fk.getPath();
        if (fp.contains("selector"))
            return null; // its children are listed on their own
        final String key = fp + pf.unwrapKey().map(k -> k.location().getPath()).orElse("");
        if (key.contains("tree") && !key.contains("fallen"))
            return new Tree(Blocks.OAK_LOG.defaultBlockState(), Blocks.OAK_LEAVES.defaultBlockState(), 7f, 2.5f, SHAPE_ROUND, 0);
        return null;
    }

    /**
     * A tree whose config extends TreeConfiguration but leaves vanilla's trunk and foliage placers empty (Biomes O'
     * Plenty's trees build themselves): blocks from its providers, height from its min/max height fields, shape from
     * the feature's name.
     */
    private static Tree moddedTree(final ConfiguredFeature<?, ?> cf, final TreeConfiguration tc, final RandomSource r) {
        final BlockState log = state(tc.trunkProvider, r);
        BlockState leaves = state(tc.foliageProvider, r);
        if (log.isAir())
            return null;
        final ResourceLocation fk = BuiltInRegistries.FEATURE.getKey(cf.feature());
        final String type = fk == null ? cf.feature().getClass().getSimpleName().toLowerCase(Locale.ROOT) : fk.getPath();
        if (leaves.isAir())
            leaves = log; // dead and twiglet trees: a bare trunk reads better than nothing
        final int min = intField(tc, "minHeight", 5), max = intField(tc, "maxHeight", Math.max(min, 8));
        float h = (min + Math.max(min, max)) * 0.5f;
        float rad = intField(tc, "maxLeavesRadius", -1);
        final boolean cone = type.contains("pine") || type.contains("fir") || type.contains("redwood") || type.contains("taiga")
            || type.contains("cypress") || type.contains("spruce") || type.contains("umbran");
        final boolean flat = type.contains("palm") || type.contains("acacia") || type.contains("mahogany") || type.contains("bush");
        if (rad < 0f)
            rad = type.contains("big") || type.contains("giant") ? 4f : cone ? 2.5f : type.contains("twiglet") || type.contains("bush") ? 1.2f : 2.5f;
        if (type.contains("bush"))
            h = Math.min(h, 3f);
        return new Tree(log, leaves, Math.max(3f, h + 1f), Math.max(1f, rad), cone ? SHAPE_CONE : flat ? SHAPE_FLAT : SHAPE_ROUND, 0);
    }

    /** An int field of a config class or its superclasses, by name, or the fallback. */
    private static int intField(final Object o, final String name, final int fallback) {
        for (Class<?> c = o.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                final java.lang.reflect.Field f = c.getDeclaredField(name);
                if (f.getType() != int.class)
                    return fallback;
                f.setAccessible(true);
                return f.getInt(o);
            } catch (final NoSuchFieldException e) {
                // try the superclass
            } catch (final ReflectiveOperationException | RuntimeException e) {
                return fallback;
            }
        }
        return fallback;
    }

    private static String placerType(final net.minecraft.world.level.levelgen.feature.foliageplacers.FoliagePlacer p) {
        try {
            final JsonElement j = net.minecraft.world.level.levelgen.feature.foliageplacers.FoliagePlacer.CODEC
                .encodeStart(JsonOps.INSTANCE, p).result().orElse(null);
            if (j != null && j.isJsonObject() && j.getAsJsonObject().has("type"))
                return j.getAsJsonObject().get("type").getAsString();
        } catch (final RuntimeException e) {
            // fall through
        }
        return p.getClass().getSimpleName().toLowerCase(Locale.ROOT);
    }

    /** Average number of placements per chunk from the placement modifiers (read through their codecs). */
    private static double count(final List<PlacementModifier> mods) {
        double n = 1.0;
        for (final PlacementModifier m : mods) {
            final ResourceLocation id = BuiltInRegistries.PLACEMENT_MODIFIER_TYPE.getKey(m.type());
            final String t = id == null ? "" : id.getPath();
            if (!t.equals("count") && !t.equals("rarity_filter") && !t.equals("noise_threshold_count") && !t.equals("noise_based_count")
                && !t.equals("count_on_every_layer"))
                continue;
            final JsonElement j = encode(m);
            if (j == null || !j.isJsonObject())
                continue;
            final JsonObject o = j.getAsJsonObject();
            switch (t) {
                case "count", "count_on_every_layer" -> n *= avg(o.get("count"));
                case "rarity_filter" -> n /= Math.max(1.0, avg(o.get("chance")));
                case "noise_threshold_count" -> n *= (avg(o.get("below_noise")) + avg(o.get("above_noise"))) * 0.5;
                case "noise_based_count" -> n *= avg(o.get("noise_to_count_ratio")) * 0.5;
                default -> { }
            }
        }
        return n;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static JsonElement encode(final PlacementModifier m) {
        try {

            final com.mojang.serialization.Codec c = ((com.mojang.serialization.MapCodec) m.type().codec()).codec();



            return (JsonElement) c.encodeStart(JsonOps.INSTANCE, m).result().orElse(null);
        } catch (final RuntimeException e) {
            return null;
        }
    }



    /** Mean of an int provider as JSON (constant, uniform, clamped, weighted list...). */
    private static double avg(final JsonElement e) {
        if (e == null || e.isJsonNull())
            return 1.0;
        if (e.isJsonPrimitive())
            return e.getAsDouble();
        if (!e.isJsonObject())
            return 1.0;
        final JsonObject o = e.getAsJsonObject();
        if (o.has("value") && o.get("value").isJsonPrimitive())
            return o.get("value").getAsDouble();
        if (o.has("distribution") && o.get("distribution").isJsonArray()) {
            double sum = 0, w = 0;
            for (final JsonElement d : o.getAsJsonArray("distribution")) {
                if (!d.isJsonObject())
                    continue;
                final JsonObject dob = d.getAsJsonObject();
                final double wt = dob.has("weight") ? dob.get("weight").getAsDouble() : 1.0;
                sum += avg(dob.get("data")) * wt;
                w += wt;
            }
            return w > 0 ? sum / w : 1.0;
        }
        if (o.has("min_inclusive") && o.has("max_inclusive"))
            return (avg(o.get("min_inclusive")) + avg(o.get("max_inclusive"))) * 0.5;
        if (o.has("source"))
            return avg(o.get("source"));
        if (o.has("min") && o.has("max"))
            return (avg(o.get("min")) + avg(o.get("max"))) * 0.5;
        return 1.0;
    }
}
