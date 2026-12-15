package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.server.level.ServerLevel;

import dev.soulvoid.terravasta.builds.Builds;

/** When a level is saved (autosave, /save-all, pause, shutdown), its builds go to disk and to the far terrain. */
@Mixin(ServerLevel.class)
public abstract class BuildSaveMixin {

    @Inject(method = "save", at = @At("RETURN"))
    private void terravasta$saveBuilds(final CallbackInfo ci) {
        final Builds b = Builds.of((ServerLevel) (Object) this);
        if (b != null)
            b.saved();
    }
}
