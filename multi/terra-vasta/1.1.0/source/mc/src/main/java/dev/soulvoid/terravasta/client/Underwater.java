package dev.soulvoid.terravasta.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.effect.MobEffects;

import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.net.TvClientState;

/**
 * Light and visibility under water in Terra Vasta worlds, following real oceans (one block = one metre): clear water
 * lets you see a few dozen blocks, sunlight fades with depth (about a fifth of it left 100 m down, a hundredth at
 * 300 m) and below 1000 m, the midnight zone, it is pitch black. Used by the fog mixins of every Minecraft version.
 */
public final class Underwater {

    /** Water clarity: blocks of depth over which light falls to 1/e. */
    private static final float ATTENUATION = 60f;
    /** Depth where the last light is gone. */
    private static final float MIDNIGHT = 1000f;

    /**
     * Light left at the camera (1 at the surface, 0 pitch black), or -1 when the camera is not in water of a Terra
     * Vasta world (vanilla fog stays as it is).
     */
    public static float light(final boolean cameraInWater) {
        if (!cameraInWater)
            return -1f;
        final Minecraft mc = Minecraft.getInstance();
        if (mc.level == null)
            return -1f;
        final TerrainModel model = TvClientState.model(mc.level.dimension().location());
        if (model == null)
            return -1f;
        final double y = ClientMc.cameraPos().y;
        final float depth = (float) Math.max(0.0, model.settings.seaLevel() - y);
        float light = (float) Math.exp(-depth / ATTENUATION) * (1f - smooth(MIDNIGHT * 0.6f, MIDNIGHT, depth));
        // night vision and the conduit's power work like a diver's lamp
        if (mc.player != null && (mc.player.hasEffect(MobEffects.NIGHT_VISION) || mc.player.hasEffect(MobEffects.CONDUIT_POWER)))
            light = Math.max(light, 0.35f);
        return light;
    }

    /** Where the fog closes in completely (blocks) for this much light. */
    public static float fogEnd(final float light) {
        return 3f + 61f * (float) Math.sqrt(Math.max(0f, Math.max(light, lamp())));
    }

    /** Where the fog starts (blocks). */
    public static float fogStart(final float light) {
        return -6f * Math.max(light, lamp());
    }

    /**
     * Light from lamps at the camera (0 to 0.45): placed torches, lanterns, glowstone, or a light held in hand.
     * It opens the fog so lit things can be seen in the dark deep, while the water beyond stays black.
     */
    public static float lamp() {
        final Minecraft mc = Minecraft.getInstance();
        if (mc.level == null)
            return 0f;
        final net.minecraft.core.BlockPos p = net.minecraft.core.BlockPos.containing(ClientMc.cameraPos());
        final int l = Math.max(mc.level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, p), DynamicLights.levelAt(p));
        return 0.45f * l / 15f;
    }

    private static float smooth(final float e0, final float e1, final float x) {
        float t = (x - e0) / (e1 - e0);
        t = t < 0 ? 0 : (t > 1 ? 1 : t);
        return t * t * (3 - 2 * t);
    }

    private Underwater() {}
}
