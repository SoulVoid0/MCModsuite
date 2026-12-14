package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

import dev.soulvoid.terravasta.delta.DeltaStorage;

/**
 * Collision checks on the server ask for the chunk with "do not load", but a chunk that is still generating is waited
 * for anyway, on the server thread. Moving into terrain that is not generated yet then froze the server until it was.
 * In Terra Vasta worlds a chunk that is not ready simply has no collisions yet (the client does not move the player
 * there before it has the chunk).
 */
@Mixin(Level.class)
public abstract class LevelCollisionMixin {
    @Inject(method = "getChunkForCollisions", at = @At("HEAD"), cancellable = true)
    private void terravasta$readyOnly(final int x, final int z, final CallbackInfoReturnable<BlockGetter> cir) {
        if ((Object) this instanceof ServerLevel sl && DeltaStorage.inTerraVastaWorld(sl))
            cir.setReturnValue(sl.getChunkSource().getChunkNow(x, z));
    }
}
