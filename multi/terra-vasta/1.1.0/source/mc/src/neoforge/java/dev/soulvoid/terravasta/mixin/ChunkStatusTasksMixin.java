package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatusTasks;

import dev.soulvoid.terravasta.delta.DeltaChunk;

@Mixin(ChunkStatusTasks.class)
public abstract class ChunkStatusTasksMixin {

    /** A chunk restored from a delta save is not a new chunk: mods must not run their "new chunk" logic again. */
    // the lambda's number differs between versions; only one of them creates the load event
    @ModifyArg(method = {"lambda$full$0", "lambda$full$2"},
//#if MC >= 12102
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
