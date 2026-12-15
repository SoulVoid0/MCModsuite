package dev.soulvoid.terravasta;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Loader-independent config: two plain {@code .properties} files in the config folder (the same on Fabric, Forge and
 * NeoForge, every Minecraft version). Missing keys get their defaults and the file is rewritten with comments.
 */
public final class Config {

    public abstract static class Value<T> {
        final String file, key;
        final String[] comment;
        final T def;
        volatile T value;

        Value(final String file, final String key, final T def, final String... comment) {
            this.file = file;
            this.key = key;
            this.def = def;
            this.value = def;
            this.comment = comment;
            (file == COMMON ? COMMON_VALUES : CLIENT_VALUES).add(this);
        }

        public T get() {
            return value;
        }

        public void set(final T v) {
            value = v;
        }

        public String key() {
            return key;
        }

        public String comment() {
            return String.join(" ", comment) + range();
        }

        public boolean client() {
            return file == CLIENT;
        }

        /** Sets the value from text (clamped to its range); false when the text is not a valid value. */
        public boolean setText(final String s) {
            try {
                value = parse(s.trim());
                return true;
            } catch (final RuntimeException e) {
                return false;
            }
        }

        abstract T parse(String s);

        String range() {
            return "";
        }
    }

    public static final class Bool extends Value<Boolean> {
        Bool(final String file, final String key, final boolean def, final String... comment) {
            super(file, key, def, comment);
        }

        @Override
        Boolean parse(final String s) {
            if (s.equalsIgnoreCase("true")) return true;
            if (s.equalsIgnoreCase("false")) return false;
            throw new IllegalArgumentException(s);
        }
    }

    public static final class Int extends Value<Integer> {
        final int min, max;

        Int(final String file, final String key, final int def, final int min, final int max, final String... comment) {
            super(file, key, def, comment);
            this.min = min;
            this.max = max;
        }

        @Override
        Integer parse(final String s) {
            return Math.max(min, Math.min(max, Integer.parseInt(s.trim())));
        }

        @Override
        String range() {
            return " (" + min + " to " + max + ")";
        }
    }

    public static final class Dbl extends Value<Double> {
        final double min, max;

        Dbl(final String file, final String key, final double def, final double min, final double max, final String... comment) {
            super(file, key, def, comment);
            this.min = min;
            this.max = max;
        }

        @Override
        Double parse(final String s) {
            return Math.max(min, Math.min(max, Double.parseDouble(s.trim())));
        }

        @Override
        String range() {
            return " (" + min + " to " + max + ")";
        }
    }

    private static final String COMMON = "terravasta-common.properties", CLIENT = "terravasta-client.properties";
    private static final List<Value<?>> COMMON_VALUES = new ArrayList<>(), CLIENT_VALUES = new ArrayList<>();
    private static Path dir;

    // ---- common (server side)
    private static final Bool DELTA_STORAGE = new Bool(COMMON, "storage.deltaStorage", true,
//#if MC >= 12102
        "Save Terra Vasta chunks as only the blocks that changed after generation. The rest is",
        "generated again from the seed when the chunk loads, so the world folder stays very small.",
        "Turning this off is safe: delta chunks you visit are then written back as normal full chunks.",
        "Do NOT remove Terra Vasta from a world with delta chunks: without it they load empty.");
//#else
//$$        "Do not save deep rock that nobody has touched: it is rebuilt from the seed when the chunk",
//$$        "loads, so the world folder stays small. Sections with any change are always saved.",
//$$        "Turning this off is safe: chunks are then saved with every section.",
//$$        "Do NOT remove Terra Vasta from a world saved this way: without it the deep rock loads empty.");
//#endif
    private static final Int MAX_DELTA_BLOCKS = new Int(COMMON, "storage.maxDeltaBlocksPerChunk", 32768, 64, 1 << 20,
        "A chunk with more changed blocks than this is saved in full instead (and stays full).");
    private static final Bool LOCAL_WEATHER = new Bool(COMMON, "weather.localWeather", true,
        "Rain falls only under rain clouds (local showers and storms that drift with the wind)",
        "instead of everywhere at once. Turned off automatically when PMWeather is installed.");
    private static final Bool SHOWERS = new Bool(COMMON, "weather.showersInClearWeather", true,
        "Occasional local showers even while the global weather is clear.");
    private static final Bool MASSIVE_CAVES = new Bool(COMMON, "worldgen.massiveCaves", true,
        "Huge caverns hundreds of blocks wide and tall deep under Terra Vasta terrain (affects newly generated chunks).");
    private static final Bool NETHER_MATCHES = new Bool(COMMON, "worldgen.netherBiomesMatchOverworld", true,
        "Nether biomes follow the overworld map at 1:8, so a portal leads to a matching place: hot dry land",
        "becomes basalt deltas, jungles and swamps crimson forest, forests warped forest, cold land soul sand",
        "valley, the rest nether wastes. Affects newly generated nether chunks.");
    private static final Bool RECORD_BUILDS = new Bool(COMMON, "farTerrain.recordBuilds", true,
        "Remember the blocks players place, so the far terrain shows what was built. Sent to players each time",
        "the world is saved and when they join (saved in <world>/terravasta/builds).");
    private static final Bool STEP_UP = new Bool(COMMON, "player.stepUpFullBlocks", true,
        "Players walk up full blocks without jumping (not while sneaking). Needs the mod on the server too.");
    private static final Bool SHARE_SEED = new Bool(COMMON, "network.shareSeedWithClients", true,
        "Send the terrain seed to clients so they can draw the far terrain (seed-based LOD) and the",
        "local clouds. Players with the seed can find ores/structures with external tools; turn off on servers",
        "where that matters (clients then only see vanilla render distance and no local clouds).");

    // ---- client
    public static final Bool DEFAULT_WORLD_TYPE = new Bool(CLIENT, "worldCreation.terraVastaByDefault", true,
        "Preselect Terra Vasta as the world type on the Create New World screen (one click on World Type goes to Default).");
    public static final Bool LOD_ENABLED = new Bool(CLIENT, "farTerrain.enabled", true,
        "Draw the far terrain of Terra Vasta worlds from the seed, computed on the GPU.");
    public static final Int LOD_DISTANCE = new Int(CLIENT, "farTerrain.distanceBlocks", 65536, 2048, 30000000,
        "How far the far terrain reaches (blocks from you). Up to 30000000 shows the whole world.");
    public static final Bool LOD_TREES = new Bool(CLIENT, "farTerrain.trees", true,
        "Trees and biome colours in the far terrain, read from the world's real biomes (singleplayer / LAN host).");
    public static final Bool LOD_STRUCTURES = new Bool(CLIENT, "farTerrain.structures", true,
        "Villages and other surface structures in the far terrain (singleplayer / LAN host).");
    public static final Bool DYNAMIC_LIGHTS = new Bool(CLIENT, "lighting.dynamicLights", true,
        "Light from torches, lanterns, lava buckets and other glowing items held or dropped, from burning and glowing mobs and from glow squids.");
    public static final Bool DEEP_GREY = new Bool(CLIENT, "lighting.deepSeaGrey", true,
        "Colours fade to grey in dark deep water (Terra Vasta worlds); where there is light, colour comes back.");
    public static final Bool DEEP_DARK = new Bool(CLIENT, "lighting.deepCaveDark", true,
        "Unlit caves get darker the deeper you go (Terra Vasta worlds): dim at y 0, pitch black near y -3000. Torches and other lights still light them.");
    public static final Bool AMBIENCE = new Bool(CLIENT, "sound.ambience", true,
        "Terra Vasta ambience in place of vanilla cave noises: drips and echoes in caves, far whale song at sea, cracking ice on frozen oceans, wind on mountain tops, night and day sounds on land.");
    public static final Bool LOD_BUILDS = new Bool(CLIENT,"farTerrain.builds", true,
        "What players have built, drawn in the far terrain block by block (updated when the world is saved).");
    public static final Int LOD_DETAIL = new Int(CLIENT, "farTerrain.ringResolution", 128, 64, 256,
        "Cells per side of each detail ring (more = finer far terrain, more GPU work).");
    public static final Bool LOD_WITH_SHADERPACK = new Bool(CLIENT, "farTerrain.drawWithShaderpack", false,
        "Keep drawing the far terrain while an Iris/Oculus shaderpack is active. Off by default",
        "because shaderpacks render their own pipeline; use Voxy for shaderpack-compatible LODs.");
    public static final Bool PUSH_VANILLA_FOG = new Bool(CLIENT, "farTerrain.replaceVanillaFog", true,
        "Move vanilla's distance fog out to the far terrain (Terra Vasta's own haze replaces it).");
    public static final Bool SHADERS = new Bool(CLIENT, "shaders.enabled", true,
        "Built-in shader effects (sky, sun rays, terrain shadows, haze). They switch off by themselves",
        "while an Iris/Oculus shaderpack is in use, so your shaderpack takes over.");
    public static final Bool CUSTOM_SKY = new Bool(CLIENT, "shaders.sky", true, "Atmospheric sky (sunsets, horizon glow, stars).");
    public static final Bool GODRAYS = new Bool(CLIENT, "shaders.godrays", true, "Sun rays (god rays) through clouds, trees and mountains.");
    public static final Bool SHADOWS = new Bool(CLIENT, "shaders.shadows", true,
        "Shadows: mountains shade valleys (from the terrain heightfield) and blocks cast short screen-space shadows.");
    public static final Dbl SHADOW_STRENGTH = new Dbl(CLIENT, "shaders.shadowStrength", 0.45, 0.0, 1.0, "How dark shadows are.");
    public static final Bool SPOOKY = new Bool(CLIENT, "shaders.spookyMode", false,
        "Spooky mode: darker, colder, foggier shaders. Toggle in game with the Toggle Spooky Mode key.");
    public static final Dbl SPOOKY_DARKNESS = new Dbl(CLIENT, "shaders.spookyDarkness", 0.55, 0.0, 0.95, "How dark spooky mode gets.");
    public static final Bool CLOUDS = new Bool(CLIENT, "clouds.enabled", true,
        "Terra Vasta's blocky volumetric clouds with local rain curtains. Off automatically when Simple Clouds,",
        "Project Atmosphere or PMWeather draw the clouds.");
    public static final Int CLOUD_HEIGHT = new Int(CLIENT, "clouds.cloudBaseY", 1100, 64, 30000, "Cloud base height (Y).");

    public static boolean deltaStorage() { return DELTA_STORAGE.get(); }
    public static boolean netherMatchesOverworld() { return NETHER_MATCHES.get(); }
    public static boolean recordBuilds() { return RECORD_BUILDS.get(); }
    public static int maxDeltaBlocks() { return MAX_DELTA_BLOCKS.get(); }
    public static boolean localWeather() { return LOCAL_WEATHER.get(); }
    public static boolean showers() { return SHOWERS.get(); }
    public static boolean shareSeed() { return SHARE_SEED.get(); }
    public static boolean stepUp() { return STEP_UP.get(); }

    public static <T> T get(final Value<T> v, final T fallback) {
        final T t = v.get();
        return t == null ? fallback : t;
    }

    /** Reads both files (writing them with defaults and comments when missing or incomplete). */
    public static synchronized void load(final Path configDir) {
        dir = configDir;
        load(COMMON, COMMON_VALUES);
        load(CLIENT, CLIENT_VALUES);
        apply();
    }

    /** Pushes options read by code outside this class. */
    private static void apply() {
        dev.soulvoid.terravasta.core.terrain.TerrainModel.massiveCaves = MASSIVE_CAVES.get();
    }

    /** Every option, common ones first (for the config screen). */
    public static List<Value<?>> all() {
        final List<Value<?>> l = new ArrayList<>(COMMON_VALUES);
        l.addAll(CLIENT_VALUES);
        return l;
    }

    public static synchronized void saveAll() {
        if (dir != null) {
            save(COMMON, COMMON_VALUES);
            save(CLIENT, CLIENT_VALUES);
        }
        apply();
    }

    public static synchronized void saveClient() {
        if (dir != null)
            save(CLIENT, CLIENT_VALUES);
    }

    private static void load(final String name, final List<Value<?>> values) {
        final Path f = dir.resolve(name);
        final Properties p = new Properties();
        boolean complete = Files.isRegularFile(f);
        if (complete) {
            try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
                p.load(r);
            } catch (final IOException | IllegalArgumentException e) {
                TerraVasta.LOGGER.warn("[Terra Vasta] could not read {}: {}", f, e.toString());
            }
        }
        for (final Value<?> v : values)
            complete &= read(v, p.getProperty(v.key));
        if (!complete)
            save(name, values);
    }

    private static <T> boolean read(final Value<T> v, final String s) {
        if (s == null)
            return false;
        try {
            v.value = v.parse(s.trim());
            return true;
        } catch (final RuntimeException e) {
            TerraVasta.LOGGER.warn("[Terra Vasta] bad config value {}={}, using {}", v.key, s, v.def);
            v.value = v.def;
            return false;
        }
    }

    private static void save(final String name, final List<Value<?>> values) {
        try {
            Files.createDirectories(dir);
            try (Writer w = Files.newBufferedWriter(dir.resolve(name), StandardCharsets.UTF_8)) {
                w.write("# Terra Vasta " + (name == COMMON ? "server/world" : "client") + " settings\n");
                for (final Value<?> v : values) {
                    w.write("\n");
                    for (final String c : v.comment)
                        w.write("# " + c + "\n");
                    w.write("# default: " + v.def + v.range() + "\n");
                    w.write(v.key + "=" + v.value + "\n");
                }
            }
        } catch (final IOException e) {
            TerraVasta.LOGGER.warn("[Terra Vasta] could not write {}: {}", name, e.toString());
        }
    }

    private Config() {}
}
