package dev.soulvoid.terravasta.gametest;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Difficulty;
//#if MC < 12111
//$$import net.minecraft.world.level.GameRules;
//#endif
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;

import dev.soulvoid.terravasta.Config;
import dev.soulvoid.terravasta.client.FarTerrain;
import dev.soulvoid.terravasta.client.TvRenderer;
import dev.soulvoid.terravasta.core.terrain.Column;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.net.TvClientState;

/**
 * -Dterravasta.autotest=true: creates a Terra Vasta world, visits a few views, saves screenshots to
 * run-autotest/screenshots, checks the GPU terrain against the CPU model, and quits.
 */
public final class AutoTestClient {

    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ON = Boolean.getBoolean("terravasta.autotest");
    private static boolean created;
    private static int ticks;
    private static int scene = -1;
    private static int sceneTick;
    private static final List<Runnable> PENDING = new ArrayList<>();
    private static long frames, frameNanos, lastFrame;

    record Scene(String name, String setup, int[] where, float yaw, float pitch, double above, boolean spooky) {}

    private static final List<Scene> SCENES = new ArrayList<>();

    public static void onScreen(final net.minecraft.client.gui.screens.Screen screen) {
        if (!ON || created || !(screen instanceof TitleScreen
//#if MC >= 12000
            || screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen
//#endif
            ))
            return;
        created = true;
        final Minecraft mc = Minecraft.getInstance();
        mc.options.renderDistance().set(12);
//#if MC >= 260200
        if (!mc.gui.hud.isHidden())
            mc.gui.hud.toggle();
//#else
//$$        mc.options.hideGui = true;
//#endif
        mc.options.simulationDistance().set(5);
        final String name = "tv-" + System.currentTimeMillis();
        LOG.info("[TV auto] creating world {}", name);
//#if MC < 11903
//$$        // the world type is preselected by WorldGenSettingsComponentMixin; rules and game mode are set by command
//$$        mc.tell(() -> {
//$$            net.minecraft.client.gui.screens.worldselection.CreateWorldScreen.openFresh(mc, screen);
//$$            try {
//$$                final java.lang.reflect.Field c = net.minecraft.client.gui.screens.worldselection.CreateWorldScreen.class.getDeclaredField("worldGenSettingsComponent");
//$$                c.setAccessible(true);
//$$                final Object comp = c.get(mc.screen);
//$$                final java.lang.reflect.Field e = comp.getClass().getDeclaredField("seedEdit");
//$$                e.setAccessible(true);
//$$                ((net.minecraft.client.gui.components.EditBox) e.get(comp)).setValue("20261130");
//$$                final java.lang.reflect.Method m = net.minecraft.client.gui.screens.worldselection.CreateWorldScreen.class.getDeclaredMethod("createNewWorld");
//$$                m.setAccessible(true);
//$$                m.invoke(mc.screen);
//$$            } catch (final ReflectiveOperationException e) {
//$$                throw new IllegalStateException(e);
//$$            }
//$$        });
//#else
//#if MC >= 12111
        // game rules are set by command once the world runs
//#else
//#if MC >= 12102
//$$        final GameRules rules = new GameRules(net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS);
//#else
//$$        final GameRules rules = new GameRules();
//#endif
//$$        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
//$$        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
//$$        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
//#endif
        final ResourceKey<net.minecraft.world.level.levelgen.presets.WorldPreset> preset =
            ResourceKey.create(Registries.WORLD_PRESET, dev.soulvoid.terravasta.TerraVasta.id("terravasta",
                System.getenv().getOrDefault("TV_PRESET", "vast")));
        mc.createWorldOpenFlows().createFreshLevel(name,
//#if MC >= 260100
            new LevelSettings(name, GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true,
                WorldDataConfiguration.DEFAULT),
//#elseif MC >= 12111
//$$            new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
//$$                new net.minecraft.world.level.gamerules.GameRules(net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS), WorldDataConfiguration.DEFAULT),
//#else
//$$            new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
//#endif
            new WorldOptions(20261130L, true, false),
//#if MC >= 12003
            ra -> ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(preset).value().createWorldDimensions(),
            screen);
//#else
//$$            ra -> ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(preset).value().createWorldDimensions());
//#endif
//#endif
    }

    private static void cmd(final String c) {
        final MinecraftServer s = Minecraft.getInstance().getSingleplayerServer();
//#if MC >= 12111
        s.execute(() -> s.getCommands().performPrefixedCommand(
            s.createCommandSourceStack().withPermission(net.minecraft.server.permissions.LevelBasedPermissionSet.OWNER), c));
//#else
//$$        s.execute(() -> s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withPermission(4), c));
//#endif
    }

    public static void onFrame() {
        if (!ON || scene < 0)
            return;
        final long now = System.nanoTime();
        if (lastFrame != 0) {
            frames++;
            frameNanos += now - lastFrame;
        }
        lastFrame = now;
    }

    public static void onTick() {
        if (!ON)
            return;
        final Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null)
            return;
        if (!PENDING.isEmpty()) {
            final List<Runnable> r = new ArrayList<>(PENDING);
            PENDING.clear();
            r.forEach(Runnable::run);
        }
        ticks++;
        final TerrainModel m = TvClientState.model(mc.level.dimension().location());
        if (scene < 0) {
            if (ticks < 60)
                return;
            if (m == null) {
                LOG.error("[TV auto] client got no Terra Vasta world info");
                mc.stop();
                return;
            }
//#if MC >= 12111
            cmd("gamerule advance_time false");
            cmd("gamerule advance_weather false");
            cmd("gamerule spawn_mobs false");
//#endif
//#if MC < 11903
//$$            cmd("gamerule doDaylightCycle false");
//$$            cmd("gamerule doWeatherCycle false");
//$$            cmd("gamerule doMobSpawning false");
//$$            cmd("gamemode creative @a");
//$$            cmd("difficulty peaceful");
//#endif
            planScenes(m);
            final String only = System.getenv("TV_SCENES");
            if (only != null && !only.isEmpty())
                SCENES.removeIf(x -> java.util.Arrays.stream(only.split(",")).noneMatch(x.name()::startsWith));
            scene = 0;
            sceneTick = 0;
            startScene(SCENES.get(0));
            return;
        }
        if (scene >= SCENES.size())
            return;
        final Scene cur = SCENES.get(scene);
        if (sceneTick == 0 && Math.abs(mc.player.getX() - cur.where[0]) + Math.abs(mc.player.getZ() - cur.where[1]) > 64)
            return; // wait for the teleport to arrive
        if (sceneTick == 0) { frames = 0; frameNanos = 0; lastFrame = 0; }
        sceneTick++;
        final boolean fall = cur.name.startsWith("09") || cur.name.startsWith("10");
        if (fall && sceneTick <= 200)
            cmd(cur.name.startsWith("09") ? "execute as @p at @s run tp @s ~ ~-2 ~" : "execute as @p at @s run tp @s ~4 ~ ~");
        if (fall && sceneTick % 20 == 0)
            compiledCheck(cur.name + "@" + sceneTick);
        if (sceneTick == 370 && !fall) {
            // the player may have dropped while chunks loaded: put the camera back before the screenshot
            final TerrainModel tm = TvClientState.model(mc.level.dimension().location());
            final double y = Math.min(net.minecraft.client.Minecraft.getInstance().level.getMaxBuildHeight() - 20, Math.max(tm.column(cur.where[0], cur.where[1]).height, 63) + cur.above);
            cmd(String.format("tp @p %d %.1f %d %.1f %.1f", cur.where[0], y, cur.where[1], cur.yaw, cur.pitch));
            mc.player.getAbilities().flying = true;
        }
        if (sceneTick == 398) {
            final var f = dev.soulvoid.terravasta.weather.LocalWeather.field(mc.level);
            int covered = 0, raining = 0, n = 0;
            if (f != null)
                for (int dx = -2048; dx <= 2048; dx += 64)
                    for (int dz = -2048; dz <= 2048; dz += 64) {
                        final int x = (int) mc.player.getX() + dx, z = (int) mc.player.getZ() + dz;
                        if (f.cloud(x, z, mc.level.getGameTime(), dev.soulvoid.terravasta.weather.LocalWeather.globalRain(mc.level), dev.soulvoid.terravasta.weather.LocalWeather.globalThunder(mc.level)) > 0.04f) covered++;
                        if (f.rain(x, z, mc.level.getGameTime(), dev.soulvoid.terravasta.weather.LocalWeather.globalRain(mc.level), dev.soulvoid.terravasta.weather.LocalWeather.globalThunder(mc.level), Config.showers()) > 0.15f) raining++;
                        n++;
                    }
            LOG.info("[TV auto] weather: rainLevel {} field {} cloudsActive {} cloudsDrawn {} covered {}/{} raining {}/{} localRain {}",
                dev.soulvoid.terravasta.weather.LocalWeather.globalRain(mc.level), f != null, TvRenderer.INSTANCE.cloudsActive(), TvRenderer.INSTANCE.cloudsDrawn(), covered, n, raining, n,
                dev.soulvoid.terravasta.client.ClientWeather.rain(1f));
        }
        if (sceneTick == 400) {
            final Scene s = SCENES.get(scene);
            final double fps = frames == 0 ? 0 : frames / (frameNanos / 1e9);
            LOG.info("[TV auto] scene {}: {} fps over {} frames", s.name, String.format("%.1f", fps), frames);
            PENDING.add(() -> shot(s.name));
            if (scene == 0 || scene == 6)
                PENDING.add(() -> gpuCheck(m));
            final int px = mc.player.getBlockX(), pz = mc.player.getBlockZ();
            {
                // what the client has: solid blocks in the player's column and loaded client chunks
                int solid = 0, loaded = 0;
                for (int y = mc.level.getMinBuildHeight(); y < mc.level.getMaxBuildHeight(); y += 4)
                    if (!mc.level.getBlockState(new net.minecraft.core.BlockPos(px, y, pz)).isAir()) solid++;
                for (int dx = -4; dx <= 4; dx++)
                    for (int dz = -4; dz <= 4; dz++)
                        if (mc.level.getChunkSource().getChunk((px >> 4) + dx, (pz >> 4) + dz, false) != null) loaded++;
                LOG.info("[TV auto] client {}: {} solid samples in player column, {}/81 chunks loaded, onGround {} y {}",
                    s.name, solid, loaded, mc.player.onGround(), (int) mc.player.getY());
            }
            final var dim = mc.level.dimension();
            mc.getSingleplayerServer().execute(() -> oreCount(s.name, mc.getSingleplayerServer().getLevel(dim), px, pz));
            if (s.name.startsWith("11")) {
                final int py = mc.player.getBlockY();
                mc.getSingleplayerServer().execute(() -> deepCount(s.name, mc.getSingleplayerServer().getLevel(dim), px, py, pz));
            }
        }
        if (sceneTick == 430) {
            scene++;
            sceneTick = 0;
            if (scene >= SCENES.size()) {
                LOG.info("[TV auto] done");
                mc.stop();
                return;
            }
            startScene(SCENES.get(scene));
        }
    }

    private static void planScenes(final TerrainModel m) {
        // a big mountain, a coast and an ocean near the origin
        int[] peak = null, coast = null;
        float best = 0;
        for (int x = -30000; x <= 30000; x += 500)
            for (int z = -30000; z <= 30000; z += 500) {
                final Column c = m.column(x, z);
                if (c.elevation > best) { best = c.elevation; peak = new int[] {x, z}; }
                if (coast == null && c.elevation > 2 && c.elevation < 10 && Math.abs(x) + Math.abs(z) > 3000) coast = new int[] {x, z};
            }
        LOG.info("[TV auto] tallest peak within 30k: {} at {},{}", best, peak[0], peak[1]);
        SCENES.add(new Scene("01_mountain_morning", "time set 1500", new int[] {peak[0] - 2500, peak[1] - 2500}, -45f, 8f, 250, false));
        SCENES.add(new Scene("02_valley_godrays", "time set 23300", new int[] {peak[0] - 1200, peak[1]}, -90f, -4f, 40, false));
        SCENES.add(new Scene("03_coast_noon", "time set 6000", coast, 30f, 20f, 180, false));
        SCENES.add(new Scene("04_high_overview", "time set 4000", new int[] {peak[0], peak[1] + 6000}, 180f, 25f, 6000, false));
        SCENES.add(new Scene("05_storm_clouds", "weather thunder", new int[] {peak[0] + 3000, peak[1] + 3000}, 0f, -12f, 500, false));
        SCENES.add(new Scene("06_spooky", "weather clear", new int[] {peak[0] - 2500, peak[1] - 2500}, -45f, 8f, 250, true));
        // near the edge of the world (the border sits at +-8.38M): terrain, far terrain and GPU/CPU agreement still exact
        // the nearest structure the far terrain shows (villages first), seen from beyond vanilla's render distance
        final int[] st = findStructure(m);
        if (st != null)
            SCENES.add(new Scene("08_far_village", "time set 4500", new int[] {st[0] - 420, st[1]}, -90f, 9f, 70, false));
        final int far = dev.soulvoid.terravasta.TallWorlds.tall() ? 8_200_000 : 29_900_000;
        final net.minecraft.core.BlockPos probe = new net.minecraft.core.BlockPos(far, Minecraft.getInstance().level.getMaxBuildHeight() - 1, -far);
        LOG.info("[TV auto] packing {}: limit {}, {} -> {}", dev.soulvoid.terravasta.TallWorlds.tall() ? "tall" : "wide",
            dev.soulvoid.terravasta.TallWorlds.MAX_XZ, probe, net.minecraft.core.BlockPos.of(probe.asLong()));
        SCENES.add(new Scene("09_fall", "time set 6000", new int[] {peak[0] - 2500, peak[1] - 2500}, 0f, 30f, -120, false));
        SCENES.add(new Scene("10_flight", "time set 6000", new int[] {peak[0] - 6000, peak[1] - 2500}, -90f, 20f, 60, false));
        // a deep cavern layer far under a low coast (thousands of blocks down)
        {
            final float[] layers = new float[128];
            int[] deep = null;
            double deepY = 0, ground = 0;
            for (int x = -20000; x <= 20000 && deep == null; x += 700)
                for (int z = -20000; z <= 20000 && deep == null; z += 700) {
                    final float h = m.height(x, z);
                    if (h < 40 || h > 400)
                        continue;
                    final int c = m.cavernLayers(x, z, layers);
                    for (int i = 0; i < c; i++)
                        if (layers[2 * i] < h - 2500 && layers[2 * i + 1] > 60 && m.density(x, (int) layers[2 * i], z) < -2) {
                            deep = new int[] {x, z};
                            deepY = layers[2 * i];
                            ground = h;
                            break;
                        }
                }
            if (deep != null)
                SCENES.add(new Scene("11_deep", "time set 6000", deep, 0f, 10f, deepY - Math.max(ground, 63), false));
            else
                LOG.warn("[TV auto] no deep cavern found for 11_deep");
        }
        SCENES.add(new Scene("07_far_out", "time set 5000", new int[] {far, far}, 45f, 12f, 220, false));
    }

    private static int[] findStructure(final TerrainModel m) {
        final Minecraft mc = Minecraft.getInstance();
        final dev.soulvoid.terravasta.client.FarBiomes.Sampler sampler = dev.soulvoid.terravasta.client.FarBiomes.samplerFor(mc.level.dimension());
        final net.minecraft.server.MinecraftServer srv = mc.getSingleplayerServer();
        if (sampler == null || srv == null)
            return null;
        final dev.soulvoid.terravasta.client.FarStructures.Scanner sc =
            dev.soulvoid.terravasta.client.FarStructures.scanner(srv.getLevel(mc.level.dimension()), sampler, m);
        if (sc == null) {
            LOG.info("[TV auto] structures: no scanner on this version");
            return null;
        }
        final int[] count = {0};
        final int[] village = new int[3], any = new int[3];
        final long t = System.nanoTime();
        sc.scan(-12000, -12000, 12000, 12000, (x, z, hw, hh, wall, roof, shape) -> {
            count[0]++;
            if (any[2] == 0) { any[0] = x; any[1] = z; any[2] = 1; }
            if (village[2] == 0 && shape == dev.soulvoid.terravasta.client.FarStructures.TOWER && hh < 10) { village[0] = x; village[1] = z; village[2] = 1; }
            return true;
        });
        LOG.info("[TV auto] structures within 12k: {} buildings in {} ms, village at {}", count[0], (System.nanoTime() - t) / 1_000_000,
            village[2] == 1 ? village[0] + "," + village[1] : "none");
        return village[2] == 1 ? village : any[2] == 1 ? any : null;
    }

    private static void startScene(final Scene s) {
        final Minecraft mc = Minecraft.getInstance();
        final TerrainModel m = TvClientState.model(mc.level.dimension().location());
        final float h = Math.max(m.column(s.where[0], s.where[1]).height, 63);
        final double y = Math.min(net.minecraft.client.Minecraft.getInstance().level.getMaxBuildHeight() - 20, h + s.above);
        Config.SPOOKY.set(s.spooky);
        cmd(s.setup);
        cmd(String.format("tp @p %d %.1f %d %.1f %.1f", s.where[0], y, s.where[1], s.yaw, s.pitch));
        mc.player.getAbilities().flying = true;
        frames = 0;
        frameNanos = 0;
        lastFrame = 0;
        LOG.info("[TV auto] scene {} at {},{},{} (ground {})", s.name, s.where[0], (int) y, s.where[1], (int) h);
    }

    /** Render sections around the camera that vanilla has compiled, against the client chunks that exist. */
    private static void compiledCheck(final String name) {
        final Minecraft mc = Minecraft.getInstance();
        final net.minecraft.core.BlockPos c = mc.gameRenderer.getMainCamera().getBlockPosition();
        int compiled = 0, total = 0, chunks = 0, lit = 0, near = 0;
        for (int dx = -3; dx <= 3; dx++)
            for (int dz = -3; dz <= 3; dz++) {
                final int cx = (c.getX() >> 4) + dx, cz = (c.getZ() >> 4) + dz;
                if (mc.level.getChunkSource().getChunk(cx, cz, false) != null) chunks++;
                if (mc.level.getLightEngine().lightOnInSection(net.minecraft.core.SectionPos.of(cx, c.getY() >> 4, cz))) lit++;
                for (int dy = -3; dy <= 3; dy++) {
                    total++;
                    if (mc.levelRenderer.isSectionCompiled(c.offset(dx * 16, dy * 16, dz * 16))) {
                        compiled++;
                        if (Math.abs(dx) <= 1 && Math.abs(dy) <= 1 && Math.abs(dz) <= 1) near++;
                    }
                }
            }
        final net.minecraft.server.level.ServerLevel sl = mc.getSingleplayerServer().getLevel(mc.level.dimension());
        final int fc = compiled, fn = near, fch = chunks, fl = lit, ft = total;
        mc.getSingleplayerServer().execute(() -> {
            int server = 0;
            for (int dx = -3; dx <= 3; dx++)
                for (int dz = -3; dz <= 3; dz++)
                    if (sl.getChunkSource().getChunkNow((c.getX() >> 4) + dx, (c.getZ() >> 4) + dz) != null) server++;
            LOG.info("[TV auto] compiled {}: {}/{} sections around camera ({}/27 adjacent) at {},{},{}, {}/49 chunks, {}/49 lit, server {}/49 full",
                name, fc, ft, fn, c.getX(), c.getY(), c.getZ(), fch, fl, server);
        });
    }

    private static void shot(final String name) {
        final Minecraft mc = Minecraft.getInstance();
//#if MC >= 12106
        Screenshot.grab(mc.gameDirectory, name + ".png", dev.soulvoid.terravasta.client.ClientMc.mainTarget(), 1, c -> LOG.info("[TV auto] screenshot {}", name));
//#else
//$$        Screenshot.grab(mc.gameDirectory, name + ".png", dev.soulvoid.terravasta.client.ClientMc.mainTarget(), c -> LOG.info("[TV auto] screenshot {}", name));
//#endif
    }

    /** Ring 0 heights from the GPU against the CPU model at the same cells. */
    /** Ores in the 3x3 chunks under the player, down to 400 blocks below the surface (server copy). */
    /** What is around the player deep down: ores, stone variants, structures, and whether the cave is sealed from the sky. */
    private static void deepCount(final String name, final net.minecraft.server.level.ServerLevel lvl, final int px, final int py, final int pz) {
        final java.util.Map<String, Integer> blocks = new java.util.TreeMap<>();
        int air = 0, total = 0;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                final net.minecraft.world.level.chunk.LevelChunk c = lvl.getChunkSource().getChunkNow((px >> 4) + dx, (pz >> 4) + dz);
                if (c == null)
                    continue;
                for (int x = 0; x < 16; x++)
                    for (int z = 0; z < 16; z++)
                        for (int y = py - 160; y <= py + 160; y++) {
                            final net.minecraft.world.level.block.state.BlockState st = c.getBlockState(new net.minecraft.core.BlockPos(x, y, z));
                            total++;
                            if (st.isAir()) { air++; continue; }
                            final String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
                            if (!id.equals("stone") && !id.equals("deepslate"))
                                blocks.merge(id, 1, Integer::sum);
                        }
            }
        int solidAbove = 0;
        final int top = (int) dev.soulvoid.terravasta.worldgen.TerraWorlds.model(lvl).height(px, pz);
        for (int y = py; y < top; y++)
            if (!lvl.getBlockState(new net.minecraft.core.BlockPos(px, y, pz)).isAir()) solidAbove++;
        LOG.info("[TV auto] deep {} at y {} (surface {}): air {}/{}, sky light {}, solid above {}, blocks {}", name, py, top, air, total,
            lvl.getBrightness(net.minecraft.world.level.LightLayer.SKY, new net.minecraft.core.BlockPos(px, py, pz)), solidAbove, blocks);
    }

    private static void oreCount(final String name, final net.minecraft.server.level.ServerLevel lvl, final int px, final int pz) {
        final int cx = px >> 4, cz = pz >> 4;
        final java.util.Map<String, Integer> ores = new java.util.TreeMap<>();
        int stone = 0;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                final net.minecraft.world.level.chunk.LevelChunk c = lvl.getChunkSource().getChunkNow(cx + dx, cz + dz);
                if (c == null)
                    continue;
                for (int x = 0; x < 16; x++)
                    for (int z = 0; z < 16; z++) {
                        final int top = c.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, x, z);
                        for (int y = top; y > top - 400 && y > lvl.getMinBuildHeight(); y--) {
                            final net.minecraft.world.level.block.state.BlockState st = c.getBlockState(new net.minecraft.core.BlockPos(x, y, z));
                            final String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
                            if (id.endsWith("_ore"))
                                ores.merge(id, 1, Integer::sum);
                            else if (id.equals("stone") || id.equals("deepslate"))
                                stone++;
                        }
                    }
            }
        LOG.info("[TV auto] ores under {}: {} in {} stone", name, ores, stone);
        // deep terrain against the terrain model: caverns must be carved, solid rock must be solid
        final TerrainModel tm = dev.soulvoid.terravasta.worldgen.TerraWorlds.model(lvl);
        int expectAir = 0, gotAir = 0, wrongSolid = 0, wrongAir = 0;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                final net.minecraft.world.level.chunk.LevelChunk c = lvl.getChunkSource().getChunkNow(cx + dx, cz + dz);
                if (c == null || tm == null)
                    continue;
                for (int x = 0; x < 16; x += 3)
                    for (int z = 0; z < 16; z += 3) {
                        final int wx = ((cx + dx) << 4) + x, wz = ((cz + dz) << 4) + z;
                        final int top = (int) tm.height(wx, wz);
                        for (int y = top - 300; y > Math.max(lvl.getMinBuildHeight() + 60, top - 3000); y -= 7) {
                            final double d = tm.density(wx, y, wz);
                            if (Math.abs(d) < 0.5)
                                continue; // near the cavern wall: interpolation may differ
                            final boolean air = c.getBlockState(new net.minecraft.core.BlockPos(wx, y, wz)).isAir();
                            if (d < 0) { expectAir++; if (air) gotAir++; else wrongSolid++; }
                            else if (air) wrongAir++;
                        }
                    }
            }
        LOG.info("[TV auto] deep check {}: model air {} (carved {}, solid {}), unexpected air {}", name, expectAir, gotAir, wrongSolid, wrongAir);
    }

    private static void gpuCheck(final TerrainModel m) {
        final FarTerrain far = TvRenderer.INSTANCE.far();
        if (far.n < 0) {
            LOG.error("[TV auto] GPU check: far terrain never ran");
            return;
        }
        for (int L = 0; L < far.rings; L += 3) {
            final float[] gpu = far.readRing(L);
            double maxErr = 0, sumErr = 0;
            int n = 0, bad = 0;
            for (int v = 0; v < far.tex; v++)
                for (int u = 0; u < far.tex; u++) {
                    final int x = far.originX[L] + u * far.cell[L] + far.cell[L] / 2;
                    final int z = far.originZ[L] + v * far.cell[L] + far.cell[L] / 2;
                    final double err = Math.abs(gpu[v * far.tex + u] - m.column(x, z).height);
                    maxErr = Math.max(maxErr, err);
                    sumErr += err;
                    if (err > 2) bad++;
                    n++;
                }
            LOG.info("[TV auto] GPU check ring {} (cell {}): {} cells, mean |gpu-cpu| {} blocks, max {}, >2 blocks: {}",
                L, far.cell[L], n, String.format("%.4f", sumErr / n), String.format("%.3f", maxErr), bad);
        }
    }

    private AutoTestClient() {}
}
