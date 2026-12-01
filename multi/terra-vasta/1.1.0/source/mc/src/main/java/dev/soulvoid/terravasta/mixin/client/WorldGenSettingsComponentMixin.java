package dev.soulvoid.terravasta.mixin.client;

import java.util.Optional;
import java.util.OptionalLong;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationContext;
import net.minecraft.client.gui.screens.worldselection.WorldGenSettingsComponent;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import dev.soulvoid.terravasta.Config;

/**
 * 1.19-1.19.3: makes Terra Vasta the preselected world type of a fresh "Create New World" screen (one click on
 * "World Type" goes on to Default). 1.19.4+ does this in WorldCreationUiStateMixin.
 */
@Mixin(WorldGenSettingsComponent.class)
public abstract class WorldGenSettingsComponentMixin {

    @Shadow private CycleButton<Holder<WorldPreset>> typeButton;
    @Shadow private Optional<Holder<WorldPreset>> preset;
    @Shadow private OptionalLong seed;
    @Shadow private WorldCreationContext settings;
    @Unique private boolean terravasta$applied;

    @Shadow
    private static Optional<Holder<WorldPreset>> findPreset(final WorldCreationContext ctx, final Optional<ResourceKey<WorldPreset>> key) {
        throw new AssertionError();
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void terravasta$defaultType(final CreateWorldScreen screen, final Minecraft mc, final Font font, final CallbackInfo ci) {
        if (terravasta$applied)
            return;
        terravasta$applied = true;
        if (seed.isPresent() || !Config.get(Config.DEFAULT_WORLD_TYPE, true))
            return; // re-creating an existing world keeps its type
        if (preset.isPresent() && !preset.get().is(WorldPresets.NORMAL))
            return;
//#if MC >= 11903
        final ResourceKey<WorldPreset> key = ResourceKey.create(net.minecraft.core.registries.Registries.WORLD_PRESET, dev.soulvoid.terravasta.TerraVasta.id("terravasta", "vast"));
//#else
//$$        final ResourceKey<WorldPreset> key = ResourceKey.create(net.minecraft.core.Registry.WORLD_PRESET_REGISTRY, dev.soulvoid.terravasta.TerraVasta.id("terravasta", "vast"));
//#endif
        final Optional<Holder<WorldPreset>> tv = findPreset(settings, Optional.of(key));
        if (tv.isEmpty())
            return;
        final Holder<WorldPreset> h = tv.get();
        preset = tv;
        typeButton.setValue(h);
//#if MC >= 11903
        settings = settings.withDimensions((frozen, dims) -> h.value().createWorldDimensions());
//#else
//$$        settings = settings.withSettings((WorldCreationContext.SimpleUpdater) wgs -> h.value().recreateWorldGenSettings(wgs));
//#endif
        screen.refreshWorldGenSettingsVisibility();
    }
}
