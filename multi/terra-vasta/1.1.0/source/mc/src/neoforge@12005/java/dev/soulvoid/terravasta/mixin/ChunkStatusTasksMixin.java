package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatusTasks;

import dev.soulvoid.terravasta.delta.DeltaChunk;

//#if MC >= 12100
@Mixin(ChunkStatusTasks.class)
public abstract class ChunkStatusTasksMixin {
//#else
//$$@Mixin(net.minecraft.server.level.ChunkMap.class)
//$$public abstract class ChunkStatusTasksMixin {
//$$
//$$    /** 1.20.5-1.20.6: the load event is posted in ChunkMap.protoChunkToFullChunk's lambda. */
//$$    @ModifyArg(method = "lambda$protoChunkToFullChunk$35",
//$$        at = @At(value = "INVOKE", target = "Lnet/neoforged/neoforge/event/level/ChunkEvent$Load;<init>(Lnet/minecraft/world/level/chunk/ChunkAccess;Z)V"),
//$$        index = 1)
//$$    private boolean terravasta$notNew(final ChunkAccess chunk, final boolean newChunk) {
//$$        return newChunk && !(chunk instanceof DeltaChunk d && d.terravasta$restored());
//$$    }
//$$}
//#endif
//#if MC >= 12100

    /** A chunk restored from a delta save is not a new chunk: mods must not run their "new chunk" logic again. */
    // the lambda's number differs between versions; only one of them creates the load event
    @ModifyArg(method = {"lambda$full$0", "lambda$full$2"},
//#if MC >= 12104
        at = @At(value = "INVOKE", target = "Lnet/neoforged/neoforge/event/level/ChunkEvent$Load;<init>(Lnet/minecraft/world/level/chunk/LevelChunk;Z)V"),
        index = 1)
    private static boolean terravasta$notNew(final net.minecraft.world.level.chunk.LevelChunk chunk, final boolean newChunk) {
//#else
//$$        at = @At(value = "INVOKE", target = "Lnet/neoforged/neoforge/event/level/ChunkEvent$Load;<init>(Lnet/minecraft/world/level/chunk/ChunkAccess;Z)V"),
//$$        index = 1)
//$$    private static boolean terravasta$notNew(final ChunkAccess chunk, final boolean newChunk) {
//#endif
        return newChunk && !(chunk instanceof DeltaChunk d && d.terravasta$restored());
    }
}
//#endif
