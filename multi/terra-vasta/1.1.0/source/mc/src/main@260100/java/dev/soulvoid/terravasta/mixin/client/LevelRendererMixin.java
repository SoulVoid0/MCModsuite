package dev.soulvoid.terravasta.mixin.client;

import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mojang.blaze3d.framegraph.FramePass;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.level.material.FogType;

import dev.soulvoid.terravasta.client.TvRenderer;

/**
 * 26.x renders the level through a frame graph: our sky and far terrain become a pass between the vanilla sky and the
 * main (terrain) pass, and clouds and post effects passes after it. Each pass runs outside any vanilla render pass.
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {

    @Shadow @Final private LevelTargetBundle targets;
    @Shadow @Final private LevelRenderState levelRenderState;

    @Unique private FrameGraphBuilder terravasta$graph;
    @Unique private TvRenderer.Frame terravasta$frame;

//#if MC >= 260200
    @ModifyArg(method = "render",
//#else
//$$    @ModifyArg(method = "renderLevel",
//#endif
        at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/LevelRenderer;addMainPass"),
        index = 0)
    private FrameGraphBuilder terravasta$beforeMain(final FrameGraphBuilder graph) {
        final CameraRenderState c = levelRenderState.cameraRenderState;
        final Matrix4f proj = TvRenderer.levelProjection != null ? new Matrix4f(TvRenderer.levelProjection) : new Matrix4f(c.projectionMatrix);
        final TvRenderer.Frame f = new TvRenderer.Frame(c.pos, c.fogType != FogType.NONE, new Matrix4f(c.viewRotationMatrix), proj,
//#if MC >= 260300
            levelRenderState.worldPartialTicks);
//#else
//$$            net.minecraft.client.Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false));
//#endif
        terravasta$graph = graph;
        terravasta$frame = f;
        terravasta$pass(graph, "terravasta_sky", TvRenderer.AFTER_SKY, f);
        return graph;
    }

//#if MC >= 260200
    @Inject(method = "render",
//#else
//$$    @Inject(method = "renderLevel",
//#endif
        at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;execute(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder$Inspector;)V"))
    private void terravasta$beforeExecute(final CallbackInfo ci) {
        if (terravasta$graph == null)
            return;
        terravasta$pass(terravasta$graph, "terravasta_clouds", TvRenderer.AFTER_WEATHER, terravasta$frame);
        terravasta$pass(terravasta$graph, "terravasta_post", TvRenderer.AFTER_LEVEL, terravasta$frame);
        terravasta$graph = null;
    }

    @Unique
    private void terravasta$pass(final FrameGraphBuilder graph, final String name, final int stage, final TvRenderer.Frame f) {
        final FramePass pass = graph.addPass(name);
        targets.main = pass.readsAndWrites(targets.main);
        pass.executes(() -> TvRenderer.INSTANCE.onStage(stage, f));
    }
}
