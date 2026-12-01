package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;

import dev.soulvoid.terravasta.delta.DeltaStorage;

@Mixin(ChunkSerializer.class)
public abstract class ChunkSerializerMixin {

    /**
     * A chunk that will be saved as a delta does not need its sections encoded at all: that encoding (an int[4096] per
     * section, thousands of sections per tall chunk) was most of the memory churn of the game.
     */
    @Inject(method = "write", at = @At("HEAD"))
    private static void terravasta$skipSections(final ServerLevel level, final ChunkAccess chunk, final CallbackInfoReturnable<CompoundTag> cir) {
        LevelChunk lc = null;
        if (chunk instanceof LevelChunk l)
            lc = l;
        else if (chunk instanceof ImposterProtoChunk ip)
            lc = ip.getWrapped();
        DeltaStorage.SKIP_SECTIONS.set(lc != null && DeltaStorage.willDelta(level, lc));
    }

    @Inject(method = "write", at = @At("RETURN"))
    private static void terravasta$writeDelta(final ServerLevel level, final ChunkAccess chunk, final CallbackInfoReturnable<CompoundTag> cir) {
        final boolean skipped = DeltaStorage.SKIP_SECTIONS.get();
        DeltaStorage.SKIP_SECTIONS.set(false);
        LevelChunk lc = null;
        if (chunk instanceof LevelChunk l)
            lc = l;
        else if (chunk instanceof ImposterProtoChunk ip)
            lc = ip.getWrapped();
        final boolean delta = lc != null && DeltaStorage.toDelta(level, lc, cir.getReturnValue());
        if (skipped && !delta) {
            // never write the placeholder sections: encode the chunk again in full
            org.slf4j.LoggerFactory.getLogger("Terra Vasta").warn("[Terra Vasta] chunk {} could not be saved as a delta, saving it in full", chunk.getPos());
            cir.setReturnValue(ChunkSerializer.write(level, chunk));
        }
    }
}
