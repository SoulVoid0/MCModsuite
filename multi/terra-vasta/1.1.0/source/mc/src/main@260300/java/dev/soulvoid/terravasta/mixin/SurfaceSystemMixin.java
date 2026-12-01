package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.material.MaterialSystem;

import dev.soulvoid.terravasta.worldgen.TerraWorlds;

/**
 * Vanilla walks every column from the surface down to the bottom of the world applying material rules. Below a few
 * hundred blocks of rock no rule changes anything in Terra Vasta terrain, so stop there (32 000-block columns otherwise).
 */
@Mixin(MaterialSystem.class)
public abstract class SurfaceSystemMixin {

    @Unique
    private static final int TERRAVASTA_SURFACE_DEPTH = 320;

    @Redirect(method = "buildSurface", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;getMinY()I"))
    private int terravasta$surfaceBottom(final ChunkAccess chunk, final RandomState random) {
        final int min = chunk.getMinY();
        if (TerraWorlds.model(random) == null)
            return min;
        int lowest = Integer.MAX_VALUE;
        for (int x = 0; x < 16; x += 3)
            for (int z = 0; z < 16; z += 3)
                lowest = Math.min(lowest, chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z));
        return Math.max(min, lowest - TERRAVASTA_SURFACE_DEPTH);
    }
}
