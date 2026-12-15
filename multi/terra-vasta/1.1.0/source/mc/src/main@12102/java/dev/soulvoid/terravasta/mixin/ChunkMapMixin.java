package dev.soulvoid.terravasta.mixin;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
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

    @Shadow
    private CompletableFuture<Optional<CompoundTag>> readChunk(final ChunkPos pos) {
        throw new AssertionError();
    }

    /** A delta-saved chunk loads as "not saved": the game generates it again, and the changes go back on at FULL. */
    @Redirect(method = "scheduleChunkLoad",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ChunkMap;readChunk(Lnet/minecraft/world/level/ChunkPos;)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<Optional<CompoundTag>> terravasta$readChunk(final ChunkMap self, final ChunkPos pos) {
        return readChunk(pos).thenApply(tag -> DeltaStorage.intercept(level, pos, tag));
    }

    /** Keep the position known as a full chunk, so the half-generated copy is never saved over the delta. */
    @Inject(method = "createEmptyChunk", at = @At("RETURN"))
    private void terravasta$markRegenerating(final ChunkPos pos, final CallbackInfoReturnable<ChunkAccess> cir) {
        if (DeltaStorage.pending(level).containsKey(dev.soulvoid.terravasta.Mc.packChunk(pos)))
            chunkTypeCache.put(dev.soulvoid.terravasta.Mc.packChunk(pos), (byte) 1);
    }
}
