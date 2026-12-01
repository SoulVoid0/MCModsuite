package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.chunk.LevelChunk;

import dev.soulvoid.terravasta.worldgen.TerraWorlds;

/**
 * Vanilla picks a random height between the world bottom and the surface for each spawn attempt. In a world thousands
 * of blocks deep almost every attempt lands in solid rock, so mobs barely spawn. In Terra Vasta worlds attempts are
 * kept to the surface and the cave band beneath it.
 */
@Mixin(NaturalSpawner.class)
public abstract class NaturalSpawnerMixin {

    @Inject(method = "getRandomPosWithin", at = @At("RETURN"), cancellable = true)
    private static void terravasta$nearSurface(final Level level, final LevelChunk chunk, final CallbackInfoReturnable<BlockPos> cir) {
        if (!(level instanceof ServerLevel sl) || TerraWorlds.model(sl) == null)
            return;
        final BlockPos p = cir.getReturnValue();
        final int top = chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, p.getX(), p.getZ()) + 1;
        final int lo = Math.max(level.getMinBuildHeight(), top - 320);
        cir.setReturnValue(new BlockPos(p.getX(), Mth.randomBetweenInclusive(level.getRandom(), lo, top), p.getZ()));
    }
}
