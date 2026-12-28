package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

import dev.soulvoid.terravasta.worldgen.BiomeBand;
import dev.soulvoid.terravasta.worldgen.Habitats;

/**
 * Biome sampling for very tall columns. Vanilla runs 64 climate lookups for every section, which is 130,000 per chunk in
 * a 32k-tall world. Sections far from the surface are filled from a single lookup instead.
 */
@Mixin(ChunkAccess.class)
public abstract class ChunkBiomeMixin {

    @Redirect(method = "fillBiomesFromNoise", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;fillBiomesFromNoise(Lnet/minecraft/world/level/biome/BiomeResolver;Lnet/minecraft/world/level/biome/Climate$Sampler;III)V"),
        require = 0)
    private void terravasta$fillSection(final LevelChunkSection section, final BiomeResolver resolver, final Climate.Sampler sampler,
        final int qx, final int qy, final int qz) {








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

    /** On the server a finished chunk of a planet world, which has no biomes, still answers what the country is like there. */
    @Inject(method = "getNoiseBiome", at = @At("RETURN"), cancellable = true)
    private void terravasta$habitat(final int x, final int y, final int z, final CallbackInfoReturnable<Holder<Biome>> cir) {
        if (!((Object) this instanceof net.minecraft.world.level.chunk.LevelChunk c) || !cir.getReturnValue().is(Habitats.EARTH)
            || !(c.getLevel() instanceof net.minecraft.server.level.ServerLevel level))
            return;
        final Habitats h = Habitats.of(level);
        if (h != null)
            cir.setReturnValue(h.at(x, y, z));
    }

    private static void fill(final LevelChunkSection section, final BiomeResolver resolver, final Climate.Sampler sampler,
        final int qx, final int qy, final int qz) {
        final BiomeBand band = BiomeBand.CURRENT.get();
        if (band != null && band.tunnels != null) {
            boolean any = false;
            for (int i = 0; i < 64 && !any; i++)
                any = band.tunnel(i & 3, qy + (i >> 4), i >> 2 & 3);
            if (any) {
                section.fillBiomesFromNoise((x, y, z, s) -> band.tunnel(x, y, z) ? band.tunnelBiome : resolver.getNoiseBiome(x, y, z, s), sampler, qx, qy, qz);
                return;
            }
        }
        section.fillBiomesFromNoise(resolver, sampler, qx, qy, qz);



    }
}
