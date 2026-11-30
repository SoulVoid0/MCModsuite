package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.worldgen.TerraWorlds;
import dev.soulvoid.terravasta.worldgen.TvAquifer;

@Mixin(NoiseChunk.class)
public abstract class NoiseChunkMixin {

    @Redirect(method = "<init>",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/Aquifer;createDisabled(Lnet/minecraft/world/level/levelgen/Aquifer$FluidPicker;)Lnet/minecraft/world/level/levelgen/Aquifer;"))
    private Aquifer terravasta$aquifer(final Aquifer.FluidPicker picker, final int cellCountXZ, final RandomState random,
                                       final int firstNoiseX, final int firstNoiseZ, final NoiseSettings noiseSettings,
                                       final DensityFunctions.BeardifierOrMarker beardifier, final NoiseGeneratorSettings settings,
                                       final Aquifer.FluidPicker fluidPicker, final Blender blender) {
        final TerrainModel model = TerraWorlds.model(random);
        return model != null ? new TvAquifer(model) : Aquifer.createDisabled(picker);
    }
}
