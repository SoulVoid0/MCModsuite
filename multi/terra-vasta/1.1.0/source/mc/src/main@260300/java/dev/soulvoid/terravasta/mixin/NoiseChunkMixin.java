package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;

import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.worldgen.TerraWorlds;
import dev.soulvoid.terravasta.worldgen.TvAquifer;

/** Terra Vasta settings carry no vanilla aquifer config: give their noise chunks the Terra Vasta aquifer instead. */
@Mixin(NoiseChunk.class)
public abstract class NoiseChunkMixin {

    @Redirect(method = "<init>",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/Aquifer;createDisabled(Lnet/minecraft/world/level/levelgen/Aquifer$FluidPicker;)Lnet/minecraft/world/level/levelgen/Aquifer;"))
    private Aquifer terravasta$aquifer(final Aquifer.FluidPicker picker, final RandomState random, final Beardifier beardifier,
                                       final NoiseGeneratorSettings settings, final Aquifer.FluidPicker fluidPicker, final Blender blender,
                                       final DensityVolume volume) {
        final TerrainModel model = TerraWorlds.model(random);
        return model != null ? new TvAquifer(model) : Aquifer.createDisabled(picker);
    }
}
