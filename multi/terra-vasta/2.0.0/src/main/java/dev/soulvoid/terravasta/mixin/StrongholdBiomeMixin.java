package dev.soulvoid.terravasta.mixin;

import java.util.function.Predicate;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.mojang.datafixers.util.Pair;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.worldgen.TerraWorlds;

/**
 * Strongholds lie round 0, 0, and the first chunk of a world waits until the biome of all 128 is known. With rivers and
 * roads that would lay out the whole continent there, millions of blocks from where players start; the climate is enough.
 */
@Mixin(BiomeSource.class)
public abstract class StrongholdBiomeMixin {

    @Inject(method = "findBiomeHorizontal(IIIILjava/util/function/Predicate;Lnet/minecraft/util/RandomSource;Lnet/minecraft/world/level/biome/Climate$Sampler;)Lcom/mojang/datafixers/util/Pair;",
        at = @At("HEAD"))
    private void terravasta$bare(final int x, final int y, final int z, final int radius, final Predicate<Holder<Biome>> biomes,
                                 final RandomSource random, final Climate.Sampler sampler, final CallbackInfoReturnable<Pair<BlockPos, Holder<Biome>>> cir) {
        final TerrainModel m = TerraWorlds.model(sampler);
        if (m != null)
            m.beginFar(1024);
    }

    @Inject(method = "findBiomeHorizontal(IIIILjava/util/function/Predicate;Lnet/minecraft/util/RandomSource;Lnet/minecraft/world/level/biome/Climate$Sampler;)Lcom/mojang/datafixers/util/Pair;",
        at = @At("RETURN"))
    private void terravasta$whole(final int x, final int y, final int z, final int radius, final Predicate<Holder<Biome>> biomes,
                                  final RandomSource random, final Climate.Sampler sampler, final CallbackInfoReturnable<Pair<BlockPos, Holder<Biome>>> cir) {
        final TerrainModel m = TerraWorlds.model(sampler);
        if (m != null)
            m.endFar();
    }
}
