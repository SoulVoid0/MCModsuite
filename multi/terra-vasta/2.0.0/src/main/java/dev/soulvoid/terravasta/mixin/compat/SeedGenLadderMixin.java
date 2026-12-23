package dev.soulvoid.terravasta.mixin.compat;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.soulvoid.terravasta.client.SeedGenHelp;

/** Voxy SeedGen's coarser land, as {@link SeedGenChunksMixin}. */
@Pseudo
@Mixin(targets = "mobius.voxyseedgen.voxy.LadderWriter", remap = false)
public abstract class SeedGenLadderMixin {

    @Shadow(remap = false) @Final private int minY;
    @Shadow(remap = false) @Final @Mutable private int maxY;

    @Inject(method = "<init>", at = @At("RETURN"), remap = false, require = 0)
    private void terravasta$heights(final CallbackInfo ci) {
        maxY = Math.min(maxY, SeedGenHelp.TOP);
    }

    /** The third division works out the lowest voxel of a column: {@code floorDiv(minY, voxelBlocks)}. */
    @Redirect(method = "writeStack", at = @At(value = "INVOKE", target = "Ljava/lang/Math;floorDiv(II)I", ordinal = 2), remap = false, require = 0)
    private int terravasta$lowest(final int minY, final int voxelBlocks, final int level, final int worldX, final int worldZ) {
        return Math.floorDiv(SeedGenHelp.floor(worldX, worldZ, voxelBlocks, minY), voxelBlocks);
    }

    /**
     * The fourth works out the highest: {@code floorDiv(maxY - 1, voxelBlocks)}. It writes air from there down, into
     * sections it then throws away; whole sections (32 voxels) up to a little over the land do.
     */
    @Redirect(method = "writeStack", at = @At(value = "INVOKE", target = "Ljava/lang/Math;floorDiv(II)I", ordinal = 3), remap = false, require = 0)
    private int terravasta$highest(final int last, final int voxelBlocks, final int level, final int worldX, final int worldZ, @Coerce final Object spans) {
        final int all = Math.floorDiv(last, voxelBlocks);
        if (!(spans instanceof SeedGenHelp.Spans s))
            return all;
        final int top = Math.max(SeedGenHelp.top(worldX, worldZ, 32 * voxelBlocks, last), minY + SeedGenHelp.solid(s) + voxelBlocks);
        return Math.min(all, Math.floorDiv(top, voxelBlocks) | 31);
    }

    /** The abandoned cities, roads and farms: it does not know of them. */
    @Inject(method = "column", at = @At("HEAD"), remap = false, require = 0)
    private void terravasta$built(final int worldX, final int worldZ, final int stride, @Coerce final Object spans, final CallbackInfo ci) {
        if (spans instanceof SeedGenHelp.Spans s)
            SeedGenHelp.build(worldX, worldZ, minY, s);
    }

    @Inject(method = "wantsChunk", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void terravasta$leaving(final int chunkX, final int chunkZ, final CallbackInfoReturnable<Boolean> cir) {
        if (SeedGenHelp.leaving)
            cir.setReturnValue(false);
    }
}
