package dev.soulvoid.terravasta.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.effect.MobEffects;

import dev.soulvoid.terravasta.Config;
import dev.soulvoid.terravasta.net.TvClientState;

/**
 * Darkness of deep, unlit places in Terra Vasta worlds. Minecraft draws a block with no light at all still faintly
 * visible; here that faint glow fades with depth, from none at y 0 to almost nothing at y -3000, so deep caves need
 * torches. Applied to the lightmap (mixin.client.LightTextureMixin): only its dim entries are darkened, so places lit
 * by torches, lava or the sky look as before.
 */
public final class DeepDark {

    /** Depth (below y 0) where the darkness starts and where it is full. */
    private static final float START = 0f, FULL = 3000f;
    /** How much of the faint glow is taken away at full depth. */
    private static final float MAX = 0.97f;

    /** 0 (no change) to MAX for the camera's depth, or 0 outside Terra Vasta worlds. */
    public static float amount() {
        if (!Config.get(Config.DEEP_DARK, true))
            return 0f;
        final Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null)
            return 0f;
        if (TvClientState.model(mc.level.dimension().location()) == null)
            return 0f;
        if (mc.player.hasEffect(MobEffects.NIGHT_VISION) || mc.player.hasEffect(MobEffects.CONDUIT_POWER))
            return 0f;
        final double depth = START - ClientMc.cameraPos().y;
        if (depth <= 0)
            return 0f;
        final float t = (float) Math.min(1.0, depth / (FULL - START));
        // eases in: barely noticed near the top, steep towards the bottom
        return MAX * (float) Math.sqrt(t);
    }

    /** Brightness factor for a lightmap entry with this block and sky light (0 to 15). */
    public static float factor(final float amount, final int block, final int sky) {
        final float lit = Math.max(block, sky) / 15f;
        final float dim = (1f - lit) * (1f - lit);
        return 1f - amount * dim;
    }

    private DeepDark() {}
}
