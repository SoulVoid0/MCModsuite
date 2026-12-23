package dev.soulvoid.terravasta.worldgen;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;


import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.RandomState;

import dev.soulvoid.terravasta.core.terrain.TerrainModel;

/** Finds the Terra Vasta terrain model behind a level / random state, if the level uses Terra Vasta terrain. */
public final class TerraWorlds {

    private static final Map<RandomState, Optional<TerrainModel>> BY_STATE = Collections.synchronizedMap(new WeakHashMap<>());

    // nullable
    public static TerrainModel model(final RandomState state) {
        if (state == null)
            return null;
        Optional<TerrainModel> m = BY_STATE.get(state);
        if (m == null) {
            m = Optional.ofNullable(find(state.router().finalDensity()));
            BY_STATE.put(state, m);
        }
        return m.orElse(null);
    }

    // nullable
    public static TerrainModel model(final ServerLevel level) {
        return model(level.getChunkSource().randomState());
    }

    /** The model behind a level's climate. */
    // nullable
    public static TerrainModel model(final net.minecraft.world.level.biome.Climate.Sampler climate) {
        return find(climate.temperature());
    }

    // nullable
    private static TerrainModel find(final DensityFunction root) {
        final TerrainModel[] found = new TerrainModel[1];
        root.mapAll(f -> {
            if (found[0] == null && f instanceof TerrainDensity t && t.model() != null)
                found[0] = t.model();
            if (found[0] == null && f instanceof DensityFunctions.HolderHolder h && h.function().isBound()
                && h.function().value() instanceof TerrainDensity t && t.model() != null)
                found[0] = t.model();
            return f;
        });
        return found[0];
    }

    private TerraWorlds() {}
}
