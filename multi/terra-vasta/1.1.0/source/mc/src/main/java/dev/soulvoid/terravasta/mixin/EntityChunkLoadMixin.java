package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

import dev.soulvoid.terravasta.delta.DeltaStorage;

/**
 * (Neo)Forge patches Entity.setPosRaw to load the chunk an entity moves into, on the server thread, blocking until it
 * is fully generated. Flying into new terrain then froze the whole server for seconds at a time (no chunks sent, no
 * ticks) because a tall chunk takes far longer to generate than a vanilla one. Vanilla never does this; in Terra Vasta
 * worlds the chunk is left to the normal player ticket instead. No effect where the patch does not exist (Fabric).
 */
@Mixin(Entity.class)
public abstract class EntityChunkLoadMixin {
    @Redirect(method = "setPosRaw", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getChunk(II)Lnet/minecraft/world/level/chunk/LevelChunk;"))
    private LevelChunk terravasta$noBlockingLoad(final Level level, final int x, final int z) {
        if (level instanceof ServerLevel sl && DeltaStorage.isTerraVasta(sl))
            return null;
        return level.getChunk(x, z);
    }
}
