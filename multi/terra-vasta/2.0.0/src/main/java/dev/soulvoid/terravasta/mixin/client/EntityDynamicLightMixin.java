package dev.soulvoid.terravasta.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;

import dev.soulvoid.terravasta.client.DynamicLights;

/** Mobs and items standing in moving light (DynamicLights) are lit by it too. */
@Mixin(EntityRenderer.class)
public abstract class EntityDynamicLightMixin<T extends Entity> {

    @Inject(method = "getBlockLightLevel", at = @At("RETURN"), cancellable = true, require = 0)
    private void terravasta$dynamicLight(final T entity, final BlockPos pos, final CallbackInfoReturnable<Integer> cir) {
        final int dyn = DynamicLights.levelAt(pos);
        if (dyn > cir.getReturnValueI())
            cir.setReturnValue(dyn);
    }
}
