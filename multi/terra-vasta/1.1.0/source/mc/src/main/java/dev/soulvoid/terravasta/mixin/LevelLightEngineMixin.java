package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.lighting.LevelLightEngine;

/** Before 1.20: a block change in a section left without light storage ({@link dev.soulvoid.terravasta.TallLight}) turns it on. */
@Mixin(LevelLightEngine.class)
public abstract class LevelLightEngineMixin {

    @Shadow
    public abstract void updateSectionStatus(SectionPos pos, boolean empty);

    @Inject(method = "checkBlock", at = @At("HEAD"))
    private void terravasta$enable(final BlockPos pos, final CallbackInfo ci) {
        updateSectionStatus(SectionPos.of(pos), false);
    }
}
