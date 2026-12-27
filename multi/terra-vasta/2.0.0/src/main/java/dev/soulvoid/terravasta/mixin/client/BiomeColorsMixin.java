package dev.soulvoid.terravasta.mixin.client;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.world.level.ColorResolver;

import dev.soulvoid.terravasta.client.GeoLook;

/** Grass, leaves and water take their colour from the climate where there are no biomes (client.GeoLook). Sodium asks here too. */
@Mixin(BiomeColors.class)
public abstract class BiomeColorsMixin {

    @Shadow @Final @Mutable public static ColorResolver GRASS_COLOR_RESOLVER;
    @Shadow @Final @Mutable public static ColorResolver FOLIAGE_COLOR_RESOLVER;
    @Shadow @Final @Mutable public static ColorResolver WATER_COLOR_RESOLVER;

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void terravasta$byPlace(final CallbackInfo ci) {
        GRASS_COLOR_RESOLVER = GeoLook::grass;
        FOLIAGE_COLOR_RESOLVER = GeoLook::foliage;
        WATER_COLOR_RESOLVER = GeoLook::water;
    }
}
