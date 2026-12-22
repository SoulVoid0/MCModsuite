package dev.soulvoid.terravasta.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;

import dev.soulvoid.terravasta.client.ChunkAnswers;

/** The start of every frame, drawn or not. */
@Mixin(Minecraft.class)
public abstract class MinecraftFrameMixin {
    @Inject(method = "runTick", at = @At("HEAD"))
    private void terravasta$frame(final boolean renderLevel, final CallbackInfo ci) {
        ChunkAnswers.frame();
    }
}
