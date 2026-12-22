package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.server.commands.LocateCommand;

/** /locate squares distances as ints, so anything more than 46 km off was "0 blocks away" or a wrong number. */
@Mixin(LocateCommand.class)
public abstract class LocateCommandMixin {

    @Inject(method = "dist", at = @At("HEAD"), cancellable = true, require = 0)
    private static void terravasta$far(final int x1, final int z1, final int x2, final int z2, final CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue((float) Math.hypot((double) x2 - x1, (double) z2 - z1));
    }
}
