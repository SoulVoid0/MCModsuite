package dev.soulvoid.terravasta.mixin;

import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import it.unimi.dsi.fastutil.longs.Long2ByteMap;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;

import dev.soulvoid.terravasta.delta.DeltaStorage;

@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin {

    @Shadow @Final
    ServerLevel level;
    @Shadow @Final
    private Long2ByteMap chunkTypeCache;
    @Shadow @Final
    private Queue<Runnable> unloadQueue;

    @Shadow
    protected abstract CompletableFuture<Optional<CompoundTag>> readChunk(ChunkPos pos);

    /**
     * Saved Terra Vasta chunks are decoded, and their unsaved deep sections built again, on a worker thread before the
     * chunk reaches the server thread (delta.ColumnStorage). A chunk saved as a delta by versions before 1.5.8 loads as
     * "not saved": the game generates it again, and the changes go back on at FULL (it is saved in the new format after).
     */
    @Redirect(method = "scheduleChunkLoad",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ChunkMap;readChunk(Lnet/minecraft/world/level/ChunkPos;)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<Optional<CompoundTag>> terravasta$readChunk(final ChunkMap self, final ChunkPos pos) {
        if (!DeltaStorage.isTerraVasta(level))
            return readChunk(pos);
        return readChunk(pos).thenApplyAsync(
            tag -> dev.soulvoid.terravasta.delta.ColumnStorage.prepare(level, pos, DeltaStorage.intercept(level, pos, tag)),
            net.minecraft.Util.backgroundExecutor());
    }

    /** Keep the position known as a full chunk, so the half-generated copy is never saved over the delta. */
    @Inject(method = "createEmptyChunk", at = @At("RETURN"))
    private void terravasta$markRegenerating(final ChunkPos pos, final CallbackInfoReturnable<ChunkAccess> cir) {
        if (DeltaStorage.pending(level).containsKey(dev.soulvoid.terravasta.Mc.packChunk(pos)))
            chunkTypeCache.put(dev.soulvoid.terravasta.Mc.packChunk(pos), (byte) 1);
    }

    /**
     * A chunk still generating (a proto chunk) whose own features have not run yet and that no neighbour's features
     * wrote into is a pure function of the seed: it is not saved, and simply generated again if it is ever needed. Once
     * its features ran it is saved like any chunk: generating it again would run them again, into neighbours that may
     * have changed since.
     */
    @Inject(method = "save(Lnet/minecraft/world/level/chunk/ChunkAccess;)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void terravasta$skipProto(final ChunkAccess chunk, final CallbackInfoReturnable<Boolean> cir) {
        if (!(chunk instanceof net.minecraft.world.level.chunk.ProtoChunk) || chunk instanceof net.minecraft.world.level.chunk.ImposterProtoChunk
            || !DeltaStorage.isTerraVasta(level))
            return;

        if (chunk.getPersistedStatus().isOrAfter(net.minecraft.world.level.chunk.status.ChunkStatus.FEATURES))





            return;
        for (final net.minecraft.world.level.chunk.LevelChunkSection s : chunk.getSections())
            if (((dev.soulvoid.terravasta.delta.DeltaSection) s).terravasta$changed() != null)
                return; // holds blocks a finished neighbour put there: keep it
        cir.setReturnValue(false);
    }

    @Unique private int terravasta$unloads;

    @Inject(method = "processUnloads", require = 0, at = @At(value = "INVOKE", target = "Ljava/util/Queue;size()I"))
    private void terravasta$countUnloads(final BooleanSupplier hasMoreTime, final CallbackInfo ci) {
        terravasta$unloads = unloadQueue.size();
    }

    /**
     * Each waiting unload is tried once per call. One whose chunk is still being generated puts itself back in the
     * queue, and as there is always "more time" while a world closes, vanilla then tried it for ever, without the server
     * thread ever getting to the work that chunk was waiting for: "Saving world" never ended.
     */
    @Redirect(method = "processUnloads", require = 0, at = @At(value = "INVOKE", target = "Ljava/util/Queue;poll()Ljava/lang/Object;"))
    private Object terravasta$unloadOnce(final Queue<Runnable> queue) {
        return terravasta$unloads-- > 0 ? queue.poll() : null;
    }
}
