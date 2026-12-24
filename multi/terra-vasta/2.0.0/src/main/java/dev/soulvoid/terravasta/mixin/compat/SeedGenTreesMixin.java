package dev.soulvoid.terravasta.mixin.compat;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import dev.soulvoid.terravasta.client.SeedGenPaint;

/**
 * Dynamic Trees takes the trees out of the biomes and grows its own, which Voxy SeedGen cannot: its land had none. It reads
 * the trees the biomes had before ({@link SeedGenPaint#withTrees}).
 */
@Pseudo
@Mixin(targets = "mobius.voxyseedgen.terrain.BiomeTrees$Parser", remap = false)
public abstract class SeedGenTreesMixin {

    @Redirect(method = "rule", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/biome/BiomeGenerationSettings;features()Ljava/util/List;"), remap = false, require = 0)
    private List<HolderSet<PlacedFeature>> terravasta$trees(final BiomeGenerationSettings settings, final Holder<Biome> biome) {
        return SeedGenPaint.withTrees(biome.value(), settings.features());
    }
}
