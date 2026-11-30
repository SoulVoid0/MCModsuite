package dev.soulvoid.terravasta.mixin.client;

import java.nio.file.Path;
import java.util.Optional;
import java.util.OptionalLong;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.screens.worldselection.WorldCreationContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import dev.soulvoid.terravasta.Config;

/**
 * Makes Terra Vasta the preselected world type of a fresh "Create New World" screen. It sits at the end of the
 * normal world type list, so one click on "World Type" goes to Default (vanilla) and on through the others.
 */
@Mixin(WorldCreationUiState.class)
public abstract class WorldCreationUiStateMixin {

    @Shadow
    public abstract java.util.List<WorldCreationUiState.WorldTypeEntry> getNormalPresetList();

    @Shadow
    public abstract WorldCreationUiState.WorldTypeEntry getWorldType();

    @Shadow
    public abstract void setWorldType(WorldCreationUiState.WorldTypeEntry type);

    @Inject(method = "<init>", at = @At("TAIL"))
    private void terravasta$defaultType(final Path saves, final WorldCreationContext ctx, final Optional<ResourceKey<WorldPreset>> preset,
        final OptionalLong seed, final CallbackInfo ci) {
        if (seed.isPresent() || !Config.get(Config.DEFAULT_WORLD_TYPE, true))
            return; // re-creating an existing world keeps its type
        final var cur = getWorldType().preset();
        if (cur != null && !cur.is(WorldPresets.NORMAL))
            return;
        for (final WorldCreationUiState.WorldTypeEntry e : getNormalPresetList())
            if (e.preset() != null && e.preset().unwrapKey().map(k -> k.location().toString().equals("terravasta:realistic")).orElse(false)) {
                setWorldType(e);
                return;
            }
    }
}
