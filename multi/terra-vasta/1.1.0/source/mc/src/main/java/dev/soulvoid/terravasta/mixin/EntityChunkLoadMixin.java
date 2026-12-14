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
        if (level instanceof ServerLevel sl && DeltaStorage.inTerraVastaWorld(sl))
            return null;
        return level.getChunk(x, z);
    }

    /**
     * A falling entity casts a ray along its move each tick to see whether it passed something that resets the fall
     * (cobweb, scaffolding, water...). The ray reads blocks through a blocking chunk load, so a player teleported into
     * terrain still generating froze the server until that chunk was done (seconds for a tall chunk). A chunk that is
     * not complete holds nothing to hit yet (collisions see it as empty too): the ray misses.
     */
    @Redirect(method = "move", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;clip(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;"))
    private net.minecraft.world.phys.BlockHitResult terravasta$noBlockingClip(final Level level, final net.minecraft.world.level.ClipContext ctx) {
        if (level instanceof ServerLevel sl && DeltaStorage.inTerraVastaWorld(sl)) {
            final net.minecraft.world.phys.Vec3 from = ctx.getFrom(), to = ctx.getTo();
            final var cache = sl.getChunkSource();
            if (cache.getChunkNow(net.minecraft.util.Mth.floor(from.x) >> 4, net.minecraft.util.Mth.floor(from.z) >> 4) == null
                || cache.getChunkNow(net.minecraft.util.Mth.floor(to.x) >> 4, net.minecraft.util.Mth.floor(to.z) >> 4) == null)
                return net.minecraft.world.phys.BlockHitResult.miss(to, net.minecraft.core.Direction.UP,
//#if MC >= 11904
                    net.minecraft.core.BlockPos.containing(to));
//#else
//$$                    new net.minecraft.core.BlockPos(to));
//#endif
        }
        return level.clip(ctx);
    }

    /**
     * A movement packet moves the server's player through Entity.move, which reads the block underneath (and more)
     * through blocking loads. While the player's own chunk is not complete the server moves it without those reads
     * (ServerPlayerTickMixin skips its own tick the same way).
     */
    @org.spongepowered.asm.mixin.injection.Inject(method = "move", at = @At("HEAD"), cancellable = true, require = 0)
    private void terravasta$waitForChunk(final net.minecraft.world.entity.MoverType type, final net.minecraft.world.phys.Vec3 delta,
                                         final org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        if (!((Object) this instanceof net.minecraft.server.level.ServerPlayer p))
            return;
//#if MC >= 12106
        final ServerLevel level = p.level();
//#else
//#if MC >= 12000
//$$        final ServerLevel level = p.serverLevel();
//#else
//$$        final ServerLevel level = p.getLevel();
//#endif
//#endif
        if (DeltaStorage.inTerraVastaWorld(level)
            && level.getChunkSource().getChunkNow(net.minecraft.util.Mth.floor(p.getX()) >> 4, net.minecraft.util.Mth.floor(p.getZ()) >> 4) == null) {
            // nothing to collide with yet (collisions see the chunk as empty too): follow the move as is, so the server
            // stays where the client is and does not pull it back as "moved wrongly"
            p.setPos(p.getX() + delta.x, p.getY() + delta.y, p.getZ() + delta.z);
            ci.cancel();
        }
    }

    /** The "is my head under water" check each tick: same blocking load when the entity stands in a chunk still generating. */
    @Redirect(method = "updateFluidOnEyes", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getFluidState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;"))
    private net.minecraft.world.level.material.FluidState terravasta$noBlockingEyes(final Level level, final net.minecraft.core.BlockPos pos) {
        if (level instanceof ServerLevel sl && DeltaStorage.inTerraVastaWorld(sl)
            && sl.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null)
            return net.minecraft.world.level.material.Fluids.EMPTY.defaultFluidState();
        return level.getFluidState(pos);
    }
}
