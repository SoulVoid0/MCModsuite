package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerChunkCache;

@Mixin(ServerChunkCache.class)
public interface ServerChunkCacheAccessor {
    /** The chunk's holder if any generation or loading of it is in progress or done (null: nothing asked for it). */
    @Invoker("getVisibleChunkIfPresent")
    ChunkHolder terravasta$holder(long pos);
}
