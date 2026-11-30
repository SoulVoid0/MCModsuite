package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

/**
 * Development only: with -Dterravasta.gametestPreset=true the GameTest server world uses the Terra Vasta preset
 * instead of superflat. Does nothing in normal play.
 */
@Mixin(GameTestServer.class)
public abstract class GameTestServerMixin {

    @ModifyArg(method = "lambda$create$1", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/core/Registry;getHolderOrThrow(Lnet/minecraft/resources/ResourceKey;)Lnet/minecraft/core/Holder$Reference;"))
    private static ResourceKey<?> terravasta$preset(final ResourceKey<?> key) {
        if (Boolean.getBoolean("terravasta.gametestPreset"))
            return ResourceKey.create(Registries.WORLD_PRESET, ResourceLocation.fromNamespaceAndPath("terravasta", "realistic"));
        return key;
    }
}
