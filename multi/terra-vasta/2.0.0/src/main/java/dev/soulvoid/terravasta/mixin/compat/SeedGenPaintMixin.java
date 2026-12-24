package dev.soulvoid.terravasta.mixin.compat;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import dev.soulvoid.terravasta.client.SeedGenPaint;

/** Voxy SeedGen: of what other mods put into a chunk, only what can be seen from afar ({@link SeedGenPaint}). */
@Pseudo
@Mixin(targets = "mobius.voxyseedgen.terrain.BiomeTrees", remap = false)
public abstract class SeedGenPaintMixin {

    @Inject(method = "paintingFor", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private static void terravasta$seen(final Holder<Biome> biome, final CallbackInfoReturnable<List<Holder<PlacedFeature>>> cir) {
        cir.setReturnValue(SeedGenPaint.seen(biome, cir.getReturnValue()).features());
    }

    @Inject(method = "paintingIsAMods", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void terravasta$mods(final Holder<Biome> biome, final CallbackInfoReturnable<Boolean> cir) {
        final SeedGenPaint.Seen s = SeedGenPaint.known(biome);
        if (s != null)
            cir.setReturnValue(s.ofMods());
    }
}
