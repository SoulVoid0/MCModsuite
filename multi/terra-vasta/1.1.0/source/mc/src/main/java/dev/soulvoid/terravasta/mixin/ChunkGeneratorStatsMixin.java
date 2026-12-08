package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.level.chunk.ChunkGenerator;

/** Times the feature step (ores, trees, structures...) for GenStats. */
@Mixin(ChunkGenerator.class)
public abstract class ChunkGeneratorStatsMixin {

    @Unique
    private static final ThreadLocal<long[]> TERRAVASTA_T0 = ThreadLocal.withInitial(() -> new long[1]);

    @Inject(method = "applyBiomeDecoration", at = @At("HEAD"), require = 0)
    private void terravasta$decorateStart(final CallbackInfo ci) {
        TERRAVASTA_T0.get()[0] = System.nanoTime();
    }

    @Inject(method = "applyBiomeDecoration", at = @At("RETURN"), require = 0)
    private void terravasta$decorateEnd(final CallbackInfo ci) {
        dev.soulvoid.terravasta.worldgen.GenStats.decorate(System.nanoTime() - TERRAVASTA_T0.get()[0]);
    }
}
