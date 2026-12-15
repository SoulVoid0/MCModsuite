package dev.soulvoid.terravasta.mixin.client;

import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import net.minecraft.client.renderer.GameRenderer;

import dev.soulvoid.terravasta.client.TvRenderer;

/** Keeps the level projection of this frame (with view bobbing and distortion), which our passes reconstruct depth with. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {

    @ModifyArg(method = "renderLevel", at = @At(value = "INVOKE",
//#if MC >= 260100
        target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"))
//#elseif MC >= 12106
//$$        target = "Lnet/minecraft/client/renderer/PerspectiveProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"))
//#else
//$$        target = "Lcom/mojang/blaze3d/systems/RenderSystem;setProjectionMatrix(Lorg/joml/Matrix4f;Lcom/mojang/blaze3d/ProjectionType;)V"))
//#endif
    private Matrix4f terravasta$projection(final Matrix4f proj) {
        TvRenderer.levelProjection = new Matrix4f(proj);
        return proj;
    }
}
