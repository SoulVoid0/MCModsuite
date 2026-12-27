package dev.soulvoid.terravasta.worldgen;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.random.WeightedRandomList;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData;

import dev.soulvoid.terravasta.core.terrain.Geo;

/**
 * Which animals live where in a planet world: by how far north or south, on which side of the world, how warm, how wet and
 * how high. Polar bears only near the north pole, pandas only in the east, llamas in the mountains of the west. Animals of
 * mods, and anything of vanilla's not named here, stay with the country their biomes would be (worldgen.Habitats).
 */
public final class Fauna {

    /** Where an animal is asked for. */
    private record Place(float celsius, float rain, float latitude, int side, float metres, boolean trees, boolean dry) {
        boolean between(final float lo, final float hi) {
            return celsius >= lo && celsius <= hi;
        }

        boolean north() {
            return latitude < -0.2f;
        }
    }

    private interface Range {
        boolean lives(Place p);
    }

    private record Kind(SpawnerData data, Range range) {}

    private static final List<Kind> LAND = new ArrayList<>();
    /** Animals that keep to a part of the world even where the country would suit them. */
    private static final Map<EntityType<?>, Range> ONLY = new IdentityHashMap<>();
    private static final Kind CAMEL = new Kind(new SpawnerData(EntityType.CAMEL, 4, 1, 3), p -> p.dry && p.celsius > 16f && p.side != Geo.WEST);

    private static void land(final EntityType<?> type, final int weight, final int min, final int max, final Range range) {
        // the lists hold these very objects: the game compares them by identity
        LAND.add(new Kind(new SpawnerData(type, weight, min, max), range));
        ONLY.put(type, range);
    }

    static {
        land(EntityType.SHEEP, 12, 2, 4, p -> p.between(-2f, 21f) && !p.dry);
        land(EntityType.PIG, 10, 2, 4, p -> p.between(4f, 30f) && !p.dry && p.metres < 2500f);
        land(EntityType.COW, 8, 2, 4, p -> p.between(1f, 27f) && !p.dry);
        land(EntityType.CHICKEN, 10, 2, 4, p -> p.between(8f, 40f) && !p.dry && p.metres < 2500f);
        land(EntityType.HORSE, 5, 2, 6, p -> p.between(-2f, 25f) && !p.trees && p.rain < 1300f && p.metres < 3000f);
        land(EntityType.DONKEY, 2, 1, 3, p -> p.side == Geo.MIDDLE && p.between(12f, 32f) && !p.trees && p.rain < 700f);
        land(EntityType.RABBIT, 5, 2, 3, p -> p.between(-25f, 22f) || p.dry);
        land(EntityType.WOLF, 7, 2, 4, p -> p.north() && p.between(-14f, 15f) && p.trees);
        land(EntityType.FOX, 8, 2, 4, p -> p.north() && p.between(-25f, 11f));
        land(EntityType.POLAR_BEAR, 3, 1, 2, p -> p.latitude < -0.62f && p.celsius < -6f);
        land(EntityType.GOAT, 10, 1, 3, p -> p.metres > 1200f && p.celsius < 11f);
        land(EntityType.LLAMA, 9, 4, 6, p -> p.side == Geo.WEST && p.metres > 600f && p.between(0f, 21f));
        land(EntityType.PANDA, 3, 1, 2, p -> p.side == Geo.EAST && p.trees && p.rain > 900f && p.between(8f, 28f));
        land(EntityType.PARROT, 40, 1, 2, p -> p.trees && p.rain > 1100f && p.celsius > 20f);
        land(EntityType.ARMADILLO, 8, 2, 3, p -> p.side == Geo.WEST && !p.trees && p.celsius > 16f && p.rain < 1100f);

        ONLY.put(EntityType.OCELOT, p -> p.side == Geo.WEST && p.celsius > 18f);
        ONLY.put(EntityType.AXOLOTL, p -> p.side == Geo.WEST);
        ONLY.put(EntityType.TURTLE, p -> p.celsius > 17f);
        ONLY.put(EntityType.HUSK, p -> p.celsius > 12f);
        ONLY.put(EntityType.STRAY, p -> p.celsius < 2f);
    }

    /** The animals that can appear at a place, instead of {@code of}, those its habitat lists. */
    public static WeightedRandomList<SpawnerData> at(final Habitats h, final Holder<Biome> habitat, final MobCategory category,
                                                     final WeightedRandomList<SpawnerData> of, final BlockPos pos, final boolean generating) {
        if (of.isEmpty())
            return of;
        final Geo.At at = h.geo.at(pos.getX(), pos.getZ());
        final float celsius = h.geo.celsius(pos.getX(), Math.max(pos.getY(), h.model.settings.seaLevel()), pos.getZ());
        final Place p = new Place(celsius, at.rain, h.geo.latitude(pos.getZ()), h.geo.side(pos.getX()), h.geo.metres(pos.getY()), trees(habitat),
            at.rain < 20f * celsius + 140f);
        final List<SpawnerData> out = new ArrayList<>();
        // the country has animals on land of its own: those that belong to this part of the world, whatever the list says
        final boolean land = category == MobCategory.CREATURE && !habitat.is(BiomeTags.IS_OCEAN) && !habitat.is(BiomeTags.IS_RIVER)
            && !habitat.is(BiomeTags.IS_BEACH) && of.unwrap().stream().noneMatch(d -> d.type == EntityType.MOOSHROOM);
        if (land) {
            for (final Kind k : LAND)
                if (k.range.lives(p))
                    out.add(k.data);
            if (generating && CAMEL.range.lives(p)) // it has no rules of where it may stand: only on new ground
                out.add(CAMEL.data);
        }
        for (final SpawnerData d : of.unwrap()) {
            final Range r = BuiltInRegistries.ENTITY_TYPE.getKey(d.type).getNamespace().equals("minecraft") ? ONLY.get(d.type) : null;
            if (r == null || !(land && listed(d.type)) && r.lives(p))
                out.add(d);
        }
        return WeightedRandomList.create(out);
    }

    private static boolean listed(final EntityType<?> type) {
        for (final Kind k : LAND)
            if (k.data.type == type)
                return true;
        return false;
    }

    private static boolean trees(final Holder<Biome> b) {
        if (b.is(BiomeTags.IS_FOREST) || b.is(BiomeTags.IS_TAIGA) || b.is(BiomeTags.IS_JUNGLE))
            return true;
        final String path = b.unwrapKey().map(k -> k.location().getPath()).orElse("");
        for (final String w : new String[] {"forest", "wood", "grove", "jungle", "taiga", "swamp", "glade", "orchard"})
            if (path.contains(w))
                return true;
        return false;
    }

    private Fauna() {}
}
