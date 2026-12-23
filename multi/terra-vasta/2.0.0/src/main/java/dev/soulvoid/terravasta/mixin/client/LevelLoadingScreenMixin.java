package dev.soulvoid.terravasta.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import dev.soulvoid.terravasta.core.terrain.Progress;

/**
 * Before the first chunk of a new world can be made its rivers, cities and roads are laid out, which takes a while with
 * the bar at 0%. Says so, so the game does not look frozen.
 */
@Mixin(LevelLoadingScreen.class)
public abstract class LevelLoadingScreenMixin extends Screen {

    @Unique private long terravasta$since;

    private LevelLoadingScreenMixin() {
        super(Component.empty());
    }

    @Inject(method = "render", at = @At("TAIL"), require = 0)
    private void terravasta$whatIsGoingOn(final GuiGraphics g, final int mouseX, final int mouseY, final float partialTick, final CallbackInfo ci) {
        final int stage = Progress.stage();
        if (stage == Progress.NONE)
            return;
        final long now = net.minecraft.Util.getMillis();
        if (terravasta$since == 0)
            terravasta$since = now;
        final String[] keys = {"", "start", "roads", "rivers"};
        final int y = height - 44;
        g.drawCenteredString(font, Component.translatable("terravasta.loading." + keys[stage], (now - terravasta$since) / 1000), width / 2, y, 0xFFFFFF);
        g.drawCenteredString(font, Component.translatable("terravasta.loading.wait"), width / 2, y + 12, 0xA0A0A0);
    }
}
