package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.mojang.datafixers.util.Pair;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;

import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.worldgen.CityStructure;
import dev.soulvoid.terravasta.worldgen.TerraWorlds;

/**
 * /locate for everything the mod builds: the places come from the terrain model, not from a structure placement, so a
 * search for {@link CityStructure}s alone is answered here (no radius limit; the nearest of them if there are several).
 */
@Mixin(ChunkGenerator.class)
public abstract class ChunkGeneratorLocateMixin {

    @Inject(method = "findNearestMapStructure", at = @At("HEAD"), cancellable = true)
    private void terravasta$cities(final ServerLevel level, final HolderSet<Structure> set, final BlockPos pos, final int radius,
                                   final boolean skipKnown, final CallbackInfoReturnable<Pair<BlockPos, Holder<Structure>>> cir) {
        for (final Holder<Structure> h : set)
            if (!(h.value() instanceof CityStructure))
                return; // a mixed set: leave it to vanilla
        if (set.size() == 0)
            return;
        final TerrainModel m = TerraWorlds.model(level);
        Pair<BlockPos, Holder<Structure>> best = null;
        double near = Double.MAX_VALUE;
        for (final Holder<Structure> h : set) {
            final float[] c = m == null ? null : m.nearestLandmark(((CityStructure) h.value()).landmark(), pos.getX(), pos.getZ());
            if (c == null || Math.hypot(c[0] - pos.getX(), c[1] - pos.getZ()) >= near)
                continue;
            near = Math.hypot(c[0] - pos.getX(), c[1] - pos.getZ());
            best = Pair.of(BlockPos.containing(c[0], c[2], c[1]), h);
        }
        cir.setReturnValue(best);
    }
}
