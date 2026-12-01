package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.RandomState;

import dev.soulvoid.terravasta.worldgen.TerrainDensity;

/**
 * Hands the world's positional random to TerrainDensity while the noise router is wired, so the terrain seed is
 * computed by our own copy of the seed noise (identical on every loader, also where Minecraft is recompiled).
 */
@Mixin(RandomState.class)
public abstract class RandomStateSeedMixin {

    @Shadow @Final private PositionalRandomFactory random;

    /** Only RETURN injections are allowed in constructors on every Mixin version, so the start hook rides on the call's argument. */
    @ModifyArg(method = "<init>", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/levelgen/NoiseRouter;mapAll(Lnet/minecraft/world/level/levelgen/DensityFunction$Visitor;)Lnet/minecraft/world/level/levelgen/NoiseRouter;"))
    private DensityFunction.Visitor terravasta$wiringStart(final DensityFunction.Visitor visitor) {
        TerrainDensity.WIRING.set(random);
        return visitor;
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void terravasta$wiringEnd(final CallbackInfo ci) {
        TerrainDensity.WIRING.remove();
    }
}
