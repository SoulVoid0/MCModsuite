package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.level.border.WorldBorder;

import dev.soulvoid.terravasta.TallWorlds;

/** Caps the world border at the horizontal range packed block positions can hold (see BlockPosMixin). */
@Mixin(WorldBorder.class)
public abstract class WorldBorderMixin {

    @Shadow
    int absoluteMaxSize;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void terravasta$init(final CallbackInfo ci) {
        absoluteMaxSize = Math.min(absoluteMaxSize, TallWorlds.MAX_XZ - 16);
    }

    @ModifyVariable(method = "setAbsoluteMaxSize", at = @At("HEAD"), argsOnly = true)
    private int terravasta$cap(final int size) {
        return Math.min(size, TallWorlds.MAX_XZ - 16);
    }
}
