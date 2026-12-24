package dev.soulvoid.terravasta.client;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.GenerationStep.Decoration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import dev.soulvoid.terravasta.TerraVasta;

/**
 * What other mods put into the ground (Create's layered ores, the plants of Biomes O' Plenty's caves), Voxy SeedGen tries
 * to place in every chunk of its distant land too, one chunk at a time: with such mods it got 5 chunks a second done instead
 * of 280, so its land never showed. Nobody sees any of that from afar.
 */
public final class SeedGenPaint {

    /** What is left to place in a biome, and whether that has to go one chunk at a time (features of mods). */
    public record Seen(List<Holder<PlacedFeature>> of, List<Holder<PlacedFeature>> features, boolean ofMods) {}

    private static final ConcurrentHashMap<Biome, Seen> KNOWN = new ConcurrentHashMap<>();

    public static Seen known(final Holder<Biome> biome) {
        return KNOWN.get(biome.value());
    }

    public static Seen seen(final Holder<Biome> biome, final List<Holder<PlacedFeature>> all) {
        final Seen k = KNOWN.get(biome.value());
        if (k != null && k.of == all)
            return k;
        final Seen s = pick(biome.value(), all);
        KNOWN.put(biome.value(), s);
        return s;
    }

    private static Seen pick(final Biome biome, final List<Holder<PlacedFeature>> all) {
        final List<Holder<PlacedFeature>> left = new ArrayList<>();
        boolean mods = false;
        final List<HolderSet<PlacedFeature>> steps = biome.getGenerationSettings().features();
        for (final Holder<PlacedFeature> f : all) {
            boolean seen = false;
            for (int i = 0; i < steps.size() && !seen; i++)
                seen = overGround(i) && steps.get(i).contains(f);
            if (!seen || f.unwrapKey().map(k -> k.location().getPath().contains("cave")).orElse(false))
                continue;
            left.add(f);
            final ResourceLocation type = BuiltInRegistries.FEATURE.getKey(f.value().feature().value().feature());
            mods |= type == null || !"minecraft".equals(type.getNamespace());
        }
        return new Seen(all, List.copyOf(left), mods);
    }

    /** A biome's features, and with Dynamic Trees the trees it took out too. */
    public static List<HolderSet<PlacedFeature>> withTrees(final Biome biome, final List<HolderSet<PlacedFeature>> now) {
        if (!TerraVasta.platform().isModLoaded("dynamictrees"))
            return now;
        final List<HolderSet<PlacedFeature>> before = biome.modifiableBiomeInfo().getOriginalBiomeInfo().generationSettings().features();
        final List<HolderSet<PlacedFeature>> all = new ArrayList<>(now);
        for (int i = 0; i < before.size(); i++) {
            final HolderSet<PlacedFeature> has = i < now.size() ? now.get(i) : HolderSet.direct();
            final List<Holder<PlacedFeature>> step = new ArrayList<>(has.stream().toList());
            before.get(i).stream().filter(f -> !has.contains(f)).forEach(step::add);
            if (i < all.size())
                all.set(i, HolderSet.direct(step));
            else
                all.add(HolderSet.direct(step));
        }
        return all;
    }

    private static boolean overGround(final int step) {
        return step == Decoration.RAW_GENERATION.ordinal() || step == Decoration.SURFACE_STRUCTURES.ordinal()
            || step >= Decoration.VEGETAL_DECORATION.ordinal();
    }

    private SeedGenPaint() {}
}
