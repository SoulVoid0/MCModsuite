package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.SurfaceSystem;
import net.minecraft.world.level.levelgen.WorldGenerationContext;

import dev.soulvoid.terravasta.worldgen.TerraWorlds;

/**
 * Vanilla applies the surface rule to every block of every column down to the bottom of the world. With 4064-tall
 * columns that is most of the generation time. Terra Vasta places deepslate and bedrock itself (TvAquifer), so the
 * surface rule only needs the top few hundred blocks under the lowest surface of the chunk.
 */
@Mixin(SurfaceSystem.class)
public abstract class SurfaceSystemMixin {

    @Unique
    private static final int TERRAVASTA_SURFACE_DEPTH = 128;

    @Redirect(method = "buildSurface",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;getMinBuildHeight()I"))
//#if MC >= 260200
    private int terravasta$surfaceBottom(final ChunkAccess chunk, final RandomState random, final BiomeManager biomes,
                                         final boolean legacy, final WorldGenerationContext ctx, final ChunkAccess sameChunk,
                                         final NoiseChunk noise, final SurfaceRules.RuleSource rule,
                                         final java.util.Set<net.minecraft.core.Holder<Biome>> possible) {
//#else
//$$    private int terravasta$surfaceBottom(final ChunkAccess chunk, final RandomState random, final BiomeManager biomes,
//$$                                         final Registry<Biome> registry, final boolean legacy, final WorldGenerationContext ctx,
//$$                                         final ChunkAccess sameChunk, final NoiseChunk noise, final SurfaceRules.RuleSource rule) {
//#endif
        final int min = chunk.getMinBuildHeight();
        if (TerraWorlds.model(random) == null) {
            dev.soulvoid.terravasta.worldgen.SurfaceFloor.set(Integer.MIN_VALUE);
            return min;
        }
        int lowest = Integer.MAX_VALUE;
        for (int x = 0; x < 16; x += 3)
            for (int z = 0; z < 16; z += 3)
                lowest = Math.min(lowest, chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z));
        final int floor = Math.max(min, lowest - TERRAVASTA_SURFACE_DEPTH);
        dev.soulvoid.terravasta.worldgen.SurfaceFloor.set(floor);
        return floor;
    }
}
