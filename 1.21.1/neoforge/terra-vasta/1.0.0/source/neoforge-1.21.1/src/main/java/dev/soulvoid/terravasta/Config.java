package dev.soulvoid.terravasta;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class Config {

    public static final ModConfigSpec COMMON_SPEC;
    public static final ModConfigSpec CLIENT_SPEC;

    private static final ModConfigSpec.BooleanValue DELTA_STORAGE;
    private static final ModConfigSpec.IntValue MAX_DELTA_BLOCKS;
    private static final ModConfigSpec.BooleanValue LOCAL_WEATHER;
    private static final ModConfigSpec.BooleanValue SHOWERS;
    private static final ModConfigSpec.BooleanValue SHARE_SEED;

    // client
    public static final ModConfigSpec.BooleanValue LOD_ENABLED;
    public static final ModConfigSpec.IntValue LOD_DISTANCE;
    public static final ModConfigSpec.IntValue LOD_DETAIL;
    public static final ModConfigSpec.BooleanValue LOD_WITH_SHADERPACK;
    public static final ModConfigSpec.BooleanValue SHADERS;
    public static final ModConfigSpec.BooleanValue GODRAYS;
    public static final ModConfigSpec.BooleanValue SHADOWS;
    public static final ModConfigSpec.DoubleValue SHADOW_STRENGTH;
    public static final ModConfigSpec.BooleanValue CUSTOM_SKY;
    public static final ModConfigSpec.BooleanValue CLOUDS;
    public static final ModConfigSpec.IntValue CLOUD_HEIGHT;
    public static final ModConfigSpec.BooleanValue SPOOKY;
    public static final ModConfigSpec.DoubleValue SPOOKY_DARKNESS;
    public static final ModConfigSpec.BooleanValue PUSH_VANILLA_FOG;

    static {
        final ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("storage");
        DELTA_STORAGE = b.comment("Save Terra Vasta chunks as only the blocks that changed after generation. The rest is",
                "generated again from the seed when the chunk loads, so the world folder stays very small.",
                "Turning this off is safe: delta chunks you visit are then written back as normal full chunks.",
                "Do NOT remove Terra Vasta from a world with delta chunks: without it they load empty.")
            .define("deltaStorage", true);
        MAX_DELTA_BLOCKS = b.comment("A chunk with more changed blocks than this is saved in full instead (and stays full).")
            .defineInRange("maxDeltaBlocksPerChunk", 32768, 64, 1 << 20);
        b.pop();
        b.push("weather");
        LOCAL_WEATHER = b.comment("Rain falls only under rain clouds (local showers and storms that drift with the wind)",
                "instead of everywhere at once. Turned off automatically when PMWeather is installed.")
            .define("localWeather", true);
        SHOWERS = b.comment("Occasional local showers even while the global weather is clear.")
            .define("showersInClearWeather", true);
        b.pop();
        b.push("network");
        SHARE_SEED = b.comment("Send the terrain seed to clients so they can draw the far terrain (seed-based LOD) and the",
                "local clouds. Players with the seed can find ores/structures with external tools; turn off on servers",
                "where that matters (clients then only see vanilla render distance and no local clouds).")
            .define("shareSeedWithClients", true);
        b.pop();
        COMMON_SPEC = b.build();

        final ModConfigSpec.Builder c = new ModConfigSpec.Builder();
        c.push("farTerrain");
        LOD_ENABLED = c.comment("Draw the far terrain of Terra Vasta worlds from the seed, computed on the GPU.")
            .define("enabled", true);
        LOD_DISTANCE = c.comment("How far the far terrain reaches (blocks from you).")
            .defineInRange("distanceBlocks", 32768, 2048, 262144);
        LOD_DETAIL = c.comment("Cells per side of each detail ring (more = finer far terrain, more GPU work). 64..256.")
            .defineInRange("ringResolution", 128, 64, 256);
        LOD_WITH_SHADERPACK = c.comment("Keep drawing the far terrain while an Iris/Oculus shaderpack is active. Off by default",
                "because shaderpacks render their own pipeline; use Voxy for shaderpack-compatible LODs.")
            .define("drawWithShaderpack", false);
        PUSH_VANILLA_FOG = c.comment("Move vanilla's distance fog out to the far terrain (Terra Vasta's own haze replaces it).")
            .define("replaceVanillaFog", true);
        c.pop();
        c.push("shaders");
        SHADERS = c.comment("Built-in shader effects (sky, sun rays, terrain shadows, haze). They switch off by themselves",
                "while an Iris/Oculus shaderpack is in use, so your shaderpack takes over.")
            .define("enabled", true);
        CUSTOM_SKY = c.comment("Atmospheric sky (sunsets, horizon glow, stars).").define("sky", true);
        GODRAYS = c.comment("Sun rays (god rays) through clouds, trees and mountains.").define("godrays", true);
        SHADOWS = c.comment("Shadows: mountains shade valleys (from the terrain heightfield) and blocks cast short screen-space shadows.")
            .define("shadows", true);
        SHADOW_STRENGTH = c.defineInRange("shadowStrength", 0.45, 0.0, 1.0);
        SPOOKY = c.comment("Spooky mode: darker, colder, foggier shaders. Toggle in game with the Spooky Mode key.")
            .define("spookyMode", false);
        SPOOKY_DARKNESS = c.defineInRange("spookyDarkness", 0.55, 0.0, 0.95);
        c.pop();
        c.push("clouds");
        CLOUDS = c.comment("Terra Vasta's blocky volumetric clouds with local rain curtains. Off automatically when Simple Clouds,",
                "Project Atmosphere or PMWeather draw the clouds.").define("enabled", true);
        CLOUD_HEIGHT = c.comment("Cloud base height (Y).").defineInRange("cloudBaseY", 1100, 64, 2031);
        c.pop();
        CLIENT_SPEC = c.build();
    }

    public static boolean deltaStorage() { return get(DELTA_STORAGE, true); }
    public static int maxDeltaBlocks() { return get(MAX_DELTA_BLOCKS, 32768); }
    public static boolean localWeather() { return get(LOCAL_WEATHER, true); }
    public static boolean showers() { return get(SHOWERS, true); }
    public static boolean shareSeed() { return get(SHARE_SEED, true); }

    public static <T> T get(final ModConfigSpec.ConfigValue<T> v, final T fallback) {
        try {
            return v.get();
        } catch (final IllegalStateException notLoaded) {
            return fallback;
        }
    }

    private Config() {}
}
