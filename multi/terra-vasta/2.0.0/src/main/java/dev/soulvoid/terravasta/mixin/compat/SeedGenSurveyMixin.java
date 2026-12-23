package dev.soulvoid.terravasta.mixin.compat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.soulvoid.terravasta.client.SeedGenHelp;

/**
 * Before it starts, Voxy SeedGen compares its reading of the ground with the game's at places all over the world, on the
 * server thread. With rivers and roads that lays out every continent it looks at, and the world stood still for 50 s;
 * both sides leave them out here.
 */
@Pseudo
@Mixin(targets = "mobius.voxyseedgen.terrain.SeedTerrain", remap = false)
public abstract class SeedGenSurveyMixin {

    @Inject(method = "createOrNull(Lmobius/voxyseedgen/terrain/WorldBasis;)Lmobius/voxyseedgen/terrain/SeedTerrain;", at = @At("HEAD"), remap = false, require = 0)
    private static void terravasta$bare(final CallbackInfoReturnable<?> cir) {
        SeedGenHelp.survey(true);
    }

    @Inject(method = "createOrNull(Lmobius/voxyseedgen/terrain/WorldBasis;)Lmobius/voxyseedgen/terrain/SeedTerrain;", at = @At("RETURN"), remap = false, require = 0)
    private static void terravasta$whole(final CallbackInfoReturnable<?> cir) {
        SeedGenHelp.survey(false);
    }
}
