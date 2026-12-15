package dev.soulvoid.terravasta.worldgen;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;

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
            final TerrainDensity t = find(((dev.soulvoid.terravasta.mixin.RandomStateAccessor) (Object) state).terravasta$router().finalDensity());
            final DensitySampler s = t == null ? null : state.getSampler(t);
            m = Optional.ofNullable(s instanceof TerrainDensity.Sampler ts ? ts.model() : null);
            BY_STATE.put(state, m);
        }
        return m.orElse(null);
    }

    // nullable
    public static TerrainModel model(final ServerLevel level) {
        return model(level.getChunkSource().randomState());
    }

    // nullable
    private static TerrainDensity find(final DensityFunction root) {
        final TerrainDensity[] found = new TerrainDensity[1];
        final java.util.Set<DensityFunction> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        new Object() {
            void visit(DensityFunction f) {
                if (found[0] != null || !seen.add(f))
                    return;
                if (f instanceof DensityFunctions.HolderHolder h) {
                    if (h.function().isBound())
                        visit(h.function().value());
                    return;
                }
                if (f instanceof TerrainDensity t) {
                    found[0] = t;
                    return;
                }
                f.rewriteChildren(c -> { visit(c); return c; });
            }
        }.visit(root);
        return found[0];
    }

    private TerraWorlds() {}
}
