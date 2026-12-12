package dev.soulvoid.terravasta.mixin.compat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Create: rope pulleys and elevator pulleys reach at most kinetics.maxRopeLength blocks (384 by default), so in a world
 * tens of thousands of blocks tall they could not go from the top to the bottom. In a tall world the limit is at least
 * the full world height. Create itself still stops the rope at the bottom of the world (PulleyBlockEntity
 * getExtensionRange), so nothing can extend into the void. A higher value in Create's config is kept.
 */
@Pseudo
@Mixin(targets = "net.createmod.catnip.config.ConfigBase$CValue", remap = false)
public abstract class CreateRopeLengthMixin {

    @Shadow(remap = false)
    protected String name;

    /** At least this: more than the tallest world Terra Vasta makes (65 504 blocks). */
    private static final int TERRAVASTA$FULL_HEIGHT = 65536;

    @Inject(method = "get", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void terravasta$fullHeightRope(final CallbackInfoReturnable<Object> cir) {
        if ("maxRopeLength".equals(name) && dev.soulvoid.terravasta.TallWorlds.tall()
            && cir.getReturnValue() instanceof Integer v && v < TERRAVASTA$FULL_HEIGHT)
            cir.setReturnValue(TERRAVASTA$FULL_HEIGHT);
    }
}
