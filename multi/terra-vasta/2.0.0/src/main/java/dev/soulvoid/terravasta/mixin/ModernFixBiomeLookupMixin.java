package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * ModernFix (optimize_surface_rules) looks up the biomes of the whole chunk, bottom to top, before the surface rule runs: in
 * a chunk of 28672 blocks that took a fifth of the world generation thread. The surface rule only looks at the top of the
 * ground (mixin.SurfaceSystemMixin), so in worlds that tall only that part is looked up; anywhere else ModernFix asks the
 * game itself. Does nothing when ModernFix is not installed.
 */
@Pseudo
@Mixin(targets = "org.embeddedt.modernfix.world.gen.ChunkBiomeLookup", remap = false)
public abstract class ModernFixBiomeLookupMixin {

    @Unique private static final int TERRAVASTA$TALL = 1024;

    @Redirect(method = "prepare", require = 0, remap = false,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;getMinBuildHeight()I"))
    private int terravasta$from(final ChunkAccess chunk) {
        return chunk.getHeight() < TERRAVASTA$TALL ? chunk.getMinBuildHeight() : terravasta$band(chunk)[0];
    }

    @Redirect(method = "prepare", require = 0, remap = false,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;getHeight()I"))
    private int terravasta$height(final ChunkAccess chunk) {
        if (chunk.getHeight() < TERRAVASTA$TALL)
            return chunk.getHeight();
        final int[] band = terravasta$band(chunk);
        return band[1] - band[0];
    }

    /** Lowest and highest height of interest, on whole sections. */
    @Unique
    private static int[] terravasta$band(final ChunkAccess chunk) {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int x = 0; x < 16; x += 3)
            for (int z = 0; z < 16; z += 3) {
                lo = Math.min(lo, chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z));
                hi = Math.max(hi, chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z));
            }
        final int min = chunk.getMinBuildHeight();
        final int a = Math.max(min, (lo - 144) & ~15);
        return new int[] {a, Math.max(a + 16, Math.min(chunk.getMaxBuildHeight(), (hi + 48) & ~15))};
    }
}
