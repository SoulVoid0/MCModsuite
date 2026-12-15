package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

import dev.soulvoid.terravasta.worldgen.BiomeBand;

/**
 * Biome sampling for very tall columns. Vanilla runs 64 climate lookups for every section, which is 130,000 per chunk in
 * a 32k-tall world. Sections far from the surface are filled from a single lookup instead.
 */
@Mixin(ChunkAccess.class)
public abstract class ChunkBiomeMixin {
//#if MC >= 12000
    @Redirect(method = "fillBiomesFromNoise", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;fillBiomesFromNoise(Lnet/minecraft/world/level/biome/BiomeResolver;Lnet/minecraft/world/level/biome/Climate$Sampler;III)V"),
        require = 0)
    private void terravasta$fillSection(final LevelChunkSection section, final BiomeResolver resolver, final Climate.Sampler sampler,
        final int qx, final int qy, final int qz) {
//#else
//$$    @Redirect(method = "fillBiomesFromNoise", at = @At(value = "INVOKE",
//$$        target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;fillBiomesFromNoise(Lnet/minecraft/world/level/biome/BiomeResolver;Lnet/minecraft/world/level/biome/Climate$Sampler;II)V"),
//$$        require = 0)
//$$    private void terravasta$fillSection(final LevelChunkSection section, final BiomeResolver resolver, final Climate.Sampler sampler,
//$$        final int qx, final int qz) {
//$$        final int qy = section.bottomBlockY() >> 2;
//#endif
        final BiomeBand band = BiomeBand.CURRENT.get();
        final int sy = qy >> 2;
        if (band == null || (sy >= band.lowSection && sy <= band.highSection)) {
            fill(section, resolver, sampler, qx, qy, qz);
            return;
        }
        if (sy > band.highSection) {
            final int topQ = band.highSection * 4 + 3;
            fill(section, (x, y, z, s) -> {
                final int i = ((z - qz) & 3) << 2 | ((x - qx) & 3);
                Holder<Biome> b = band.top[i];
                if (b == null)
                    band.top[i] = b = resolver.getNoiseBiome(x, topQ, z, s);
                return b;
            }, sampler, qx, qy, qz);
            return;
        }
        final Holder<Biome> b = resolver.getNoiseBiome(qx + 2, qy + 2, qz + 2, sampler);
        fill(section, (x, y, z, s) -> b, sampler, qx, qy, qz);
    }

    private static void fill(final LevelChunkSection section, final BiomeResolver resolver, final Climate.Sampler sampler,
        final int qx, final int qy, final int qz) {
//#if MC >= 12000
        section.fillBiomesFromNoise(resolver, sampler, qx, qy, qz);
//#else
//$$        section.fillBiomesFromNoise(resolver, sampler, qx, qz);
//#endif
    }
}
