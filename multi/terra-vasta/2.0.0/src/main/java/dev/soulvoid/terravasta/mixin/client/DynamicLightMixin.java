package dev.soulvoid.terravasta.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

import dev.soulvoid.terravasta.client.DynamicLights;

/** Adds moving light (DynamicLights) where blocks, block entities and particles read their light for drawing. */
@Mixin(LevelRenderer.class)
public abstract class DynamicLightMixin {

    @Inject(method = "getLightColor(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I",
        at = @At("RETURN"), cancellable = true, require = 0)
    private static void terravasta$dynamicLight(final BlockAndTintGetter level, final BlockState state, final BlockPos pos,
                                                final CallbackInfoReturnable<Integer> cir) {
        final int packed = cir.getReturnValueI();
        final int lit = DynamicLights.addTo(packed, pos);
        if (lit != packed)
            cir.setReturnValue(lit);
    }
}
