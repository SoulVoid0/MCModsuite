package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import dev.soulvoid.terravasta.Config;

/** Players walk up full blocks (like a horse), except while sneaking: rough terrain is easier to cross. */
@Mixin(LivingEntity.class)
public abstract class StepUpMixin {

    @Inject(method = "maxUpStep", at = @At("RETURN"), cancellable = true)
    private void terravasta$stepUp(final CallbackInfoReturnable<Float> cir) {
        if ((Object) this instanceof Player p && Config.stepUp() && !p.isShiftKeyDown() && cir.getReturnValueF() < 1.0f)
            cir.setReturnValue(1.0f);
    }
}
