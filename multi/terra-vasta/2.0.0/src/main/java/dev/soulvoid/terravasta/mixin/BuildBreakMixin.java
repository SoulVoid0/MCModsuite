package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayerGameMode;

import dev.soulvoid.terravasta.builds.Builds;

/** Forgets built blocks a player breaks (builds.Builds). */
@Mixin(ServerPlayerGameMode.class)
public abstract class BuildBreakMixin {

    @Shadow
    protected ServerLevel level;

    @Inject(method = "destroyBlock", at = @At("RETURN"))
    private void terravasta$forgetBuild(final BlockPos pos, final CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ())
            return;
        final Builds b = Builds.of(level);
        if (b != null)
            b.removed(pos);
    }
}
