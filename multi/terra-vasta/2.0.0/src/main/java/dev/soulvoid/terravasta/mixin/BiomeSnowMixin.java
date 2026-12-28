package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;

import dev.soulvoid.terravasta.worldgen.Sky;

/** Snow settles and water freezes by the climate of the place, not by a biome (worldgen.Sky). */
@Mixin(Biome.class)
public abstract class BiomeSnowMixin {

    @Redirect(method = "shouldSnow", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/biome/Biome;warmEnoughToRain(Lnet/minecraft/core/BlockPos;)Z"))
    private boolean terravasta$snow(final Biome biome, final BlockPos at, final LevelReader level, final BlockPos pos) {
        return Sky.warm(level, biome, at);
    }

    @Redirect(method = "shouldFreeze(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;Z)Z",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/biome/Biome;warmEnoughToRain(Lnet/minecraft/core/BlockPos;)Z"))
    private boolean terravasta$ice(final Biome biome, final BlockPos at, final LevelReader level, final BlockPos water, final boolean edge) {
        return Sky.warm(level, biome, at);
    }
}
