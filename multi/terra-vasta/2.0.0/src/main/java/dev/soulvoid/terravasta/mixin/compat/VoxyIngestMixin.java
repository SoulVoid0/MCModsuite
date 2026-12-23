package dev.soulvoid.terravasta.mixin.compat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import dev.soulvoid.terravasta.client.SeedGenHelp;

/**
 * Which sections of a chunk Voxy takes. Those above block 4095 would come out at the bottom of its world (see
 * {@link VoxyHeightMixin}). Those deep under the ground cannot be seen from afar, and in a tall world there are some 250 to
 * a chunk: Voxy could not save them as fast as they came, and what waited (2.6 GB) filled the memory.
 */
@Pseudo
@Mixin(targets = "me.cortex.voxy.common.world.service.VoxelIngestService", remap = false)
public abstract class VoxyIngestMixin {

    /** The chunk being taken and its lowest section that counts. */
    @Unique private static final ThreadLocal<int[]> TERRAVASTA$LOWEST = ThreadLocal.withInitial(() -> new int[] {0, 0, Integer.MIN_VALUE});

    @Inject(method = "enqueueIngest(Lme/cortex/voxy/common/world/WorldEngine;Lnet/minecraft/world/level/chunk/LevelChunk;)Z", at = @At("HEAD"), remap = false, require = 0)
    private void terravasta$lowest(@Coerce final Object engine, final LevelChunk chunk, final CallbackInfoReturnable<Boolean> cir) {
        final int[] l = TERRAVASTA$LOWEST.get();
        l[0] = chunk.getPos().x;
        l[1] = chunk.getPos().z;
        l[2] = SeedGenHelp.lowestSection(chunk);
    }

    @Inject(method = "shouldIngestSection", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void terravasta$heights(final LevelChunkSection section, final int x, final int y, final int z, final CallbackInfoReturnable<Boolean> cir) {
        final int[] l = TERRAVASTA$LOWEST.get();
        if (y < -256 || y > 255 || x == l[0] && z == l[1] && y < l[2])
            cir.setReturnValue(false);
    }
}
