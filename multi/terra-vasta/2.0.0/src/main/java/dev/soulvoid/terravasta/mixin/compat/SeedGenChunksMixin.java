package dev.soulvoid.terravasta.mixin.compat;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.soulvoid.terravasta.client.SeedGenHelp;

/** Voxy SeedGen's chunks: from just under the ground up to what Voxy can hold ({@link VoxyHeightMixin}, {@link SeedGenHelp}). */
@Pseudo
@Mixin(targets = "mobius.voxyseedgen.voxy.VoxyChunkWriter", remap = false)
public abstract class SeedGenChunksMixin {

    @Shadow(remap = false) @Final private int minY;
    /** The section and the block a chunk is filled from. */
    @Shadow(remap = false) @Final @Mutable private int minSectionY;
    @Shadow(remap = false) @Final @Mutable private int firstBlockY;
    /** One above the highest block of the chunk being written. */
    @Shadow(remap = false) private int occupiedTop;

    @Inject(method = "chunkFinished", at = @At("HEAD"), remap = false, require = 0)
    private void terravasta$heights(final int chunkX, final int chunkZ, final CallbackInfo ci) {
        occupiedTop = Math.min(occupiedTop, SeedGenHelp.TOP);
        minSectionY = SeedGenHelp.floor(chunkX << 4, chunkZ << 4, 16, minY) >> 4;
        firstBlockY = minSectionY << 4;
    }

    /** The abandoned cities, roads and farms: it does not know of them. */
    @Inject(method = "column", at = @At("HEAD"), remap = false, require = 0)
    private void terravasta$built(final int worldX, final int worldZ, final int stride, @Coerce final Object spans, final CallbackInfo ci) {
        if (spans instanceof SeedGenHelp.Spans s) {
            SeedGenHelp.trim(SeedGenHelp.floor(worldX, worldZ, 16, minY), minY, s);
            SeedGenHelp.build(worldX, worldZ, minY, s);
        }
    }

    @Inject(method = "wantsChunk", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void terravasta$leaving(final int chunkX, final int chunkZ, final CallbackInfoReturnable<Boolean> cir) {
        if (SeedGenHelp.leaving)
            cir.setReturnValue(false);
    }
}
