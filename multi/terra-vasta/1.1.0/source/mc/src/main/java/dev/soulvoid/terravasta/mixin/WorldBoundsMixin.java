package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import dev.soulvoid.terravasta.TallWorlds;

/** Blocks beyond the repacked horizontal range (see BlockPosMixin) are outside the world. */
@Mixin(Level.class)
public abstract class WorldBoundsMixin {

    @Inject(method = "isInWorldBoundsHorizontal", at = @At("RETURN"), cancellable = true)
    private static void terravasta$bounds(final BlockPos pos, final CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && (Math.abs(pos.getX()) >= TallWorlds.MAX_XZ || Math.abs(pos.getZ()) >= TallWorlds.MAX_XZ))
            cir.setReturnValue(false);
    }
}
