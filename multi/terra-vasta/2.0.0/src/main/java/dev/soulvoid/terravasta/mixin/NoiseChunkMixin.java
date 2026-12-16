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
        terravasta$model = model;
        return model != null ? new TvAquifer(model) : Aquifer.createDisabled(picker);
    }

    @org.spongepowered.asm.mixin.Unique
    private TerrainModel terravasta$model;

    /**
     * Vanilla scans the initial density from the top of the world down for every column (and needs a noise chunk
     * spanning the full height to do it). The terrain model has the answer directly; same value as vanilla's scan.
     */
    @org.spongepowered.asm.mixin.injection.Inject(method = "preliminarySurfaceLevel", at = @At("HEAD"), cancellable = true)
    private void terravasta$surface(final int x, final int z, final org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Integer> cir) {
        final TerrainModel m = terravasta$model;
        if (m == null)
            return;
        final int i = net.minecraft.core.QuartPos.toBlock(net.minecraft.core.QuartPos.fromBlock(x));
        final int j = net.minecraft.core.QuartPos.toBlock(net.minecraft.core.QuartPos.fromBlock(z));
        final float h = m.height(i, j);
        final int below = (int) Math.ceil(h - 3.125f) - 1;
        final int minY = m.settings.minY();
        cir.setReturnValue(minY + Math.floorDiv(below - minY, 8) * 8);
    }
}
