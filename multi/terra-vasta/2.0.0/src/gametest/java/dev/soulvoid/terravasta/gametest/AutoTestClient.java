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

import net.minecraft.world.level.GameRules;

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
    private static long frames, frameNanos, lastFrame, worstFrame, spikes;

    private static int[] bopTarget;
    private static boolean buildsReopened;
    private static volatile int buildStep;

    record Scene(String name, String setup, int[] where, float yaw, float pitch, double above, boolean spooky) {}

    private static final List<Scene> SCENES = new ArrayList<>();

    /** Which chunks the server holds: how many wait to be saved and dropped, and how far they are from the player. */
    private static void heldChunks(final net.minecraft.server.level.ServerLevel level, final int px, final int pz) {
        try {
            final var map = level.getChunkSource().chunkMap;
            final java.util.function.Function<String, Object> get = name -> {
                try {
                    final var f = net.minecraft.server.level.ChunkMap.class.getDeclaredField(name);
                    f.setAccessible(true);
                    return f.get(map);
                } catch (final ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
            };
            final int[] far = new int[8];
            for (final var h : ((it.unimi.dsi.fastutil.longs.Long2ObjectMap<net.minecraft.server.level.ChunkHolder>) get.apply("visibleChunkMap")).values())
                far[Math.min(7, Math.max(Math.abs(h.getPos().x - px), Math.abs(h.getPos().z - pz)) / 6)]++;
            LOG.info("[TV auto] held: visible {}, updating {}, being dropped {}, to drop {}, waiting to be saved {}; by distance / 6 chunks {}; tick {} ms, used {} MB",
                ((java.util.Map<?, ?>) get.apply("visibleChunkMap")).size(), ((java.util.Map<?, ?>) get.apply("updatingChunkMap")).size(),
                ((java.util.Map<?, ?>) get.apply("pendingUnloads")).size(), ((java.util.Collection<?>) get.apply("toDrop")).size(),
                ((java.util.Collection<?>) get.apply("unloadQueue")).size(), java.util.Arrays.toString(far),
                level.getServer().getAverageTickTimeNanos() / 1_000_000, (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) >> 20);
            // what a chunk's blocks take up: sections by bits per block, and how many kinds of block those really need
            final var data = net.minecraft.world.level.chunk.PalettedContainer.class.getDeclaredField("data");
            data.setAccessible(true);
            final java.util.Map<String, int[]> bits = new java.util.TreeMap<>();
            long bytes = 0, chunks = 0;
            int nth = 0;
            for (final var h : ((it.unimi.dsi.fastutil.longs.Long2ObjectMap<net.minecraft.server.level.ChunkHolder>) get.apply("visibleChunkMap")).values()) {
                final var c = h.getLatestChunk();
                if (c == null || nth++ % 40 != 0)
                    continue;
                chunks++;
                for (int i = 0; i < c.getSectionsCount(); i++) {
                    final var states = c.getSection(i).getStates();
                    final Object d = data.get(states);
                    final var storage = (net.minecraft.util.BitStorage) d.getClass().getDeclaredMethod("storage").invoke(d);
                    if (storage.getBits() == 0)
                        continue;
                    final java.util.Set<Object> kinds = new java.util.HashSet<>();
                    states.getAll(kinds::add);
                    final int k = kinds.size() <= 1 ? 0 : Math.max(4, 32 - Integer.numberOfLeadingZeros(kinds.size() - 1));
                    final int y = c.getSectionYFromSectionIndex(i);
                    bits.computeIfAbsent(storage.getBits() + " bits, needs " + k + (y < -4 ? " deep" : y < 20 ? " mid" : " high"), q -> new int[1])[0]++;
                    bytes += storage.getRaw().length * 8L;
                }
            }
            final double each = Math.max(1, chunks);
            LOG.info("[TV auto] held: {} KB of blocks a chunk, sections a chunk: {}", bytes / 1024 / Math.max(1, chunks), bits.entrySet().stream()
                .map(e -> e.getKey() + " " + String.format("%.1f", e.getValue()[0] / each)).toList());
        } catch (final ReflectiveOperationException | RuntimeException e) {
            LOG.warn("[TV auto] held: {}", e.toString());
        }
    }

    private static boolean clicked;

    private static final int STAY = System.getenv("TV_STAY") == null ? 0 : Integer.parseInt(System.getenv("TV_STAY"));
    private static int stayed;

    /** TV_SCREEN=1: makes the world as a player does, with the Create World screen as it opens and its button. */
    private static void throughScreen(final net.minecraft.client.gui.screens.worldselection.CreateWorldScreen screen) {
        clicked = true;
        Minecraft.getInstance().tell(() -> {
            try {
                final var ui = screen.getUiState();
                ui.setAllowCommands(true);
                if (System.getenv("TV_SEED") != null)
                    ui.setSeed(System.getenv("TV_SEED"));
                LOG.info("[TV auto] Create World pressed: type {}, seed '{}', folder {}", ui.getWorldType().describePreset().getString(), ui.getSeed(), ui.getTargetFolder());
                final var m = screen.getClass().getDeclaredMethod("onCreate");
                m.setAccessible(true);
                m.invoke(screen);
            } catch (final ReflectiveOperationException e) {
                LOG.error("[TV auto] Create World failed", e);
            }
        });
    }

    public static void onScreen(final net.minecraft.client.gui.screens.Screen screen) {
        if (ON && created && !clicked && System.getenv("TV_SCREEN") != null && screen instanceof net.minecraft.client.gui.screens.worldselection.CreateWorldScreen s)
            throughScreen(s);
        else if (ON && clicked && !(screen instanceof net.minecraft.client.gui.screens.PauseScreen)) {
            LOG.info("[TV auto] screen {}: {}", screen.getClass().getSimpleName(), screen.getTitle().getString());
            if (screen instanceof net.minecraft.client.gui.screens.ConfirmScreen)
                Minecraft.getInstance().tell(() -> {
                    LOG.info("[TV auto] asked: {}", screen.getNarrationMessage().getString());
                    for (final var b : screen.children())
                        if (b instanceof net.minecraft.client.gui.components.Button yes) {
                            LOG.info("[TV auto] pressing {}", yes.getMessage().getString());
                            yes.onPress();
                            return;
                        }
                });
        }
        if (!ON || created || !(screen instanceof TitleScreen

            || screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen

            ))
            return;
        created = true;
        final Minecraft mc = Minecraft.getInstance();
        mc.options.renderDistance().set(12);
        mc.options.enableVsync().set(false); // a window in the background is held to 30 frames a second with it
        mc.options.framerateLimit().set(260);




        mc.options.hideGui = true;

        mc.options.simulationDistance().set(5);
        if (System.getenv("TV_SCREEN") != null) {
            mc.tell(() -> net.minecraft.client.gui.screens.worldselection.CreateWorldScreen.openFresh(mc, screen));
            return;
        }
        final String existing = System.getenv("TV_WORLD");
        if (existing != null) {
            // an existing save (to test loading worlds saved by older versions)
            LOG.info("[TV auto] opening world {}", existing);
            try {
                net.minecraft.client.gui.screens.worldselection.WorldOpenFlows.class.getMethod("openWorld", String.class, Runnable.class)
                    .invoke(mc.createWorldOpenFlows(), existing, (Runnable) () -> LOG.error("[TV auto] could not open world {}", existing));
            } catch (final ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
            return;
        }
        final String name = "tv-" + System.currentTimeMillis();
        LOG.info("[TV auto] creating world {}", name);

























        final GameRules rules = new GameRules();

        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);

        final ResourceKey<net.minecraft.world.level.levelgen.presets.WorldPreset> preset =
            ResourceKey.create(Registries.WORLD_PRESET, dev.soulvoid.terravasta.TerraVasta.id("terravasta",
                System.getenv().getOrDefault("TV_PRESET", "vast")));
        mc.createWorldOpenFlows().createFreshLevel(name,







            new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),

            new WorldOptions(20261130L, true, false),

            ra -> ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(preset).value().createWorldDimensions(),
            screen);




    }

    static void cmd(final String c) {
        final MinecraftServer s = Minecraft.getInstance().getSingleplayerServer();




        s.execute(() -> s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withPermission(4), c));

    }

    public static void onFrame() {
        if (!ON || scene < 0)
            return;
        final long now = System.nanoTime();
        if (lastFrame != 0) {
            frames++;
            frameNanos += now - lastFrame;
            worstFrame = Math.max(worstFrame, now - lastFrame);
            if (now - lastFrame > 50_000_000L) spikes++;
        }
        lastFrame = now;
    }

    private static net.minecraft.client.gui.screens.Screen screen(final Minecraft mc) {



        return mc.screen;

    }

    private static net.minecraft.world.item.Item redWool() {



        return net.minecraft.world.item.Items.RED_WOOL;

    }

    private static void clearScreen(final Minecraft mc) {



        mc.setScreen(null);

    }

    private static boolean audited, probing;
    private static int loadingTicks;

    public static void onTick() {
        if (!ON)
            return;
        if (!probing && System.getenv("TV_VOXY_PROBE") != null) {
            // Voxy counts what it draws and what it leaves out, level by level (its shaders are built with that or without)
            probing = true;
            try {
                Class.forName("me.cortex.voxy.client.RenderStatistics").getField("enabled").setBoolean(null, true);
            } catch (final ReflectiveOperationException e) {
                LOG.warn("[TV auto] no Voxy to count for: {}", e.toString());
            }
        }
        if (!audited && System.getenv("TV_MIXIN_AUDIT") != null) {
            // apply every mixin now (Mixin loads each target class), so a broken target shows on the first tick
            audited = true;
            try {
                org.spongepowered.asm.mixin.MixinEnvironment.getCurrentEnvironment().audit();
                LOG.info("[TV auto] mixin audit: all mixins applied");
            } catch (final Throwable t) {
                LOG.error("[TV auto] mixin audit failed", t);
            }
            Minecraft.getInstance().stop();
            return;
        }
        final Minecraft mc = Minecraft.getInstance();
        if (screen(mc) instanceof net.minecraft.client.gui.screens.LevelLoadingScreen && ++loadingTicks % 100 == 30)
            shot("loading_" + loadingTicks);
        if (mc.level == null && screen(mc) != null && System.getenv("TV_WORLD") != null)
            confirmOpen(screen(mc)); // an old save: accept the "are you sure / back up first" questions
        if (mc.player == null || mc.level == null)
            return;
        if (!PENDING.isEmpty()) {
            final List<Runnable> r = new ArrayList<>(PENDING);
            PENDING.clear();
            r.forEach(Runnable::run);
        }
        ticks++;
        final TerrainModel m = TvClientState.model(mc.level.dimension().location());
        if (System.getenv("TV_GEO") != null) {
            GeoCheck.tick(ticks, m);
            return;
        }
        if (System.getenv("TV_PAINT") != null) {
            PaintCheck.tick(ticks);
            return;
        }
        if (System.getenv("TV_PLAIN") != null) { // no searches or scenes: look round the start as a player would, then tell the memory in use
            if (ticks % 100 == 0)
                cmd("execute as @p at @s run tp @s ~48 ~ ~");
            if (ticks % 400 == 0) {
                System.gc();
                final Runtime r = Runtime.getRuntime();
                LOG.info("[TV auto] plain {} s: {} MB live of {} MB, {} fps", ticks / 20, (r.totalMemory() - r.freeMemory()) >> 20, r.maxMemory() >> 20, mc.getFps());
            }
            if (ticks >= 1600) {
                LOG.info("[TV auto] done");
                mc.stop();
            }
            return;
        }
        if (scene < 0) {
            if (ticks < 60)
                return;
            if (m == null) {
                LOG.error("[TV auto] client got no Terra Vasta world info");
                mc.stop();
                return;
            }












            startWatchdog();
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
        // TV_QUIT_AT=n: quit n ticks into the first scene, while its chunks are still generating (shutdown check)
        final String quitAt = System.getenv("TV_QUIT_AT");
        if (quitAt != null && sceneTick >= Integer.parseInt(quitAt)) {
            LOG.info("[TV auto] quitting mid-generation at scene {} tick {}", cur.name, sceneTick);
            scene = SCENES.size();
            mc.stop();
            return;
        }
        if (ticks % 200 == 0 && mc.getSingleplayerServer() != null) {
            final int px = mc.player.chunkPosition().x, pz = mc.player.chunkPosition().z;
            final var held = mc.getSingleplayerServer();
            held.execute(() -> heldChunks(held.overworld(), px, pz));
        }
        // TV_SERIES=ticks: a picture that often while a scene stands, to see how the land fills in
        if (System.getenv("TV_SERIES") != null && sceneTick > 0 && sceneTick % Integer.parseInt(System.getenv("TV_SERIES")) == 0)
            shot(cur.name + "_t" + sceneTick);
        if (ticks % 100 == 0)
            LOG.info("[TV auto] progress: scene {} tick {} player {} {} {} screen {}", cur.name, sceneTick,
                (int) mc.player.getX(), (int) mc.player.getY(), (int) mc.player.getZ(), screen(mc));
        if (screen(mc) instanceof net.minecraft.client.gui.screens.PauseScreen)
            clearScreen(mc); // focus loss can pause the game, and a paused singleplayer server sends nothing
        if (sceneTick == 0 && Math.abs(mc.player.getX() - cur.where[0]) + Math.abs(mc.player.getZ() - cur.where[1]) > 64)
            return; // wait for the teleport to arrive
        if (sceneTick == 0) { TvRenderer.INSTANCE.times(); TvRenderer.INSTANCE.far().instances(); frames = 0; frameNanos = 0; lastFrame = 0; worstFrame = 0; spikes = 0; }
        sceneTick++;
        if (cur.name.startsWith("14")) {
            // fly fast over new land for 15 s, jump 1100 up and back, then watch whether everything arrives
            if (sceneTick <= 300) cmd("execute as @p at @s run tp @s ~4 ~ ~");
            if (sceneTick == 300) chunkCheck(cur.name + "-stop");
            if (sceneTick == 320) cmd("execute as @p at @s run tp @s ~ ~1100 ~");
            if (sceneTick == 420) cmd("execute as @p at @s run tp @s ~ ~-1100 ~");
            if (sceneTick == 520 || sceneTick == 820 || sceneTick == 1220) chunkCheck(cur.name + "@" + sceneTick);
            if (sceneTick == 1220) PENDING.add(() -> shot(cur.name));
            if (sceneTick == 1225) {
                System.gc();
                final Runtime rt = Runtime.getRuntime();
                LOG.info("[TV auto] memory after {}: {} MB in use (heap {} MB)", cur.name, (rt.totalMemory() - rt.freeMemory()) >> 20, rt.totalMemory() >> 20);
            }
            if (sceneTick == 1240) {
                scene++;
                sceneTick = 0;
                if (scene >= SCENES.size()) { LOG.info("[TV auto] done"); mc.stop(); return; }
                startScene(SCENES.get(scene));
            }
            return;
        }
        if (cur.name.startsWith("17")) {
            // deep cavern with spawning on: monsters must show up around the player thousands of blocks down
            final var server = mc.getSingleplayerServer();
            final var dim = mc.level.dimension();
            if (sceneTick == 20) {
                cmd("difficulty normal");
                cmd("gamerule doMobSpawning true");
                cmd("gamerule spawn_mobs true");
            }
            if (sceneTick == 220 || sceneTick == 820) {
                final int t = sceneTick;
                final net.minecraft.world.phys.Vec3 at = mc.player.position();
                server.execute(() -> {
                    final var lvl = server.getLevel(dim);
                    final var box = new net.minecraft.world.phys.AABB(at, at).inflate(128);
                    final var mobs = lvl.getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class, box);
                    int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
                    final java.util.Map<String, Integer> kinds = new java.util.TreeMap<>();
                    for (final var e : mobs) {
                        lo = Math.min(lo, e.getBlockY());
                        hi = Math.max(hi, e.getBlockY());
                        kinds.merge(e.getType().getDescriptionId(), 1, Integer::sum);
                    }
                    final var biome = lvl.getBiome(net.minecraft.core.BlockPos.containing(at)).unwrapKey().map(Object::toString).orElse("?");
                    LOG.info("[TV auto] deep spawn @{}: player y {}, biome {}, {} monsters within 128 (y {}..{}) {}",
                        t, (int) at.y, biome, mobs.size(), mobs.isEmpty() ? 0 : lo, mobs.isEmpty() ? 0 : hi, kinds);
                });
            }
            if (sceneTick == 830) {
                cmd("gamerule doMobSpawning false");
                cmd("gamerule spawn_mobs false");
                cmd("kill @e[type=!player]");
                cmd("difficulty peaceful");
            }
            if (sceneTick == 840) {
                scene++;
                sceneTick = 0;
                if (scene >= SCENES.size()) { LOG.info("[TV auto] done"); mc.stop(); return; }
                startScene(SCENES.get(scene));
            }
            return;
        }
        if (cur.name.startsWith("18")) {
            // go to the nether under this overworld spot: its biomes must be the overworld's map at 1:8
            final var server = mc.getSingleplayerServer();
            final int nx = cur.where[0] / 8, nz = cur.where[1] / 8;
            if (sceneTick == 20)
                cmd("execute in minecraft:the_nether run tp @p " + nx + " 100 " + nz + " -90 20");
            if (sceneTick == 400) {
                PENDING.add(() -> shot(cur.name));
                server.execute(() -> {
                    final var nether = server.getLevel(net.minecraft.world.level.Level.NETHER);
                    final var link = ((dev.soulvoid.terravasta.worldgen.NetherBiomes.Linked) nether.getChunkSource().getGenerator().getBiomeSource()).terravasta$linked();
                    if (link == null) {
                        LOG.warn("[TV auto] nether: not linked to the overworld");
                        return;
                    }
                    int checked = 0, same = 0;
                    final java.util.Map<String, Integer> counts = new java.util.TreeMap<>();
                    final StringBuilder samples = new StringBuilder();
                    for (int dx = -160; dx <= 160; dx += 16)
                        for (int dz = -160; dz <= 160; dz += 16) {
                            final int bx = nx + dx, bz = nz + dz;
                            final var c = nether.getChunkSource().getChunkNow(bx >> 4, bz >> 4);
                            if (c == null)
                                continue;
                            final var inChunk = c.getNoiseBiome(bx >> 2, 64 >> 2, bz >> 2);
                            final var want = link.biome(bx >> 2, bz >> 2);
                            checked++;
                            if (inChunk.equals(want))
                                same++;
                            final String n = inChunk.unwrapKey().map(k -> k.location().getPath()).orElse("?");
                            counts.merge(n, 1, Integer::sum);
                            if (samples.length() < 900 && (dx % 80 == 0) && (dz % 80 == 0))
                                samples.append(' ').append(link.overworldFor(bx >> 2, bz >> 2).unwrapKey().map(k -> k.location().getPath()).orElse("?"))
                                    .append("->").append(n);
                        }
                    LOG.info("[TV auto] nether: {} loaded spots checked, {} match the overworld map; biomes {}; samples{}", checked, same, counts, samples);
                });
            }
            if (sceneTick == 420)
                cmd("execute in minecraft:overworld run tp @p " + cur.where[0] + " 300 " + cur.where[1]);
            if (sceneTick == 520) {
                scene++;
                sceneTick = 0;
                if (scene >= SCENES.size()) { LOG.info("[TV auto] done"); mc.stop(); return; }
                startScene(SCENES.get(scene));
            }
            return;
        }
        if (cur.name.startsWith("19")) {
            // Create: a rope pulley and an elevator pulley must reach the bottom of the world
            final var server = mc.getSingleplayerServer();
            final var dim = mc.level.dimension();
            if (sceneTick == 40) {
                final net.minecraft.core.BlockPos at = mc.player.blockPosition().above(20);
                server.execute(() -> {
                    final var lvl = server.getLevel(dim);
                    try {
                        for (final String id : new String[] {"create:rope_pulley", "create:elevator_pulley"}) {
                            final var block = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(ResourceLocation.tryParse(id)).orElse(null);
                            if (block == null) {
                                LOG.info("[TV auto] create: {} not found (Create not installed?)", id);
                                continue;
                            }
                            final net.minecraft.core.BlockPos p = id.contains("elevator") ? at.east(3) : at;
                            lvl.setBlock(p, block.defaultBlockState(), 3);
                            final var be = lvl.getBlockEntity(p);
                            java.lang.reflect.Method range = null;
                            for (Class<?> k = be.getClass(); k != null && range == null; k = k.getSuperclass())
                                for (final var mm : k.getDeclaredMethods())
                                    if (mm.getName().equals("getExtensionRange") && mm.getParameterCount() == 0)
                                        range = mm;
                            range.setAccessible(true);
                            LOG.info("[TV auto] create: {} at y {} reaches {} blocks down (world bottom {} blocks below)",
                                id, p.getY(), range.invoke(be), p.getY() - 1 - lvl.getMinBuildHeight());
                        }
                        final Object kinetics = Class.forName("com.simibubi.create.infrastructure.config.AllConfigs").getMethod("server").invoke(null);
                        final Object k = kinetics.getClass().getField("kinetics").get(kinetics);
                        final Object rope = k.getClass().getField("maxRopeLength").get(k);
                        LOG.info("[TV auto] create: maxRopeLength now {}", rope.getClass().getMethod("get").invoke(rope));
                    } catch (final ReflectiveOperationException | RuntimeException e) {
                        LOG.error("[TV auto] create: check failed", e);
                    }
                });
            }
            if (sceneTick == 80) {
                scene++;
                sceneTick = 0;
                if (scene >= SCENES.size()) { LOG.info("[TV auto] done"); mc.stop(); return; }
                startScene(SCENES.get(scene));
            }
            return;
        }
        if (cur.name.startsWith("20")) {
            // Biomes O' Plenty: its biomes must show up on the Terra Vasta map, with their own ground blocks
            final var server = mc.getSingleplayerServer();
            final int px = cur.where[0], pz = cur.where[1];
            if (sceneTick == 20)
                server.execute(() -> {
                    final var ow = server.overworld();
                    final var gen = ow.getChunkSource().getGenerator();



                    final var sampler = ow.getChunkSource().randomState().sampler();

                    final TerrainModel tm = dev.soulvoid.terravasta.worldgen.TerraWorlds.model(ow);
                    final java.util.Map<String, Integer> ns = new java.util.TreeMap<>(), bop = new java.util.TreeMap<>();
                    int[] best = null;
                    long bestD = Long.MAX_VALUE;
                    for (int gx = -40; gx < 40; gx++)
                        for (int gz = -40; gz < 40; gz++) {
                            final int x = px + gx * 384, z = pz + gz * 384;
                            final float h = tm.height(x, z);
                            final int y = (int) Math.max(h, tm.settings.seaLevel() - 1);



                            final var b = gen.getBiomeSource().getNoiseBiome(x >> 2, y >> 2, z >> 2, sampler);

                            final var key = b.unwrapKey().map(k -> k.location()).orElse(null);
                            if (key == null) continue;
                            ns.merge(key.getNamespace(), 1, Integer::sum);
                            if (key.getNamespace().equals("biomesoplenty")) {
                                bop.merge(key.getPath(), 1, Integer::sum);
                                final long d = (long) gx * gx + (long) gz * gz + (key.getPath().equals("volcanic_plains") ? 0 : 1_000_000L);
                                if (h > tm.settings.seaLevel() + 4 && d < bestD) { bestD = d; best = new int[] {x, z, (int) h}; }
                            }
                        }
                    LOG.info("[TV auto] bop: surface biomes by mod {} ; BOP biomes {}", ns, bop);
                    bopTarget = best;
                });
            if (sceneTick == 40) {
                if (bopTarget == null) {
                    LOG.warn("[TV auto] bop: no Biomes O' Plenty land biome found");
                    sceneTick = 1000;
                } else
                    cmd("tp @p " + bopTarget[0] + " " + (bopTarget[2] + 30) + " " + bopTarget[1] + " -90 35");
            }
            if (sceneTick == 400 && bopTarget != null) {
                PENDING.add(() -> shot(cur.name));
                final var dim = mc.level.dimension();
                server.execute(() -> {
                    final var lvl = server.getLevel(dim);
                    final java.util.Map<String, Integer> tops = new java.util.TreeMap<>();
                    int cols = 0;
                    for (int dx = -48; dx <= 48; dx += 2)
                        for (int dz = -48; dz <= 48; dz += 2) {
                            final int x = bopTarget[0] + dx, z = bopTarget[1] + dz;
                            final var c = lvl.getChunkSource().getChunkNow(x >> 4, z >> 4);
                            if (c == null) continue;
                            final int y = c.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG, x & 15, z & 15);
                            final var s = c.getBlockState(new net.minecraft.core.BlockPos(x, y, z));
                            cols++;
                            tops.merge(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString(), 1, Integer::sum);
                        }
                    final var biome = lvl.getBiome(new net.minecraft.core.BlockPos(bopTarget[0], bopTarget[2], bopTarget[1])).unwrapKey().map(k -> k.location().toString()).orElse("?");
                    LOG.info("[TV auto] bop: at {},{} biome {}; ground blocks in {} loaded columns {}", bopTarget[0], bopTarget[1], biome, cols, tops);
                });
            }
            if (sceneTick == 1000) chunkCheck(cur.name);
            if (sceneTick == 1010) {
                scene++;
                sceneTick = 0;
                if (scene >= SCENES.size()) { LOG.info("[TV auto] done"); mc.stop(); return; }
                startScene(SCENES.get(scene));
            }
            return;
        }
        if (cur.name.startsWith("21")) {
            // player builds in the far terrain: build a tower the way a player places blocks, save, look from afar;
            // reopened (TV_WORLD), the saved tower must come back on its own
            final var server = mc.getSingleplayerServer();
            final var dim = mc.level.dimension();
            if (sceneTick == 1) { cmd("gamemode creative @p"); mc.player.getAbilities().flying = true; }
            if (buildStep > 0 && sceneTick == buildStep + 90) mc.player.getAbilities().flying = true;
            final var dimId = dim.location();
            if (sceneTick == 200) {
                final int known = dev.soulvoid.terravasta.net.TvClientBuilds.blockCount(dimId);
                LOG.info("[TV auto] builds: client knows {} built blocks at the start", known);
                buildsReopened = known > 0;
                buildStep = buildsReopened ? 200 : 0;
                if (!buildsReopened) {
                    final net.minecraft.core.BlockPos base = mc.player.blockPosition().east(40);
                    server.execute(() -> {
                        final var lvl = server.getLevel(dim);
                        final var player = server.getPlayerList().getPlayers().get(0);
                        lvl.getChunk(base.getX() >> 4, base.getZ() >> 4);
                        final int gy = lvl.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, base.getX(), base.getZ());
                        int placed = 0;
                        for (int y = 0; y < 41; y++)
                            for (int dx = -4; dx <= 4; dx++)
                                for (int dz = -4; dz <= 4; dz++) {
                                    final boolean wall = Math.abs(dx) == 4 || Math.abs(dz) == 4;
                                    if (!wall && y < 40)
                                        continue;
                                    final net.minecraft.world.item.Item item = y == 40 ? redWool()
                                        : (y % 6 == 3 && Math.abs(dx) < 3 && Math.abs(dz) < 3) ? net.minecraft.world.item.Items.GLASS
                                        : net.minecraft.world.item.Items.STONE_BRICKS;
                                    final net.minecraft.core.BlockPos p = new net.minecraft.core.BlockPos(base.getX() + dx, gy + y, base.getZ() + dz);
                                    final var ctx = new net.minecraft.world.item.context.BlockPlaceContext(player, net.minecraft.world.InteractionHand.MAIN_HAND,
                                        new net.minecraft.world.item.ItemStack(item),
                                        new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(p), net.minecraft.core.Direction.UP, p, false));
                                    if (((net.minecraft.world.item.BlockItem) item).place(ctx).consumesAction())
                                        placed++;
                                }
                        // one block broken by the player again
                        player.gameMode.destroyBlock(new net.minecraft.core.BlockPos(base.getX() + 4, gy + 1, base.getZ()));
                        final var rec = dev.soulvoid.terravasta.builds.Builds.of(lvl);
                        buildStep = -1;
                        LOG.info("[TV auto] builds: placed {} blocks at {} {} {}, record holds {}", placed, base.getX(), gy, base.getZ(), rec == null ? -1 : rec.count());
                    });
                }
            }
            if (buildStep == -1) {
                buildStep = sceneTick;
                final var srv = mc.getSingleplayerServer();
                srv.execute(() -> srv.saveEverything(false, false, true));
            }
            if (buildStep > 0 && sceneTick == buildStep + 80) {
                final var known = dev.soulvoid.terravasta.net.TvClientBuilds.chunks(dimId);
                long sx = 0, sz = 0;
                int n = 0;
                for (final long k : known.keySet()) { sx += (int) (k >> 32); sz += (int) k; n++; }
                LOG.info("[TV auto] builds: client knows {} built blocks in {} chunks after the save", dev.soulvoid.terravasta.net.TvClientBuilds.blockCount(dimId), n);
                final java.nio.file.Path f = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("terravasta/builds/minecraft_overworld.dat");
                LOG.info("[TV auto] builds: file {} exists {} ({} bytes)", f, java.nio.file.Files.exists(f), f.toFile().length());
                if (n > 0) {
                    final int tx = (int) (sx / n) * 16 + 8, tz = (int) (sz / n) * 16 + 8;
                    final TerrainModel tm = TvClientState.model(dimId);
                    final int vx = tx - 320, vy = Math.max((int) tm.height(tx, tz), 63) + 60;
                    cmd("tp @p " + vx + " " + vy + " " + tz + " -90 " + (int) Math.toDegrees(Math.atan2(40, 320)));
                }
            }
            if (buildStep > 0 && sceneTick == buildStep + 460) {
                PENDING.add(() -> shot(cur.name + (buildsReopened ? "-reopened" : "")));
                LOG.info("[TV auto] builds: {} cubes drawn in the far terrain", dev.soulvoid.terravasta.client.TvRenderer.INSTANCE.farBuildsDrawn());
            }
            if ((buildStep > 0 && sceneTick == buildStep + 480) || sceneTick == 4000) {
                scene++;
                sceneTick = 0;
                if (scene >= SCENES.size()) { LOG.info("[TV auto] done"); mc.stop(); return; }
                startScene(SCENES.get(scene));
            }
            return;
        }
        if (cur.name.startsWith("16")) {
            // the user's repro: on land, teleport a few thousand up, come back, walk away in one direction, look around
            if (sceneTick == 200) cmd("execute as @p at @s run tp @s ~ ~3000 ~");
            if (sceneTick == 400) cmd("execute as @p at @s run tp @s ~ ~-3000 ~");
            if (sceneTick > 600 && sceneTick <= 1000) cmd("execute as @p at @s run tp @s ~0.5 ~ ~");
            if (sceneTick == 1010) {
                final TerrainModel tm = TvClientState.model(mc.level.dimension().location());
                final int x = mc.player.getBlockX(), z = mc.player.getBlockZ();
                cmd("tp @p " + x + " " + (Math.max((int) tm.height(x, z), 63) + 6) + " " + z + " -90 25");
            }
            if (sceneTick == 1200 || sceneTick == 1600) { chunkCheck(cur.name + "@" + sceneTick); renderCheck(cur.name + "@" + sceneTick); }
            if (sceneTick == 1600) PENDING.add(() -> shot(cur.name));
            if (sceneTick == 1630) {
                scene++;
                sceneTick = 0;
                if (scene >= SCENES.size()) { LOG.info("[TV auto] done"); mc.stop(); return; }
                startScene(SCENES.get(scene));
            }
            return;
        }
        if (cur.name.startsWith("15")) {
            // dig into plain rock, leave until the chunk is unloaded and saved, come back: the ores must be the same
            final var server = mc.getSingleplayerServer();
            final var dim = mc.level.dimension();
            if (RELOAD[0] != null && DUG_AT < 0) { DUG_AT = sceneTick; LOG.info("[TV auto] reload: player chunk ready and dug at tick {}", sceneTick); }
            final int t = DUG_AT < 0 ? -1 : sceneTick - DUG_AT + 60; // the timeline below counts from the dig (tick 60)
            if (sceneTick == 600 && RELOAD[0] == null)
                LOG.warn("[TV auto] reload: the player's chunk never loaded, nothing dug");
            if (sceneTick >= 60 && sceneTick < 600 && RELOAD[0] == null) {
                final int px = mc.player.getBlockX(), pz = mc.player.getBlockZ();
                server.execute(() -> {
                    final var lvl = server.getLevel(dim);
                    final var c = lvl.getChunkSource().getChunkNow(px >> 4, pz >> 4);
                    if (c == null || RELOAD[0] != null)
                        return; // not loaded yet: try again next tick
                    // a player change deep in the rock and one on the surface
                    RELOAD[0] = new net.minecraft.core.BlockPos(c.getPos().getMinBlockX() + 8, -3200 + 8, c.getPos().getMinBlockZ() + 8);
                    lvl.setBlock(RELOAD[0], net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                    final int sx = c.getPos().getMinBlockX() + 4, sz = c.getPos().getMinBlockZ() + 4;
                    lvl.setBlock(new net.minecraft.core.BlockPos(sx, lvl.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, sx, sz), sz),
                        net.minecraft.world.level.block.Blocks.GLASS.defaultBlockState(), 3);
                    RELOAD_ORES[0] = oreSignature(lvl, RELOAD[0]);
                    LOG.info("[TV auto] reload: dug {}, ores {}", RELOAD[0], RELOAD_ORES[0]);
                });
            }
            if (t == 95) {
                final net.minecraft.core.BlockPos p = RELOAD[0];
                server.execute(() -> {
                    final var lvl = server.getLevel(dim);
                    // every block of the 3 x 3 chunk columns around the dig, per section (all blocks of the middle one)
                    COLUMN_FP.clear();
                    for (int dx = -1; dx <= 1; dx++)
                        for (int dz = -1; dz <= 1; dz++) {
                            final var n = lvl.getChunkSource().getChunkNow((p.getX() >> 4) + dx, (p.getZ() >> 4) + dz);
                            if (n != null)
                                COLUMN_FP.put(dev.soulvoid.terravasta.Mc.packChunk((p.getX() >> 4) + dx, (p.getZ() >> 4) + dz), columnPrint(n));
                        }
                    final var mid = lvl.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
                    final var secs = mid.getSections();
                    MID_IDS = new int[secs.length][];
                    for (int i = 0; i < secs.length; i++)
                        MID_IDS[i] = sectionIds(secs[i]);
                    LOG.info("[TV auto] reload: fingerprinted {} chunk columns", COLUMN_FP.size());
                });
            }
            if (t == 100) cmd("execute as @p at @s run tp @s ~6000 ~ ~");
            if (t == 700) {
                final net.minecraft.core.BlockPos p = RELOAD[0];
                server.execute(() -> LOG.info("[TV auto] reload: chunk unloaded while away: {}",
                    server.getLevel(dim).getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null));
                cmd("execute as @p at @s run tp @s ~-6000 ~ ~");
            }
            if (t == 1000) {
                final net.minecraft.core.BlockPos p = RELOAD[0];
                server.execute(() -> {
                    final var lvl = server.getLevel(dim);
                    final String now = oreSignature(lvl, p);
                    LOG.info("[TV auto] reload: server ores after coming back {} -> {}", now, now.equals(RELOAD_ORES[0]) ? "SAME" : "DIFFERENT");
                    int chunks = 0, sections = 0, differ = 0;
                    final StringBuilder bad = new StringBuilder();
                    for (final var en : COLUMN_FP.entrySet()) {
                        final long cpk = en.getKey();
                        final int cpx = (int) cpk, cpz = (int) (cpk >>> 32);
                        final String cp = cpx + "," + cpz;
                        final var n = lvl.getChunkSource().getChunkNow(cpx, cpz);
                        if (n == null) {
                            bad.append(' ').append(cp).append(":not-loaded");
                            continue;
                        }
                        chunks++;
                        final long[] was = en.getValue(), is = columnPrint(n);
                        for (int i = 0; i < was.length; i++) {
                            sections++;
                            if (was[i] != is[i]) {
                                differ++;
                                if (bad.length() < 1200) {
                                    bad.append(' ').append(cpx).append(',').append(n.getSectionYFromSectionIndex(i)).append(',').append(cpz);
                                    if (MID_IDS != null && cpx == p.getX() >> 4 && cpz == p.getZ() >> 4) {
                                        // which blocks: up to 4 of them
                                        final int[] now2 = sectionIds(n.getSections()[i]);
                                        bad.append('[');
                                        for (int k = 0, shown = 0; k < 4096 && shown < 4; k++)
                                            if (now2[k] != MID_IDS[i][k]) {
                                                shown++;
                                                bad.append(k & 15).append('/').append(k >> 8).append('/').append((k >> 4) & 15).append(' ')
                                                    .append(net.minecraft.world.level.block.Block.stateById(MID_IDS[i][k]).getBlock().getDescriptionId())
                                                    .append("->").append(net.minecraft.world.level.block.Block.stateById(now2[k]).getBlock().getDescriptionId()).append(';');
                                            }
                                        bad.append(']');
                                    }
                                }
                            }
                        }
                    }
                    LOG.info("[TV auto] reload: column check: {} chunks, {} sections compared, {} differ{}", chunks, sections, differ, bad);
                });
                final String client = oreSignature(mc.level, p);
                LOG.info("[TV auto] reload: client ores after coming back {} -> {}", client, client.equals(RELOAD_ORES[0]) ? "SAME" : "DIFFERENT");
            }
            if (t == 1030 || sceneTick == 601 && RELOAD[0] == null) {
                DUG_AT = -1;
                scene++;
                sceneTick = 0;
                if (scene >= SCENES.size()) { LOG.info("[TV auto] done"); mc.stop(); return; }
                startScene(SCENES.get(scene));
            }
            return;
        }
        if (cur.name.startsWith("12") || cur.name.startsWith("13")) {
            // the reported repro: stand on land, go 1100 blocks up, come back, then compare every chunk in view
            // (13 is the control: same waits, no jump)
            final boolean jump = cur.name.startsWith("12");
            if (sceneTick == 300) { chunkCheck(cur.name + "-before"); if (jump) cmd("execute as @p at @s run tp @s ~ ~1100 ~"); }
            if (sceneTick == 500 && jump) cmd("execute as @p at @s run tp @s ~ ~-1100 ~");
            if (sceneTick == 700 || sceneTick == 1100) chunkCheck(cur.name + "@" + sceneTick);
            if (sceneTick == 1100) PENDING.add(() -> shot(cur.name));
            if (sceneTick == 1130) {
                scene++;
                sceneTick = 0;
                if (scene >= SCENES.size()) { LOG.info("[TV auto] done"); mc.stop(); return; }
                startScene(SCENES.get(scene));
            }
            return;
        }
        if (sceneTick == 390 && (cur.name.startsWith("58") || cur.name.startsWith("53") || cur.name.startsWith("71")))
            lootCheck(cur.name);
        if (sceneTick == 395 && cur.name.startsWith("72"))
            folkCheck(cur.name);
        if (sceneTick == 395 && cur.name.startsWith("80"))
            lifeCheck(cur.name);
        if (sceneTick == 60 && cur.name.equals("82_villages"))
            villageCheck(cur.where);
        if ((cur.name.startsWith("82") || cur.name.startsWith("84")) && cur.above < 0) { // in the metro
            if (sceneTick == 60) {
                cmd("difficulty hard");
                cmd("gamerule doMobSpawning true");
                cmd("time set 18000");
                cmd("effect give @p night_vision 600 0 true");
            }
            if (sceneTick == 395)
                tunnelCheck(cur.name);
        }
        if (cur.name.startsWith("83") && sceneTick <= 100) {
            mc.player.getAbilities().flying = true;
            mc.player.setDeltaMovement(0, 0, 0);
            if (sceneTick == 90)
                cmd(String.format(java.util.Locale.ROOT, "tp @p %d %.1f %d -90 25", cur.where[0], Math.max(m.column(cur.where[0], cur.where[1]).height, 63) + cur.above, cur.where[1]));
        }
        if (cur.name.startsWith("83") && sceneTick > 100) {
            if (sceneTick <= 700) { // 32 blocks a second, an elytra's speed, moved by the client as a player is
                mc.player.getAbilities().flying = true;
                mc.player.setDeltaMovement(1.6, 0, 0);
            }
            if (sceneTick % 60 == 0)
                aheadCheck(cur.name + "@" + sceneTick);
        }
        if (sceneTick == 60 && cur.name.startsWith("70")) {
            for (final String n : dev.soulvoid.terravasta.core.terrain.Landmarks.NAMES)
                cmd("locate structure terravasta:" + n);
            cmd("locate structure #terravasta:public_places");
            cmd("locate structure #terravasta:settlements");
            cmd("locate structure #terravasta:lone_buildings");
            cmd("locate structure terravasta:deep_mineshaft");
        }
        final boolean fall = cur.name.startsWith("09") || cur.name.startsWith("10");
        if (fall && sceneTick <= 200)
            cmd(cur.name.startsWith("09") ? "execute as @p at @s run tp @s ~ ~-2 ~" : "execute as @p at @s run tp @s ~4 ~ ~");
        if (fall && sceneTick % 20 == 0)
            compiledCheck(cur.name + "@" + sceneTick);
        if (sceneTick == 370 && !fall && !cur.name.startsWith("83")) {
            // the player may have dropped while chunks loaded: put the camera back before the screenshot
            final TerrainModel tm = TvClientState.model(mc.level.dimension().location());
            final double y = Math.min(net.minecraft.client.Minecraft.getInstance().level.getMaxBuildHeight() - 20, Math.max(tm.column(cur.where[0], cur.where[1]).height, 63) + cur.above);
            cmd(String.format(java.util.Locale.ROOT, "tp @p %d %.1f %d %.1f %.1f", cur.where[0], y, cur.where[1], cur.yaw, cur.pitch));
            mc.player.getAbilities().flying = true;
        }
        if (cur.name.startsWith("83") && sceneTick >= 380) {
            if (sceneTick == 700)
                PENDING.add(() -> shot(cur.name));
            if (sceneTick < 760)
                return;
            sceneTick = 430;
        }
        // TV_STAY=seconds: look on for that long first (Voxy SeedGen needs time to lay out the land)
        if (sceneTick == 390 && stayed < 20 * STAY) {
            stayed++;
            sceneTick--;
            return;
        }
        if (sceneTick == 391) {
            LOG.info("[TV auto] voxy tiles {}: {}, chunks {}", cur.name, TvRenderer.INSTANCE.voxyTiles(), TvRenderer.INSTANCE.voxyChunks());
            voxyState();
            stayed = 0;
        }
        if (sceneTick == 398) {
            final var f = dev.soulvoid.terravasta.weather.LocalWeather.field(mc.level);
            int covered = 0, raining = 0, n = 0;
            if (f != null)
                for (int dx = -2048; dx <= 2048; dx += 64)
                    for (int dz = -2048; dz <= 2048; dz += 64) {
                        final int x = (int) mc.player.getX() + dx, z = (int) mc.player.getZ() + dz;
                        if (dev.soulvoid.terravasta.weather.LocalWeather.cloudAt(mc.level, f, x, z) > 0.04f) covered++;
                        if (dev.soulvoid.terravasta.weather.LocalWeather.rainAt(mc.level, f, x, z) > 0.15f) raining++;
                        n++;
                    }
            LOG.info("[TV auto] weather: rainLevel {} field {} cloudsActive {} cloudsDrawn {} covered {}/{} raining {}/{} localRain {}",
                dev.soulvoid.terravasta.weather.LocalWeather.globalRain(mc.level), f != null, TvRenderer.INSTANCE.cloudsActive(), TvRenderer.INSTANCE.cloudsDrawn(), covered, n, raining, n,
                dev.soulvoid.terravasta.client.ClientWeather.rain(1f));
        }
        if (sceneTick == 400) {
            final Scene s = SCENES.get(scene);
            final double fps = frames == 0 ? 0 : frames / (frameNanos / 1e9);
            LOG.info("[TV auto] scene {}: {} fps over {} frames, worst {} ms, {} frames over 50 ms", s.name, String.format("%.1f", fps), frames, worstFrame / 1_000_000, spikes);
            LOG.info("[TV auto] times {}: {}, {} far instances a frame", s.name, TvRenderer.INSTANCE.times(), TvRenderer.INSTANCE.far().instances() / Math.max(1, frames));
            {
                final Runtime rt = Runtime.getRuntime();
                final var srv = mc.getSingleplayerServer();
                final int loadedChunks = srv == null ? -1 : srv.overworld().getChunkSource().getLoadedChunksCount();
                LOG.info("[TV auto] heap {}: {} MB used of {} MB, server chunks loaded {}", s.name, (rt.totalMemory() - rt.freeMemory()) >> 20,
                    rt.maxMemory() >> 20, loadedChunks);
            }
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
            clientPaint(s.name);
            mc.getSingleplayerServer().execute(() -> paintCount(s.name, mc.getSingleplayerServer().getLevel(dim), px, pz));
            if (s.name.startsWith("42"))
                mc.getSingleplayerServer().execute(() -> mineLog(mc.getSingleplayerServer().getLevel(dim), px, pz));
            if (s.name.startsWith("11")) {
                final int py = mc.player.getBlockY();
                mc.getSingleplayerServer().execute(() -> deepCount(s.name, mc.getSingleplayerServer().getLevel(dim), px, py, pz));
                mc.getSingleplayerServer().execute(() -> digCheck(mc.getSingleplayerServer().getLevel(dim), px, pz));
            }
        }
        if (sceneTick == 425 && !DUG.isEmpty()) {
            // the client must have received the ores that appeared when the rock was dug into
            for (final net.minecraft.core.BlockPos p : DUG) {
                int ores = 0;
                for (int x = 0; x < 16; x++)
                    for (int y = 0; y < 16; y++)
                        for (int z = 0; z < 16; z++)
                            if (net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(
                                new net.minecraft.core.BlockPos((p.getX() & ~15) + x, (p.getY() & ~15) + y, (p.getZ() & ~15) + z)).getBlock()).getPath().endsWith("_ore"))
                                ores++;
                LOG.info("[TV auto] client sees {} ore blocks in the dug section at y {}", ores, p.getY());
            }
            DUG.clear();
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
        // a big mountain, a coast and an ocean near the spawn (continental worlds spawn on the nearest continent)
        final Minecraft mc0 = Minecraft.getInstance();
        final int sx = (int) mc0.player.getX(), sz = (int) mc0.player.getZ();
        if (System.getenv("TV_SCENES") != null && System.getenv("TV_SCENES").matches("(84_?\\w*,?)+")) {
            planCity(m, sx, sz);
            return;
        }
        if (System.getenv("TV_SCENES") != null && System.getenv("TV_SCENES").matches("(8[0-9]_?\\w*,?)+")) {
            planLakes(m, sx, sz);
            return;
        }
        int[] peak = null, coast = null;
        float best = 0;
        for (int x = sx - 30000; x <= sx + 30000; x += 500)
            for (int z = sz - 30000; z <= sz + 30000; z += 500) {
                final Column c = m.column(x, z);
                if (c.elevation > best) { best = c.elevation; peak = new int[] {x, z}; }
                if (coast == null && c.elevation > 2 && c.elevation < 10 && Math.abs(x - sx) + Math.abs(z - sz) > 3000) coast = new int[] {x, z};
            }
        if (coast == null)
            coast = new int[] {sx, sz};
        LOG.info("[TV auto] spawn {},{} shape {}; tallest peak within 30k: {} at {},{}", sx, sz, m.settings.shape(), best, peak[0], peak[1]);
        if (m.settings.continental())
            planContinental(m, sx, sz);
        if (m.settings.shape() >= 3)
            planPlanet(m, sx, sz);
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
            if (deep != null) {
                SCENES.add(new Scene("11_deep", "time set 6000", deep, 0f, 10f, deepY - Math.max(ground, 63), false));
                SCENES.add(new Scene("15_reload", "time set 6000", deep, 0f, 10f, deepY - Math.max(ground, 63), false));
                SCENES.add(new Scene("17_deepspawn", "time set 6000", deep, 0f, 10f, deepY - Math.max(ground, 63), false));
            }
            else
                LOG.warn("[TV auto] no deep cavern found for 11_deep");
        }
        SCENES.add(new Scene("14_flyjump", "time set 6000", System.getenv("TV_AT") != null
            ? java.util.Arrays.stream(System.getenv("TV_AT").split(",")).mapToInt(Integer::parseInt).toArray() : new int[] {coast[0] - 1200, coast[1] - 6000}, -90f, 30f, 3, false));
        SCENES.add(new Scene("16_tpwalk", "time set 6000", new int[] {coast[0] + 2500, coast[1] - 9000}, -90f, 25f, 3, false));
        SCENES.add(new Scene("18_nether", "time set 6000", new int[] {coast[0] + 4000, coast[1] + 4000}, -90f, 20f, 3, false));
        SCENES.add(new Scene("19_create", "time set 6000", coast, -90f, 20f, 3, false));
        SCENES.add(new Scene("21_builds", "time set 6000", coast, -90f, 20f, 3, false));
        SCENES.add(new Scene("20_bop", "time set 6000", coast, -90f, 20f, 3, false));
        SCENES.add(new Scene("13_still", "time set 6000", new int[] {coast[0], coast[1] + 4000}, 0f, 30f, 3, false));
        SCENES.add(new Scene("12_vjump", "time set 6000", coast, 0f, 30f, 3, false));
        SCENES.add(new Scene("07_far_out", "time set 5000", new int[] {far, far}, 45f, 12f, 220, false));
    }

    private static boolean lake(final TerrainModel m, final int x, final int z) {
        final Column c = m.column(x, z);
        return c.lakeLevel > c.height && c.river < 0.3f;
    }

    /** 2.5 scenes: a big lake by day, at dusk and by night from its shore, its life, and a fast flight over new land. */
    private static void planLakes(final TerrainModel m, final int sx, final int sz) {
        int spot = 0;
        for (final String at : System.getenv().getOrDefault("TV_AT", "").split(";")) { // x,z,yaw,pitch,height over the ground; and the next place
            final double[] a = at.isEmpty() ? new double[0] : java.util.Arrays.stream(at.split(",")).mapToDouble(Double::parseDouble).toArray();
            if (a.length == 5)
                SCENES.add(new Scene("82_at" + (spot++ == 0 ? "" : "_" + spot), "time set 6000", new int[] {(int) a[0], (int) a[1]}, (float) a[2], (float) a[3], a[4], false));
        }
        if ("82_at".equals(System.getenv("TV_SCENES")))
            return; // only the given places: no search for a lake
        if (System.getenv("TV_SCENES").contains("86"))
            planFalls(m, sx, sz);
        final int step = 192;
        int[] in = null;
        for (int r = 0; r <= 60_000 && in == null; r += step)
            for (int i = -r; i < Math.max(r, 1) && in == null; i += step)
                for (int k = 0; k < 4; k++) {
                    final int x = sx + (k == 0 ? i : k == 1 ? r : k == 2 ? -i : -r), z = sz + (k == 0 ? -r : k == 1 ? i : k == 2 ? r : -i);
                    if (lake(m, x, z) && lake(m, x + 200, z) && lake(m, x - 200, z) && lake(m, x, z + 200) && lake(m, x, z - 200)) {
                        in = new int[] {x, z};
                        break;
                    }
                }
        if (in == null) {
            LOG.warn("[TV auto] no big lake");
            return;
        }
        int[] shore = {in[0], in[1]};
        while (lake(m, shore[0], shore[1]))
            shore[0] -= 4;
        int shallow = shore[0] + 4;
        while (m.column(shallow, shore[1]).lakeLevel - m.column(shallow, shore[1]).height < 9 && shallow < in[0])
            shallow += 2;
        final Column lc = m.column(shallow, shore[1]);
        LOG.info("[TV auto] lake: middle {},{} depth {}, shore {},{}, level {}", in[0], in[1], m.column(in[0], in[1]).lakeLevel - m.column(in[0], in[1]).height,
            shore[0], shore[1], lc.lakeLevel);
        final int[] back = {shore[0] - 60, shore[1]};
        SCENES.add(new Scene("80_lake_day", "time set 6000", back, -90f, 14f, 22, false));
        SCENES.add(new Scene("80_lake_under", "time set 6000", new int[] {shallow, shore[1]}, -90f, 10f, 3, false));
        SCENES.add(new Scene("80_lake_life", "gamerule doMobSpawning true", new int[] {shallow, shore[1]}, -90f, 60f, lc.lakeLevel - Math.max(lc.height, 63) + 14, false));
        planSea(m, sx, sz);
        final int[] high = {shore[0] - 200, shore[1]};
        SCENES.add(new Scene("81_day", "time set 6000", high, -90f, 12f, 70, false));
        SCENES.add(new Scene("81_afternoon", "time set 10500", high, -90f, 12f, 70, false));
        SCENES.add(new Scene("81_sunset", "time set 12300", high, -90f, 12f, 70, false));
        SCENES.add(new Scene("81_sunset_back", "time set 12300", high, 90f, 12f, 70, false));
        SCENES.add(new Scene("81_dusk", "time set 13000", high, -90f, 12f, 70, false));
        SCENES.add(new Scene("81_night", "time set 18000", high, -90f, 12f, 70, false));
        SCENES.add(new Scene("81_night_land", "time set 18000", high, 90f, 12f, 70, false));
        SCENES.add(new Scene("81_day_land", "time set 6000", high, 90f, 12f, 70, false));
        SCENES.add(new Scene("82_villages", "time set 6000", back, 90f, 12f, 40, false));
        final int[] from = {shore[0] - 9000, shore[1] - 5000};
        float top = 0;
        for (int x = 0; x < 1600; x += 8)
            top = Math.max(top, m.height(from[0] + x, from[1]));
        SCENES.add(new Scene("83_flight", "time set 6000", from, -90f, 25f, top + 70 - Math.max(m.height(from[0], from[1]), 63), false));
    }

    /** 3.0.1 scenes: the steepest river near the spawn from close by and from where Voxy draws it, and lone houses. */
    private static void planFalls(final TerrainModel m, final int sx, final int sz) {
        int[] at = null;
        float drop = 0;
        for (int x = sx - 48000; x <= sx + 48000 && drop < 5; x += 80)
            for (int z = sz - 48000; z <= sz + 48000; z += 80) {
                final float w = m.column(x, z).lakeLevel;
                if (Float.isNaN(w))
                    continue;
                for (final int[] d : new int[][] {{12, 0}, {-12, 0}, {0, 12}, {0, -12}}) {
                    final Column c = m.column(x + d[0], z + d[1]);
                    if (w - c.lakeLevel > drop && c.lakeLevel > c.height) {
                        drop = w - c.lakeLevel;
                        at = new int[] {x, z, d[0], d[1]};
                    }
                }
            }
        if (at == null)
            LOG.warn("[TV auto] no steep river");
        else {
            final float yaw = (float) Math.toDegrees(Math.atan2(at[2], -at[3])); // from downstream, looking up
            LOG.info("[TV auto] steep river at {},{}: {} down in 12, level {}", at[0], at[1], drop, m.column(at[0], at[1]).lakeLevel);
            for (int dz = -12; dz <= 12; dz += 2) {
                final StringBuilder row = new StringBuilder();
                for (int dx = -12; dx <= 12; dx += 2) {
                    final Column c = m.column(at[0] + dx, at[1] + dz);
                    row.append(String.format(java.util.Locale.ROOT, " %4.0f/%4.0f%s", c.height, c.lakeLevel, c.riverKind != 0 ? "r" : " "));
                }
                LOG.info("[TV auto] ground/water {}: {}", dz, row);
            }
            for (final int[] far : new int[][] {{4, 25, 30}, {30, 140, 25}, {60, 300, 25}}) {
                final int x = at[0] + at[2] * far[0], z = at[1] + at[3] * far[0];
                final double up = m.column(at[0], at[1]).lakeLevel + far[1] - Math.max(m.height(x, z), 63);
                SCENES.add(new Scene("86_fall_" + far[0], "time set 6000", new int[] {x, z}, yaw, far[2], Math.max(up, 20), false));
            }
        }
        final java.util.List<int[]> homes = new ArrayList<>();
        for (int x = sx - 8000; x <= sx + 8000; x += 2000)
            for (int z = sz - 8000; z <= sz + 8000; z += 2000)
                for (final int[] b : m.buildings(x, z, 1000))
                    if (TerrainModel.buildingName(b[3]).equals("house") && homes.stream().noneMatch(o -> o[0] == b[0] && o[1] == b[1]))
                        homes.add(b);
        LOG.info("[TV auto] {} lone houses", homes.size());
        homes.sort(java.util.Comparator.comparingDouble(b -> Math.hypot(b[0] - sx, b[1] - sz)));
        for (int k = 0; k < Math.min(6, homes.size()); k++) {
            final int[] b = homes.get(k);
            SCENES.add(new Scene("86_house_" + k, "time set 6000", new int[] {b[0] + 16, b[1] + 16}, 135f, 22f, b[2] + 13 - Math.max(m.height(b[0] + 16, b[1] + 16), 63), false));
        }
    }

    /** 3.0.1 scenes: a sea by its coast from close above, from higher up, and with its land from over the clouds. */
    private static void planSea(final TerrainModel m, final int sx, final int sz) {
        for (int r = 0; r <= 1_500_000; r += 4000)
            for (int i = -r; i < Math.max(r, 1); i += 4000)
                for (int k = 0; k < 4; k++) {
                    int x = sx + (k == 0 ? i : k == 1 ? r : k == 2 ? -i : -r), z = sz + (k == 0 ? -r : k == 1 ? i : k == 2 ? r : -i);
                    if (m.height(x, z) > 63 - 80)
                        continue;
                    // towards the spawn until it is no more than 60 deep
                    final double far = Math.hypot(x - sx, z - sz), ux = (sx - x) / far, uz = (sz - z) / far;
                    double go = 0;
                    while (go < far && m.height((int) (x + ux * go), (int) (z + uz * go)) < 63 - 60)
                        go += 16;
                    x += (int) (ux * go);
                    z += (int) (uz * go);
                    final float yaw = (float) Math.toDegrees(Math.atan2(-ux, uz));
                    LOG.info("[TV auto] sea at {},{}: {} deep, land to {}", x, z, 63 - m.height(x, z), yaw);
                    SCENES.add(new Scene("85_sea", "time set 6000", new int[] {x, z}, yaw, 45f, 40, false));
                    SCENES.add(new Scene("85_sea_high", "time set 6000", new int[] {x, z}, yaw, 35f, 250, false));
                    SCENES.add(new Scene("85_clouds", "time set 6000", new int[] {x, z}, yaw, 40f, 3200, false));
                    SCENES.add(new Scene("85_clouds_out", "time set 6000", new int[] {x, z}, yaw + 180f, 25f, 3200, false));
                    return;
                }
        LOG.warn("[TV auto] no sea");
    }

    /** 2.6 scenes: a city from above and from its streets, the metro under it, and the city left behind; TV_AT=x,z: the city nearest to there. */
    private static void planCity(final TerrainModel m, final int sx, final int sz) {
        // or TV_AT=city_church: the nearest city with one
        final int kindOf = dev.soulvoid.terravasta.core.terrain.Landmarks.kind(System.getenv().getOrDefault("TV_AT", ""));
        final float[] built = kindOf < 0 ? null : m.nearestLandmark(kindOf, sx, sz);
        final String[] near = kindOf >= 0 ? new String[] {String.valueOf((int) built[0]), String.valueOf((int) built[1])} : System.getenv().getOrDefault("TV_AT", sx + "," + sz).split(",");
        final float[] c = m.nearestCity(Integer.parseInt(near[0]), Integer.parseInt(near[1]));
        final int cx = (int) c[0], cz = (int) c[1];
        LOG.info("[TV auto] city at {},{}: {}", cx, cz, m.cityShape(cx, cz));
        SCENES.add(new Scene("84_above", "time set 6000", new int[] {cx, cz}, -60f, 20f, 110, false));
        for (final String kind : new String[] {"city_church", "domed_hall", "stone_high_rise", "pagoda"}) {
            final float[] l = m.nearestLandmark(dev.soulvoid.terravasta.core.terrain.Landmarks.kind(kind), cx, cz);
            if (l != null && Math.hypot(l[0] - cx, l[1] - cz) < 1500)
                SCENES.add(new Scene("84_landmark", "time set 6000", new int[] {(int) l[0] + 45, (int) l[1] + 45}, 135f, 12f, 35, false));
        }
        final float[] at = m.nearestLandmark(dev.soulvoid.terravasta.core.terrain.Landmarks.kind("metro_station"), cx + 300, cz + 200);
        LOG.info("[TV auto] station at {},{}", (int) at[0], (int) at[1]);
        SCENES.add(new Scene("84_stairs", "time set 6000", new int[] {(int) at[0], (int) at[1] + 9}, 180f, 30f, 8, false));
        // the yellow edges of the platforms
        final java.util.List<int[]> edge = new java.util.ArrayList<>();
        final int ground = Math.round(at[2]);
        for (int x0 = (int) at[0] - 64 >> 4 << 4; x0 < at[0] + 64; x0 += 16)
            for (int z0 = (int) at[1] - 64 >> 4 << 4; z0 < at[1] + 64; z0 += 16)
                m.ruins(x0, z0, (x, y, z, code) -> {
                    if (y < ground - 18 && y > ground - 26 && dev.soulvoid.terravasta.core.terrain.Mat.id(code) == dev.soulvoid.terravasta.core.terrain.Mat.YELLOW_CONCRETE)
                        edge.add(new int[] {x, z, y});
                });
        if (!edge.isEmpty()) {
            final java.util.function.ToDoubleFunction<int[]> off = e -> Math.hypot(e[0] - at[0], e[1] - at[1]);
            final int[] a = edge.stream().min(java.util.Comparator.comparingDouble(off)).get();
            final int[] b = edge.stream().max(java.util.Comparator.comparingDouble(e -> Math.hypot(e[0] - a[0], e[1] - a[1]))).get();
            final float yaw = (float) Math.toDegrees(Math.atan2(a[0] - b[0], b[1] - a[1]));
            final double up = a[2] + 1 - Math.max(m.height(a[0], a[1]), 63);
            SCENES.add(new Scene("84_platform", "time set 6000", new int[] {a[0], a[1]}, yaw, 10f, up, false));
            SCENES.add(new Scene("84_platform_back", "time set 6000", new int[] {b[0], b[1]}, yaw + 180f, 10f, up, false));
        }
        SCENES.add(new Scene("84_left", "time set 6000", new int[] {cx - 900, cz}, -90f, 8f, 90, false));
        SCENES.add(new Scene("84_left_far", "time set 6000", new int[] {cx - 2200, cz}, -90f, 8f, 130, false));
    }

    /** Monsters in the tunnels' biome and elsewhere near the player, with spawning on; and how much of the biome is dark enough for them. */
    private static void tunnelCheck(final String name) {
        final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        final var dim = mc.level.dimension();
        final net.minecraft.core.BlockPos at = mc.player.blockPosition();
        mc.getSingleplayerServer().execute(() -> {
            final var level = mc.getSingleplayerServer().getLevel(dim);
            int in = 0, out = 0;
            for (final var e : level.getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class, new net.minecraft.world.phys.AABB(at).inflate(128))) {
                if (level.getBiome(e.blockPosition()).unwrapKey().map(k -> k.location().getPath().equals("city_tunnels")).orElse(false)) {
                    in++;
                    LOG.warn("[TV auto] error: a monster in the tunnels: {} at {}", e.getType(), e.blockPosition());
                } else
                    out++;
            }
            LOG.info("[TV auto] life {}: biome here {}, light {}, {} monsters in the tunnels, {} elsewhere", name, level.getBiome(at).unwrapKey().orElseThrow().location(),
                level.getMaxLocalRawBrightness(at), in, out);
        });
    }

    private static Object field(final Object o, final String name) throws ReflectiveOperationException {
        for (Class<?> c = o instanceof Class<?> k ? k : o.getClass(); c != null; c = c.getSuperclass())
            for (final var f : c.getDeclaredFields())
                if (f.getName().equals(name)) {
                    f.setAccessible(true);
                    return f.get(o instanceof Class<?> ? null : o);
                }
        throw new NoSuchFieldException(name);
    }

    /**
     * Voxy's squares of 512 blocks round the player, south down and east to the right, at heights 0 to 511: the finest level SeedGen has
     * laid out in their 16 tiles (. none), and what Voxy's renderer makes of them (R waits for itself, L leaf, r leaf that waits for its
     * children, I has children), with the children it knows of and the ones it still waits for.
     */
    private static void voxyMap(final Object sys) throws ReflectiveOperationException {
        final Object fill = ((java.util.concurrent.atomic.AtomicReference<?>) field(Class.forName("mobius.voxyseedgen.voxy.SeedFill"), "RUNNING")).get();
        final Object written = fill == null ? null : field(fill, "written");
        final var levelOf = written == null ? null : written.getClass().getDeclaredMethod("levelOf", int.class, int.class, int.class);
        if (levelOf != null)
            levelOf.setAccessible(true);
        final Object nodes = field(field(sys, "nodeManager"), "manager"), data = field(nodes, "nodeData"), requests = field(nodes, "childRequests");
        final var active = (it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap) field(nodes, "activeSectionMap");
        final var id = Class.forName("me.cortex.voxy.common.world.WorldEngine").getMethod("getWorldSectionId", int.class, int.class, int.class, int.class);
        final var px = Minecraft.getInstance().player.getBlockX() >> 9;
        final var pz = Minecraft.getInstance().player.getBlockZ() >> 9;
        for (int z = pz - 4; z <= pz + 4; z++) {
            final StringBuilder row = new StringBuilder();
            for (int x = px - 4; x <= px + 4; x++) {
                int n = 0, lo = 9, hi = -1;
                for (int k = 0; k < 16 && levelOf != null; k++) {
                    final int l = (Integer) levelOf.invoke(written, x * 4 + (k & 3), z * 4 + (k >> 2), -1);
                    if (l >= 0) {
                        n++;
                        lo = Math.min(lo, l);
                        hi = Math.max(hi, l);
                    }
                }
                final int node = active.get((long) id.invoke(null, 4, x, 0, z));
                String st;
                if (node == -1)
                    st = "-";
                else if ((node & 0xC0000000) == 0x80000000)
                    st = "R";
                else {
                    final int i = node & 0xFFFFFF;
                    final var ex = data.getClass().getMethod("getNodeChildExistence", int.class);
                    final var fl = data.getClass().getMethod("isNodeRequestInFlight", int.class);
                    ex.setAccessible(true);
                    fl.setAccessible(true);
                    final boolean waits = (Boolean) fl.invoke(data, i);
                    st = (node & 0xC0000000) == 0x40000000 ? waits ? "i" : "I" : waits ? "r" : "L";
                    st += Integer.toHexString((Byte) ex.invoke(data, i) & 255);
                    if (waits) {
                        final var rq = data.getClass().getMethod("getNodeRequest", int.class);
                        rq.setAccessible(true);
                        final var get = requests.getClass().getMethod("get", int.class);
                        get.setAccessible(true);
                        final Object r = get.invoke(requests, rq.invoke(data, i));
                        final var msk = r.getClass().getMethod("getMsk");
                        msk.setAccessible(true);
                        st += "/" + Integer.toHexString((Byte) msk.invoke(r) & 255);
                        for (final var fd : r.getClass().getDeclaredFields())
                            if (fd.getType() == byte.class) {
                                fd.setAccessible(true);
                                st += "," + Integer.toHexString(fd.getByte(r) & 255);
                            }
                    }
                }
                row.append(String.format("%-22s", (n == 0 ? "." : n + ":" + lo + "-" + hi) + " " + st));
            }
            LOG.info("[TV auto] voxy map {}: {}", z - pz, row);
        }
    }

    /** What Voxy itself says about its renderer, if it is there. */
    private static void voxyState() {
        try {
            final Object sys = Class.forName("me.cortex.voxy.client.core.IGetVoxyRenderSystem").getMethod("getNullable").invoke(null);
            if (sys == null) {
                LOG.info("[TV auto] voxy: no renderer");
                return;
            }
            final List<String> lines = new ArrayList<>();
            sys.getClass().getMethod("addDebugInfo", List.class).invoke(sys, lines);
            lines.forEach(l -> LOG.info("[TV auto] voxy: {}", l));
            final Object view = sys.getClass().getMethod("getViewport").invoke(sys);
            Object fog = null;
            for (Class<?> c = view.getClass(); c != null && fog == null; c = c.getSuperclass())
                for (final var fd : c.getDeclaredFields())
                    if (fd.getName().equals("fogParameters")) {
                        fd.setAccessible(true);
                        fog = fd.get(view);
                    }
            LOG.info("[TV auto] voxy: fog {}, render distance {}", fog, Minecraft.getInstance().gameRenderer.getRenderDistance());
            if (System.getenv("TV_VOXY_PROBE") != null)
                voxyMap(sys);
        } catch (final ClassNotFoundException e) {
            // no Voxy
        } catch (final ReflectiveOperationException | RuntimeException e) {
            LOG.info("[TV auto] voxy: {}", e.toString());
        }
    }

    /** Plants and fish in the water round the player. */
    private static void lifeCheck(final String name) {
        final Minecraft mc = Minecraft.getInstance();
        final var server = mc.getSingleplayerServer();
        final var dim = mc.level.dimension();
        final int px = mc.player.getBlockX(), pz = mc.player.getBlockZ();
        server.execute(() -> {
            final var lvl = server.getLevel(dim);
            final TerrainModel tm = dev.soulvoid.terravasta.worldgen.TerraWorlds.model(lvl);
            final java.util.Map<String, Integer> plants = new java.util.TreeMap<>(), fish = new java.util.TreeMap<>();
            int water = 0, planted = 0, floating = 0;
            for (int x = px - 64; x < px + 64; x++)
                for (int z = pz - 64; z < pz + 64; z++) {
                    final Column c = tm.column(x, z);
                    if (!(c.lakeLevel > c.height) || lvl.getChunkSource().getChunkNow(x >> 4, z >> 4) == null)
                        continue;
                    water++;
                    boolean any = false;
                    for (int y = (int) c.height - 2; y <= (int) c.lakeLevel + 1; y++) {
                        final net.minecraft.core.BlockPos p = new net.minecraft.core.BlockPos(x, y, z);
                        final var s = lvl.getBlockState(p);
                        final String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
                        if (id.contains("seagrass") || id.contains("kelp") || id.equals("lily_pad")) {
                            any = true;
                            plants.merge(id, 1, Integer::sum);
                            if (!s.canSurvive(lvl, p))
                                floating++;
                        }
                    }
                    planted += any ? 1 : 0;
                }
            for (final var e : lvl.getEntitiesOfClass(net.minecraft.world.entity.animal.WaterAnimal.class,
                new net.minecraft.world.phys.AABB(mc.player.blockPosition()).inflate(80)))
                fish.merge(e.getType().toShortString(), 1, Integer::sum);
            LOG.info("[TV auto] life {}: {} water columns, {} planted {}, {} that cannot stand; fish {}", name, water, planted, plants, floating, fish);
        });
    }

    /** Every village within reach of some spots: does any of its pieces stand over a lake? */
    private static void villageCheck(final int[] at) {
        final Minecraft mc = Minecraft.getInstance();
        final var server = mc.getSingleplayerServer();
        server.execute(() -> {
            final var lvl = server.overworld();
            final TerrainModel tm = dev.soulvoid.terravasta.worldgen.TerraWorlds.model(lvl);
            final java.util.Set<net.minecraft.core.BlockPos> seen = new java.util.HashSet<>();
            int pieces = 0, wet = 0;
            final long t0 = System.nanoTime();
            for (int i = 0; i < 9 && System.nanoTime() - t0 < 60_000_000_000L; i++) {
                final var p = lvl.findNearestMapStructure(net.minecraft.tags.StructureTags.VILLAGE,
                    new net.minecraft.core.BlockPos(at[0] + (i % 3 - 1) * 4000, 64, at[1] + (i / 3 - 1) * 4000), 30, false);
                if (p == null || !seen.add(p))
                    continue;
                final var chunk = lvl.getChunk(p.getX() >> 4, p.getZ() >> 4, net.minecraft.world.level.chunk.status.ChunkStatus.STRUCTURE_STARTS);
                for (final var st : chunk.getAllStarts().values())
                    for (final var piece : st.getPieces()) {
                        pieces++;
                        final var c = tm.column(piece.getBoundingBox().getCenter().getX(), piece.getBoundingBox().getCenter().getZ());
                        if (c.lakeLevel > c.height)
                            wet++;
                    }
            }
            LOG.info("[TV auto] villages: {} looked at, {} pieces, {} over lakes or rivers ({} s)", seen.size(), pieces, wet, (System.nanoTime() - t0) / 1_000_000_000L);
        });
    }

    /** How much of the land in view is there, ahead of a player flying east and behind. */
    private static void aheadCheck(final String name) {
        final Minecraft mc = Minecraft.getInstance();
        final int cx = mc.player.chunkPosition().x, cz = mc.player.chunkPosition().z, r = mc.options.getEffectiveRenderDistance();
        final int[] have = new int[3], all = new int[3];
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > r * r)
                    continue;
                final int k = dx > Math.abs(dz) ? 0 : dx < -Math.abs(dz) ? 2 : 1;
                all[k]++;
                if (mc.level.getChunkSource().getChunk(cx + dx, cz + dz, false) != null)
                    have[k]++;
            }
        LOG.info("[TV auto] ahead {} x {} y {}: {}% of the chunks ahead, {}% at the sides, {}% behind", name, mc.player.getBlockX(), mc.player.getBlockY(), 100 * have[0] / all[0], 100 * have[1] / all[1], 100 * have[2] / all[2]);
    }

    /** 2.4 scenes: /locate for everything, each kind of public place in the city, and a village of people in its ruins. */
    private static void planPlaces(final TerrainModel m, final int cx, final int cz) {
        SCENES.add(new Scene("70_locate", "time set 6000", new int[] {cx, cz}, 0f, 20f, 300, false));
        // kind, how far in front, how high, pitch, and the same for a second look
        final Object[][] views = {{"shopping_mall", -60, 40, 24f}, {"shopping_center", 25, 22, 22f}, {"hospital", 6, 45, 34f}, {"police_station", 6, 18, 32f},
            {"fire_station", 22, 18, 22f}, {"city_park", 14, 40, 38f}, {"city_village", 75, 55, 32f}};
        for (final Object[] v : views) {
            final float[] at = m.nearestLandmark(dev.soulvoid.terravasta.core.terrain.Landmarks.kind((String) v[0]), cx, cz);
            if (at == null) {
                LOG.warn("[TV auto] no {}", v[0]);
                continue;
            }
            final double dx = at[3] - at[0], dz = at[4] - at[1], l = Math.hypot(dx, dz), far = l + (int) v[1];
            final float yaw = (float) Math.toDegrees(Math.atan2(dx, -dz));
            LOG.info("[TV auto] {} at {},{} front {},{}", v[0], (int) at[0], (int) at[1], (int) at[3], (int) at[4]);
            final String n = (((String) v[0]).equals("city_village") ? "72_" : "71_") + v[0];
            final Scene out = new Scene(n, "time set 5000", new int[] {(int) (at[0] + dx / l * far), (int) (at[1] + dz / l * far)}, yaw, (float) v[3], (int) v[2], false);
            // first inside, or on the square: the ground is there by the time of the wider view
            final double in = n.startsWith("72") ? l - 1 : ((String) v[0]).equals("shopping_mall") ? 31 - l : ((String) v[0]).equals("hospital") ? -8 : l * 0.35;
            SCENES.add(new Scene(n + "_in", n.startsWith("72") ? "time set 3000" : "time set 5000", new int[] {(int) (at[0] + dx / l * in), (int) (at[1] + dz / l * in)},
                ((String) v[0]).equals("shopping_mall") ? yaw + 90f : yaw, 6f, 2.7, false));
            SCENES.add(out);
        }
        final float[] at = m.nearestLandmark(dev.soulvoid.terravasta.core.terrain.Landmarks.kind("city_village"), cx, cz);
        if (at != null)
            SCENES.add(new Scene("72_village_street", "time set 14500", new int[] {(int) at[3], (int) at[4]}, (float) Math.toDegrees(Math.atan2(at[1] - at[4], at[3] - at[0])) , 4f, 4, false));
    }

    /** Who lives round the player: villagers and their trades, the beds and workplaces the game knows of. */
    private static void folkCheck(final String name) {
        final Minecraft mc = Minecraft.getInstance();
        final var server = mc.getSingleplayerServer();
        final net.minecraft.core.BlockPos at = mc.player.blockPosition();
        server.execute(() -> {
            final var lvl = server.overworld();
            final var box = new net.minecraft.world.phys.AABB(at).inflate(130, 90, 130);
            final java.util.Map<String, Integer> who = new java.util.TreeMap<>();
            int home = 0, stuck = 0;
            for (final var e : lvl.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, box)) {
                String k = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
                if (e instanceof net.minecraft.world.entity.npc.Villager v) {
                    k += v.isBaby() ? ":child" : ":" + v.getVillagerData().getProfession() + "/" + v.getVillagerData().getType();
                    if (v.getBrain().hasMemoryValue(net.minecraft.world.entity.ai.memory.MemoryModuleType.HOME))
                        home++;
                    if (v.isInWall())
                        stuck++;
                }
                who.merge(k, 1, Integer::sum);
            }
            final var poi = lvl.getPoiManager();
            LOG.info("[TV auto] folk {}: {} | {} with a bed, {} in a wall | known beds {}, workplaces {}, bells {} | village here {}", name, who, home, stuck,
                poi.getCountInRange(h -> h.is(net.minecraft.world.entity.ai.village.poi.PoiTypes.HOME), at, 130, net.minecraft.world.entity.ai.village.poi.PoiManager.Occupancy.ANY),
                poi.getCountInRange(h -> h.is(net.minecraft.tags.PoiTypeTags.ACQUIRABLE_JOB_SITE), at, 130, net.minecraft.world.entity.ai.village.poi.PoiManager.Occupancy.ANY),
                poi.getCountInRange(h -> h.is(net.minecraft.world.entity.ai.village.poi.PoiTypes.MEETING), at, 130, net.minecraft.world.entity.ai.village.poi.PoiManager.Occupancy.ANY),
                lvl.isVillage(at));
        });
    }

    /** 2.0 planet scenes: the nearest abandoned city (overview and street), a belt of each fault kind, a river. */
    private static void planPlanet(final TerrainModel m, final int sx, final int sz) {
        final long t0 = System.nanoTime();
        final float[][] cities = m.cities(sx, sz);
        float[] city = null;
        double bd = Double.MAX_VALUE;
        for (final float[] c : cities) {
            final double d = Math.hypot(c[0] - sx, c[1] - sz);
            if (d < bd) {
                bd = d;
                city = c;
            }
        }
        LOG.info("[TV auto] planet: {} cities on the spawn continent ({} ms)", cities.length, (System.nanoTime() - t0) / 1_000_000);
        if (city != null) {
            final int cx = (int) city[0], cz = (int) city[1], r = (int) city[2];
            LOG.info("[TV auto] nearest city at {},{} radius {} ground {}, {} blocks from spawn", cx, cz, r, (int) city[3], (int) bd);
            // /locate answers from the city list (its result shows in the log as a server message)
            SCENES.add(new Scene("21_locate", "locate structure terravasta:abandoned_city", new int[] {cx - r - 300, cz}, -90f, 16f, 280, false));
            SCENES.add(new Scene("22_city_overview", "time set 5000", new int[] {cx - r - 300, cz}, -90f, 16f, 280, false));
            SCENES.add(new Scene("23_city_low", "time set 6000", new int[] {cx - r / 2, cz + 5}, -90f, 6f, 45, false));
            SCENES.add(new Scene("23_downtown", "time set 6000", new int[] {cx - 1800, cz}, -90f, 14f, 330, false));
            SCENES.add(new Scene("23_from_above", "time set 6000", new int[] {cx - 200, cz + 300}, -90f, 60f, 420, false));
            SCENES.add(new Scene("23_whole_city", "time set 6000", new int[] {cx - r / 2, cz}, -90f, 35f, 4000, false));
            // the city from 4 km off: its towers and grey ground drawn by the far terrain
            SCENES.add(new Scene("27_city_far", "time set 6000", new int[] {cx - r - 4000, cz}, -90f, 6f, 260, false));
            // the farmstead nearest the city: yard, barn, silo and fields
            int[] farm = null;
            double fd = Double.MAX_VALUE;
            for (final int[] f : m.farms(cx, cz, 24_000)) {
                final double d = Math.hypot(f[0] - cx, f[1] - cz);
                if (d < fd) {
                    fd = d;
                    farm = f;
                }
            }
            if (farm != null) {
                LOG.info("[TV auto] nearest farm at {},{} size {}x{} ground {}", farm[0], farm[1], farm[2], farm[3], farm[4]);
                SCENES.add(new Scene("28_farm", "time set 6000", new int[] {farm[0] + farm[2] / 2, farm[1] - 30}, 0f, 35f, 40, false));
                SCENES.add(new Scene("28_farm_far", "time set 6000", new int[] {farm[0] - 900, farm[1] - 900}, -45f, 10f, 160, false));
            }
        } else {
            LOG.warn("[TV auto] no city on the spawn continent");
        }
        planCountry(m, sx, sz, cities);
        if (city != null)
            planPlaces(m, (int) city[0], (int) city[1]);
        // high above spawn, looking down: continents and climate belts at planet scale
        SCENES.add(new Scene("26_planet_view", "time set 6000", new int[] {sx, sz}, 0f, 80f, 20000, false));
        // where a network lake used to stand on a wall 1400 blocks above the land (2.0.1): now level ground
        SCENES.add(new Scene("29_old_lake_wall", "time set 6000", new int[] {1350723 - 700, -3192128}, -90f, 25f, 400, false));
        final int[][] kind = new int[6][];
        int[] river = null;
        int zones[] = new int[5], n = 0;
        for (int r = 0; r <= 60000; r += 800)
            for (int i = -r; i <= r; i += 800)
                for (int k = 0; k < 4; k++) {
                    if (r > 0 && Math.abs(i) == r && (k & 1) == 1) continue;
                    if (r == 0 && k > 0) continue;
                    final int x = sx + (k == 0 ? i : k == 1 ? r : k == 2 ? -i : -r);
                    final int z = sz + (k == 0 ? -r : k == 1 ? i : k == 2 ? r : -i);
                    final Column c = m.column(x, z);
                    if (c.elevation <= 0)
                        continue;
                    n++;
                    zones[Math.max(0, Math.min(4, c.zone))]++;
                    if (c.fault > 0 && c.fault < 6 && kind[c.fault] == null && c.faultDist < 4000)
                        kind[c.fault] = new int[] {x, z, (int) c.height};
                    if (river == null && (c.riverKind & 7) == 2)
                        river = new int[] {x, z};
                }
        LOG.info("[TV auto] planet land samples {}: zones tropical {} dry {} temperate {} continental {} polar {}", n, zones[0], zones[1],
            zones[2], zones[3], zones[4]);
        final String[] names = dev.soulvoid.terravasta.core.planet.Plates.KIND_NAMES;
        for (int k = 1; k < 6; k++) {
            if (kind[k] == null) {
                LOG.info("[TV auto] no {} fault within 60k", names[k]);
                continue;
            }
            LOG.info("[TV auto] {} fault at {},{} height {}", names[k], kind[k][0], kind[k][1], kind[k][2]);
            SCENES.add(new Scene("24_fault_" + names[k].replace("-slip", ""), "time set 4000", new int[] {kind[k][0] - 1800, kind[k][1]}, -90f,
                10f, 220, false));
        }
        if (river != null) {
            // the channel itself: the wettest column near the floodplain hit
            int[] best = river;
            for (int dz = -400; dz <= 400; dz += 8)
                for (int dx = -400; dx <= 400; dx += 8) {
                    final Column c = m.column(river[0] + dx, river[1] + dz);
                    if ((c.riverKind & 7) == 2 && c.lakeLevel > c.height) {
                        best = new int[] {river[0] + dx, river[1] + dz};
                        dz = 401;
                        break;
                    }
                }
            LOG.info("[TV auto] meandering river at {},{}", best[0], best[1]);
            SCENES.add(new Scene("25_river", "time set 5000", new int[] {best[0] - 200, best[1]}, -90f, 22f, 90, false));
        } else {
            LOG.info("[TV auto] no meandering river within 60k");
        }
    }

    /** 2.1 scenes: the spawn road, highway, junction, lone buildings, a fence, worn mountains, hills, a shaped city. */
    /** Looks at a mountain from the lowest ground five kilometres round it. */
    private static void rangeScene(final TerrainModel m, final String name, final int[] peak) {
        int bx = 0, bz = 0;
        float low = Float.MAX_VALUE;
        for (int k = 0; k < 24; k++) {
            final int x = peak[0] + (int) (5000 * Math.cos(k * Math.PI / 12)), z = peak[1] + (int) (5000 * Math.sin(k * Math.PI / 12));
            final float e = m.column(x, z).elevation;
            if (e > 5f && e < low) {
                low = e;
                bx = x;
                bz = z;
            }
        }
        LOG.info("[TV auto] {} seen from {},{} height {}", name, bx, bz, (int) low);
        SCENES.add(new Scene(name, "time set 3000", new int[] {bx, bz}, (float) Math.toDegrees(Math.atan2(-(peak[0] - bx), peak[1] - bz)), 0f, 90, false));
    }

    private static void planCountry(final TerrainModel m, final int sx, final int sz, final float[][] cities) {
        final Minecraft mc = Minecraft.getInstance();
        final var server = mc.getSingleplayerServer();
        final net.minecraft.core.BlockPos sp = server.overworld().getSharedSpawnPos();
        final float yaw = server.overworld().getSharedSpawnAngle();
        final Column at = m.column(mc.player.getBlockX(), mc.player.getBlockZ());
        LOG.info("[TV auto] first spawn: player {} yaw {} on {} (road class {}, city {}); world spawn {} angle {}; spawn radius {}", mc.player.blockPosition(),
            (int) mc.player.getYRot(), mc.level.getBlockState(mc.player.blockPosition().below()).getBlock().getDescriptionId(), at.roadClass, at.city, sp, (int) yaw,
            server.overworld().getGameRules().getInt(net.minecraft.world.level.GameRules.RULE_SPAWN_RADIUS));
        SCENES.add(new Scene("50_spawn", "time set 5000", new int[] {sp.getX(), sp.getZ()}, yaw, 6f, 2, false));
        SCENES.add(new Scene("51_highway", "time set 5000", new int[] {sp.getX(), sp.getZ()}, yaw + 180f, 24f, 45, false));
        SCENES.add(new Scene("52_roads_far", "time set 6000", new int[] {sp.getX(), sp.getZ()}, yaw + 180f, 20f, 420, false));
        // the nearest lone building of each kind, seen from the front
        final int[][] best = new int[16][];
        for (final int[] b : m.buildings(sx, sz, 24_000))
            if (best[b[3]] == null || Math.hypot(b[0] - sx, b[1] - sz) < Math.hypot(best[b[3]][0] - sx, best[b[3]][1] - sz))
                best[b[3]] = b;
        for (final int[] b : best) {
            if (b == null)
                continue;
            final String name = TerrainModel.buildingName(b[3]);
            final int fx = b[4] == 1 ? -1 : b[4] == 3 ? 1 : 0, fz = b[4] == 0 ? 1 : b[4] == 2 ? -1 : 0;
            LOG.info("[TV auto] nearest {} at {},{} ground {} facing {},{}", name, b[0], b[1], b[2], fx, fz);
            // from the front and a little to the side
            final int x = b[0] + fx * 24 + fz * 10, z = b[1] + fz * 24 - fx * 10;
            SCENES.add(new Scene("53_" + name.replace(' ', '_').replace('-', '_'), "time set 6000", new int[] {x, z},
                (float) Math.toDegrees(Math.atan2(-(b[0] - x), b[1] - z)), 22f, 14, false));
        }
        // where a road crosses a river
        for (final int[] b : m.bridges(sx, sz, 16_000)) {
            LOG.info("[TV auto] bridge at {},{}", b[0], b[1]);
            SCENES.add(new Scene("59_bridge", "time set 4500", new int[] {b[0] - 60, b[1] - 60}, -45f, 30f, 45, false));
            break;
        }
        // a stretch of old fence in open country
        final int[] fence = new int[3];
        search:
        for (int r = 4; r < 160; r++)
            for (int i = -r; i <= r; i++)
                for (int k = 0; k < 4; k++) {
                    final int cx = (sx >> 4) + (k == 0 ? i : k == 1 ? r : k == 2 ? -i : -r), cz = (sz >> 4) + (k == 0 ? -r : k == 1 ? i : k == 2 ? r : -i);
                    fence[2] = 0;
                    m.ruins(cx << 4, cz << 4, (x, y, z, code) -> {
                        final int id = dev.soulvoid.terravasta.core.terrain.Mat.id(code);
                        final Column c = id == dev.soulvoid.terravasta.core.terrain.Mat.OAK_FENCE || id == dev.soulvoid.terravasta.core.terrain.Mat.SPRUCE_FENCE ? m.column(x, z) : null;
                        if (c != null && c.farm == 0 && c.site == 0 && c.roadClass == 0 && c.city == 0) {
                            fence[0] = x;
                            fence[1] = z;
                            fence[2]++;
                        }
                    });
                    if (fence[2] >= 14)
                        break search;
                }
        if (fence[2] >= 14) {
            LOG.info("[TV auto] fence at {},{}", fence[0], fence[1]);
            SCENES.add(new Scene("54_fence", "time set 6000", new int[] {fence[0] - 14, fence[1] - 14}, -45f, 26f, 16, false));
        } else
            LOG.warn("[TV auto] no fence found");
        // mountains on a young and on a very old dead fault
        int[] young = null, mid = null, old = null, low = null;
        for (int r = 4000; r <= 160_000 && (young == null || mid == null || old == null || low == null); r += 1000)
            for (int i = -r; i <= r; i += 1000)
                for (int k = 0; k < 4; k++) {
                    final int x = sx + (k == 0 ? i : k == 1 ? r : k == 2 ? -i : -r), z = sz + (k == 0 ? -r : k == 1 ? i : k == 2 ? r : -i);
                    final Column c = m.column(x, z);
                    if (c.elevation > 20 && c.oldFault != 0 && c.oldFaultDist < 2500 && c.faultDist > 20_000) {
                        if (young == null && c.oldFaultAge < 160f && c.elevation > 700)
                            young = new int[] {x, z, (int) c.oldFaultAge, (int) c.elevation};
                        if (mid == null && c.oldFaultAge > 300f && c.oldFaultAge < 700f && c.elevation > 1100)
                            mid = new int[] {x, z, (int) c.oldFaultAge, (int) c.elevation};
                        if (old == null && c.oldFaultAge > 700f && c.elevation > 800)
                            old = new int[] {x, z, (int) c.oldFaultAge, (int) c.elevation};
                    }
                    if (low == null && c.elevation > 20 && c.elevation < 250 && c.faultDist > 20_000 && c.oldFaultDist > 20_000 && c.mountain < 0.1f)
                        low = new int[] {x, z};
                }
        if (young != null) {
            LOG.info("[TV auto] young dead fault at {},{}: {} million years, height {}", young[0], young[1], young[2], young[3]);
            rangeScene(m, "55_fault_young", young);
        }
        if (old != null) {
            LOG.info("[TV auto] old dead fault at {},{}: {} million years, height {}", old[0], old[1], old[2], old[3]);
            rangeScene(m, "55_fault_old", old);
        }
        if (mid != null) {
            LOG.info("[TV auto] middle-aged dead fault at {},{}: {} million years, height {}", mid[0], mid[1], mid[2], mid[3]);
            rangeScene(m, "55_fault_mid", mid);
        }
        if (low != null)
            {
            SCENES.add(new Scene("56_hills", "time set 1200", low, -60f, 8f, 35, false));
            SCENES.add(new Scene("56_hills_b", "time set 1200", new int[] {low[0] + 1500, low[1] + 900}, 120f, 8f, 35, false));
        }
        java.util.Arrays.sort(cities, java.util.Comparator.comparingDouble(c -> Math.hypot(c[0] - sx, c[1] - sz)));
        // a city that is anything but round, from high above
        for (final float[] c : cities) {
            final String shape = m.cityShape((int) c[0], (int) c[1]);
            if ("crescent".equals(shape) || "star".equals(shape) || "L".equals(shape)) {
                LOG.info("[TV auto] {} city at {},{}", shape, (int) c[0], (int) c[1]);
                SCENES.add(new Scene("57_city_" + shape, "time set 6000", new int[] {(int) c[0] - 900, (int) c[1]}, -90f, 52f, 1300, false));
                break;
            }
        }
        // inside the nearest city: do its chests hold anything?
        SCENES.add(new Scene("58_loot", "time set 6000", new int[] {(int) cities[0][0], (int) cities[0][1]}, 0f, 20f, 60, false));
        planRegions(m, sx, sz);
    }

    /** 2.2 scenes: the nearest of each kind of region, a small town, side roads, a tunnel. */
    private static void planRegions(final TerrainModel m, final int sx, final int sz) {
        final var rg = m.planet().regions;
        final var o = new dev.soulvoid.terravasta.core.planet.Regions.Out();
        for (int kind = 1; kind < dev.soulvoid.terravasta.core.planet.Regions.KINDS; kind++) {
            int[] at = null, sea = null;
            final int around = 5_000;
            for (int r = 4_000; r <= 700_000 && (at == null || kind == 3 && sea == null); r += 4_000)
                for (int i = -r; i <= r; i += 4_000)
                    for (int k = 0; k < 4; k++) {
                        if (at != null && (kind != 3 || sea != null))
                            continue;
                        final int x = sx + (k == 0 ? i : k == 1 ? r : k == 2 ? -i : -r), z = sz + (k == 0 ? -r : k == 1 ? i : k == 2 ? r : -i);
                        rg.apply(x, z, o);
                        if (o.main != kind || o.w[kind] < 0.95f || m.planet().continents.nearest(x, z) < 0)
                            continue;
                        boolean all = true;
                        for (int d = 0; d < 4 && all; d++) {
                            rg.apply(x + (d == 0 ? around : d == 1 ? -around : 0), z + (d == 2 ? around : d == 3 ? -around : 0), o);
                            all = o.main == kind;
                        }
                        if (!all)
                            continue;
                        final Column c = m.column(x, z);
                        if (kind == 3 && sea == null && c.elevation < -20f && c.elevation > -200f) {
                            // an arm of the sea with high walls close by on two sides
                            int walls = 0;
                            for (int d = 0; d < 8; d++)
                                for (int q = 300; q <= 1_200; q += 300)
                                    if (m.column(x + (int) (q * Math.cos(d * Math.PI / 4)), z + (int) (q * Math.sin(d * Math.PI / 4))).elevation > 350f) {
                                        walls++;
                                        break;
                                    }
                            if (walls >= 3)
                                sea = new int[] {x, z};
                        }
                        if (at == null && c.elevation > (kind == 3 ? 5f : 20f) && c.elevation < (kind == 3 ? 160f : 900f) && c.faultDist > 20_000 && c.riverKind == 0)
                            at = new int[] {x, z};
                    }
            final String name = new String[] {"", "60_plains", "64_highlands", "61_fjord", "65_tableland"}[kind];
            for (int q = 0; q < 2; q++) {
                final int[] p = q == 0 ? at : sea;
                if (p == null)
                    continue;
                final String n = q == 0 ? name : name + "_sea";
                LOG.info("[TV auto] {} at {},{} height {}", n, p[0], p[1], (int) m.column(p[0], p[1]).height);
                SCENES.add(new Scene(n, "time set 3000", p, 40f, 4f, kind == 3 ? 60 : 30, false));
                SCENES.add(new Scene(n + "_high", "time set 5000", p, 40f, 18f, kind == 3 ? 1100 : 500, false));
            }
        }
        // the nearest small town with more than a handful of blocks: along its street, from above, from afar
        int[] town = null;
        for (final int[] t : m.towns(sx, sz, 40_000))
            if (t[4] >= 5 && (town == null || Math.hypot(t[0] - sx, t[1] - sz) < Math.hypot(town[0] - sx, town[1] - sz)))
                town = t;
        if (town != null) {
            LOG.info("[TV auto] town at {},{} ground {} reach {} blocks {}", town[0], town[1], town[2], town[3], town[4]);
            SCENES.add(new Scene("62_town_street", "time set 5000", new int[] {town[0], town[1]}, 40f, 8f, 5, false));
            SCENES.add(new Scene("62_town_above", "time set 6000", new int[] {town[0] - 220, town[1] - 220}, -45f, 30f, 170, false));
            SCENES.add(new Scene("62_town_far", "time set 6000", new int[] {town[0] - 1_300, town[1] - 1_300}, -45f, 10f, 260, false));
            SCENES.add(new Scene("66_side_roads", "time set 6000", new int[] {town[0] - 1_300, town[1]}, -90f, 28f, 620, false));
        }
        // the nearest tunnel: its mouth and the inside
        int[] tun = null;
        for (final int[] t : m.tunnels(sx, sz, 60_000))
            if (tun == null || Math.hypot(t[0] - sx, t[1] - sz) < Math.hypot(tun[0] - sx, tun[1] - sz))
                tun = t;
        if (tun != null) {
            LOG.info("[TV auto] tunnel at {},{} road {} leading {},{}", tun[0], tun[1], tun[2], tun[3], tun[4]);
            final float yaw = (float) Math.toDegrees(Math.atan2(-tun[3], tun[4]));
            final int[] out = {tun[0] - tun[3] * 55 / 100, tun[1] - tun[4] * 55 / 100}, in = {tun[0] + tun[3] * 45 / 100, tun[1] + tun[4] * 45 / 100};
            SCENES.add(new Scene("63_tunnel_mouth", "time set 5000", out, yaw, 6f, 9, false));
            // the nearest lantern that still hangs, seen from below
            final int[] lamp = {0, 0, 0, Integer.MAX_VALUE};
            for (int r = 0; r < 60 && lamp[3] == Integer.MAX_VALUE; r++)
                for (int i = -r; i <= r; i++)
                    for (int k = -r; k <= r; k += Math.abs(i) == r ? 1 : Math.max(1, 2 * r))
                        m.ruins((in[0] >> 4) + i << 4, (in[1] >> 4) + k << 4, (x, y, z, code) -> {
                            final int d = Math.abs(x - in[0]) + Math.abs(z - in[1]);
                            if (dev.soulvoid.terravasta.core.terrain.Mat.id(code) == dev.soulvoid.terravasta.core.terrain.Mat.LANTERN && d < lamp[3]) {
                                lamp[0] = x;
                                lamp[1] = y;
                                lamp[2] = z;
                                lamp[3] = d;
                            }
                        });
            LOG.info("[TV auto] lantern at {},{},{}", lamp[0], lamp[1], lamp[2]);
            if (lamp[3] < Integer.MAX_VALUE) {
                final int[] at = {lamp[0] + 1, lamp[2] + 1};
                for (int q = 0; q < 4; q++)
                    SCENES.add(new Scene("63_tunnel_lamp_" + q, "time set 5000", at, 45f + 90f * q, 5f, lamp[1] - 3.5 - Math.max(m.column(at[0], at[1]).height, 63), false));
            }
        }
    }

    /** Counts the chests and barrels around the player that still carry a loot table, and opens a few. */
    private static void lootCheck(final String name) {
        final Minecraft mc = Minecraft.getInstance();
        final var server = mc.getSingleplayerServer();
        final int px = mc.player.getBlockX() >> 4, pz = mc.player.getBlockZ() >> 4;
        server.execute(() -> {
            final var lvl = server.overworld();
            int with = 0, bare = 0, opened = 0, empty = 0;
            final java.util.Map<String, Integer> tables = new java.util.TreeMap<>();
            for (int dx = -7; dx <= 7; dx++)
                for (int dz = -7; dz <= 7; dz++) {
                    final var c = lvl.getChunkSource().getChunkNow(px + dx, pz + dz);
                    if (c == null)
                        continue;
                    for (final var be : new ArrayList<>(c.getBlockEntities().values()))
                        if (be instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity box) {
                            final var table = box.getLootTable();
                            if (table == null) {
                                bare++;
                                continue;
                            }
                            with++;
                            tables.merge(table.location().toString(), 1, Integer::sum);
                            if (opened < 6) {
                                opened++;
                                box.unpackLootTable(null);
                                final StringBuilder in = new StringBuilder();
                                for (int i = 0; i < box.getContainerSize(); i++)
                                    if (!box.getItem(i).isEmpty())
                                        in.append(' ').append(box.getItem(i));
                                if (in.isEmpty())
                                    empty++;
                                LOG.info("[TV auto] {} {} at {}:{}", box.getBlockState().getBlock().getDescriptionId(), table.location(), box.getBlockPos().toShortString(), in);
                            }
                        }
                }
            LOG.info("[TV auto] loot {}: {} chests and barrels with a loot table {}, {} without, {} opened, {} of them empty", name, with, tables, bare, opened, empty);
        });
    }

    /** 1.6 scenes: coast, island, lake, the five mountain kinds, and the ocean at four depths. */
    private static void planContinental(final TerrainModel m, final int sx, final int sz) {
        int[] coast = null, island = null, lake = null, volcano = null, deep = null;
        final int[][] kind = new int[5][];
        float deepest = 1e9f;
        int land = 0, n = 0, lakes = 0;
        final long t0 = System.nanoTime();
        for (int r = 0; r <= 120000; r += 1500)
            for (int i = -r; i <= r; i += 1500)
                for (int k = 0; k < 4; k++) {
                    if (r > 0 && Math.abs(i) == r && (k & 1) == 1) continue; // corners once
                    final int x = sx + (k == 0 ? i : k == 1 ? r : k == 2 ? -i : -r);
                    final int z = sz + (k == 0 ? -r : k == 1 ? i : k == 2 ? r : -i);
                    if (r == 0 && k > 0) continue;
                    final Column c = m.column(x, z);
                    n++;
                    if (c.height > 63) land++;
                    if (!Float.isNaN(c.lakeLevel)) { lakes++; if (lake == null && c.height < c.lakeLevel - 2) lake = new int[] {x, z}; }
                    if (coast == null && c.height > 64 && c.height < 70 && c.continent > 0) coast = new int[] {x, z};
                    if (island == null && c.continent < -0.03f && c.height > 66) island = new int[] {x, z};
                    if (c.rock == 5 && c.rockWeight > 0.9f && volcano == null) volcano = new int[] {x, z};
                    if (c.rock >= 1 && c.rock <= 4 && c.rockWeight > 0.6f && c.height > 400 && kind[c.rock] == null) kind[c.rock] = new int[] {x, z};
                    if (c.height < deepest) { deepest = c.height; deep = new int[] {x, z}; }
                }
        LOG.info("[TV auto] continental survey: {} columns in {} ms, land {}%, lake columns {}, deepest floor y {}; coast {} island {} lake {} volcano {} fold {} fault {} dome {} plateau {}",
            n, (System.nanoTime() - t0) / 1_000_000, 100 * land / Math.max(1, n), lakes, (int) deepest, str(coast), str(island), str(lake), str(volcano),
            str(kind[1]), str(kind[2]), str(kind[3]), str(kind[4]));
        if (coast != null)
            SCENES.add(new Scene("30_coastline", "time set 6000", new int[] {coast[0] - 1500, coast[1]}, -90f, 35f, 1500, false));
        if (island != null)
            SCENES.add(new Scene("31_island", "time set 6000", new int[] {island[0] - 600, island[1]}, -90f, 8f, 60, false));
        if (lake != null) {
            // stand back from the shore, a little above the water
            SCENES.add(new Scene("32_lake", "time set 6000", new int[] {lake[0] - 250, lake[1]}, -90f, 10f, 40, false));
            final Column lc = m.column(lake[0], lake[1]);
            LOG.info("[TV auto] lake at {},{}: level {} bed {}", lake[0], lake[1], lc.lakeLevel, lc.height);
        }
        if (volcano != null)
            SCENES.add(new Scene("33_volcano", "time set 6000", new int[] {volcano[0] - 4000, volcano[1]}, -90f, 4f, 400, false));
        final String[] names = {null, "34_fold", "35_fault", "36_dome", "37_plateau"};
        for (int k = 1; k <= 4; k++)
            if (kind[k] != null)
                SCENES.add(new Scene(names[k], "time set 6000", new int[] {kind[k][0] - 3000, kind[k][1]}, -90f, 6f, 300, false));
        if (deep != null && deepest < 63 - 200) {
            final int floor = (int) deepest;
            final int[] depths = {20, 150, 500, 1100};
            final String[] ids = {"38", "39", "40", "41"};
            for (int i = 0; i < 4; i++)
                if (63 - depths[i] > floor + 4)
                    SCENES.add(new Scene(ids[i] + "_underwater_" + depths[i], "time set 6000", deep, -90f, -5f, -depths[i], false));
        }
        SCENES.add(new Scene("42_mines", "time set 6000", coast != null ? coast : new int[] {sx, sz}, -90f, 20f, 3, false));
    }

    private static String str(final int[] p) {
        return p == null ? "none" : p[0] + "," + p[1];
    }

    /** Mineshaft starts in the chunks around the player: how deep they reach (the 1.6 deep mineshafts). */
    private static void mineLog(final net.minecraft.server.level.ServerLevel level, final int px, final int pz) {
        final StringBuilder sb = new StringBuilder();
        int count = 0, deepest = Integer.MAX_VALUE;
        for (int dx = -10; dx <= 10; dx++)
            for (int dz = -10; dz <= 10; dz++) {
                final var ch = level.getChunkSource().getChunkNow((px >> 4) + dx, (pz >> 4) + dz);
                if (ch == null) continue;
                for (final var e : ch.getAllStarts().entrySet()) {
                    final var key = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).getKey(e.getKey());
                    if (key == null || !key.getPath().contains("mineshaft") || !e.getValue().isValid()) continue;
                    final var bb = e.getValue().getBoundingBox();
                    count++;
                    deepest = Math.min(deepest, bb.minY());
                    if (sb.length() < 600) sb.append(' ').append(key.getPath()).append('@').append(bb.minY()).append("..").append(bb.maxY());
                }
            }
        LOG.info("[TV auto] mineshafts within 10 chunks: {} starts, deepest y {}{}", count, count == 0 ? "-" : String.valueOf(deepest), sb);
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
        final dev.soulvoid.terravasta.core.terrain.Column col0 = m.column(s.where[0], s.where[1]);
        final float h = Math.max(col0.height, 63);
        if (s.name.startsWith("2")) {
            // city diagnosis: the client model, the server model and the generated blocks at the scene's spot
            final var server = mc.getSingleplayerServer();
            final TerrainModel sm = server == null ? null : dev.soulvoid.terravasta.worldgen.TerraWorlds.model(server.overworld());
            final var sc = sm == null ? null : sm.column(s.where[0], s.where[1]);
            LOG.info("[TV auto] spot {}: seed {} client model {} (same as server {}) height {} city {} road {} continent {} | server height {} city {} continent {}",
                s.name, m.seed, System.identityHashCode(m), sm == m, col0.height, col0.city, col0.road, col0.continentId,
                sc == null ? -1 : sc.height, sc == null ? -1 : sc.city, sc == null ? -1 : sc.continentId);
        }
        final double y = Math.min(net.minecraft.client.Minecraft.getInstance().level.getMaxBuildHeight() - 20, h + s.above);
        Config.SPOOKY.set(s.spooky);
        cmd(s.setup);
        cmd(String.format(java.util.Locale.ROOT, "tp @p %d %.1f %d %.1f %.1f", s.where[0], y, s.where[1], s.yaw, s.pitch));
        mc.player.getAbilities().flying = true;
        frames = 0;
        frameNanos = 0;
        lastFrame = 0;
        worstFrame = 0;
        spikes = 0;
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

    /**
     * Every chunk in render distance, below the surface where the model says solid rock: does the server have it, does
     * the client have it, and do both hold rock there.
     */
    /** With Sodium installed: is the surface section of every chunk in view drawn? (holes = chunks that are not) */
    private static void renderCheck(final String name) {
        final Minecraft mc = Minecraft.getInstance();
        final Object sodium;
        final java.lang.reflect.Method ready;
        try {
            final Class<?> c = Class.forName("net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer");
            sodium = c.getMethod("instanceNullable").invoke(null);
            ready = c.getMethod("isSectionReady", int.class, int.class, int.class);
        } catch (final ReflectiveOperationException e) {
            LOG.info("[TV auto] render {}: no Sodium", name);
            return;
        }
        if (sodium == null) return;
        final int pcx = mc.player.getBlockX() >> 4, pcz = mc.player.getBlockZ() >> 4;
        final int r = mc.options.getEffectiveRenderDistance() - 2;
        final TerrainModel tm = TvClientState.model(mc.level.dimension().location());
        int n = 0, notReady = 0;
        final StringBuilder bad = new StringBuilder();
        // only the chunks in front of the camera (looking towards +x): Sodium does not build what it cannot see
        for (int dx = 2; dx <= r; dx++)
            for (int dz = -dx / 2; dz <= dx / 2; dz++) {
                final int cx = pcx + dx, cz = pcz + dz;
                final int sy = ((int) tm.height(cx * 16 + 8, cz * 16 + 8)) >> 4;
                n++;
                try {
                    if (!(boolean) ready.invoke(sodium, cx, sy, cz)) {
                        notReady++;
                        if (bad.length() < 900) {
                            final var lc = mc.level.getChunkSource().getChunk(cx, cz, false);
                            bad.append(' ').append(cx).append(',').append(sy).append(',').append(cz).append(lc == null ? ":nodata" : ":data");
                        }
                    }
                } catch (final ReflectiveOperationException e) {
                    LOG.info("[TV auto] render {}: {}", name, e);
                    return;
                }
            }
        LOG.info("[TV auto] render {}: {} surface sections, not drawn {} |{}", name, n, notReady, bad);
    }

    private static void chunkCheck(final String name) {
        final Minecraft mc = Minecraft.getInstance();
        final int pcx = mc.player.getBlockX() >> 4, pcz = mc.player.getBlockZ() >> 4;
        final int r = mc.options.getEffectiveRenderDistance() - 1;
        final net.minecraft.server.level.ServerLevel sl = mc.getSingleplayerServer().getLevel(mc.level.dimension());
        final TerrainModel tm = dev.soulvoid.terravasta.worldgen.TerraWorlds.model(sl);
        final java.util.List<int[]> samples = new java.util.ArrayList<>(); // cx, cz, x, y, z
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++) {
                final int cx = pcx + dx, cz = pcz + dz;
                for (int k = 0; k < 4; k++) {
                    final int x = cx * 16 + 3 + 3 * k, z = cz * 16 + 12 - 3 * k;
                    final int top = (int) tm.height(x, z);
                    for (final int y : new int[] {top - 12, top - 40, top - 120})
                        if (tm.density(x, y, z) > 1.0)
                            samples.add(new int[] {cx, cz, x, y, z});
                }
            }
        // client side first, on this thread
        final java.util.Map<Long, int[]> client = new java.util.HashMap<>(); // key -> {expected, solid, present}
        for (final int[] s : samples) {
            final long key = ((long) s[0] << 32) | (s[1] & 0xffffffffL);
            final int[] e = client.computeIfAbsent(key, k -> new int[3]);
            e[0]++;
            final net.minecraft.world.level.chunk.LevelChunk c = mc.level.getChunkSource().getChunk(s[0], s[1], false);
            if (c != null) {
                e[2] = 1;
                if (!c.getBlockState(new net.minecraft.core.BlockPos(s[2], s[3], s[4])).isAir()) e[1]++;
            }
        }
        String calc;
        try {
            final java.lang.reflect.Field f = net.minecraft.client.multiplayer.ClientPacketListener.class.getDeclaredField("chunkBatchSizeCalculator");
            f.setAccessible(true);
            calc = fields(f.get(mc.getConnection()), "aggregatedNanosPerChunk", "oldSamplesWeight", "batchStartTime");
        } catch (final ReflectiveOperationException e) {
            calc = "?";
        }
        LOG.info("[TV auto] client calc {}: {}", name, calc);
        mc.getSingleplayerServer().execute(() -> {
            int chunks = 0, srvMissing = 0, srvEmpty = 0, cliMissing = 0, cliEmpty = 0, bothOk = 0;
            final StringBuilder bad = new StringBuilder();
            final java.util.Map<Long, Integer> server = new java.util.HashMap<>();
            for (final int[] s : samples) {
                final net.minecraft.world.level.chunk.LevelChunk c = sl.getChunkSource().getChunkNow(s[0], s[1]);
                final long key = ((long) s[0] << 32) | (s[1] & 0xffffffffL);
                server.merge(key, c == null ? -100000 : c.getBlockState(new net.minecraft.core.BlockPos(s[2], s[3], s[4])).isAir() ? 0 : 1, Integer::sum);
            }
            for (final var en : client.entrySet()) {
                chunks++;
                final int[] e = en.getValue();
                final int srv = server.getOrDefault(en.getKey(), 0);
                final int cx = (int) (en.getKey() >> 32), cz = (int) (long) en.getKey().intValue();
                String what = null;
                if (srv < 0) { srvMissing++; what = "srv-missing"; }
                else if (srv * 2 < e[0]) { srvEmpty++; what = "srv-empty " + srv + "/" + e[0]; }
                else if (e[2] == 0) {
                    cliMissing++;
                    final net.minecraft.server.level.ServerPlayer sp = mc.getSingleplayerServer().getPlayerList().getPlayers().get(0);
                    what = "cli-missing(view " + sp.getChunkTrackingView().contains(cx, cz) + " pending "
                        + sp.connection.chunkSender.isPending(dev.soulvoid.terravasta.Mc.packChunk(cx, cz)) + " trace "
                        + TRACE.getOrDefault(en.getKey(), new StringBuilder()).toString().trim() + holderInfo(sl, cx, cz) + ")";
                }
                else if (e[1] * 2 < e[0]) { cliEmpty++; what = "cli-empty " + e[1] + "/" + e[0]; }
                else bothOk++;
                if (what != null && bad.length() < 3000)
                    bad.append(' ').append(cx).append(',').append(cz).append(':').append(what);
            }
            final var sender = mc.getSingleplayerServer().getPlayerList().getPlayers().get(0).connection.chunkSender;
            String gate = "?";
            try {
                final java.lang.reflect.Field pf = sender.getClass().getDeclaredField("pendingChunks");
                pf.setAccessible(true);
                final it.unimi.dsi.fastutil.longs.LongSet pend = (it.unimi.dsi.fastutil.longs.LongSet) pf.get(sender);
                final java.lang.reflect.Method vis = net.minecraft.server.level.ChunkMap.class.getDeclaredMethod("getVisibleChunkIfPresent", long.class);
                vis.setAccessible(true);
                int ready = 0, waitLight = 0, notTicking = 0;
                for (final long p : pend.toLongArray()) {
                    final net.minecraft.server.level.ChunkHolder h = (net.minecraft.server.level.ChunkHolder) vis.invoke(sl.getChunkSource().chunkMap, p);
                    if (h == null || h.getTickingChunk() == null) notTicking++;

                    else if (h.getSendSyncFuture().isDone()) ready++;



                    else waitLight++;
                }
                final java.lang.reflect.Field lt = net.minecraft.server.level.ThreadedLevelLightEngine.class.getDeclaredField("lightTasks");
                lt.setAccessible(true);
                gate = "pending " + pend.size() + " (ready " + ready + ", waiting for light " + waitLight + ", not ticking " + notTicking
                    + "), light tasks queued " + ((java.util.List<?>) lt.get(sl.getChunkSource().getLightEngine())).size();
            } catch (final ReflectiveOperationException e) {
                gate = "? " + e;
            }
            // this runs inside whatever the server thread is doing: a tick, or a blocking wait that stops ticks
            final StringBuilder stack = new StringBuilder();
            for (final StackTraceElement el : Thread.currentThread().getStackTrace())
                if (!el.getClassName().startsWith("java.") && !el.getClassName().startsWith("jdk.") && !el.getClassName().contains("AutoTestClient"))
                    stack.append("\n    at ").append(el);
            LOG.info("[TV auto] server thread {} (tick {}):{}", name, mc.getSingleplayerServer().getTickCount(), stack);
            LOG.info("[TV auto] sender {}: {} {}", name, gate, fields(sender,
                "unacknowledgedBatches", "maxUnacknowledgedBatches", "desiredChunksPerTick", "batchQuota"));
            LOG.info("[TV auto] steps {}: {}", name, steps(sl));
            LOG.info("[TV auto] chunks {}: {} checked, ok {}, server missing {}, server empty {}, client missing {}, client empty {} |{}",
                name, chunks, bothOk, srvMissing, srvEmpty, cliMissing, cliEmpty, bad);
        });
    }

    private static String fields(final Object o, final String... names) {
        final StringBuilder b = new StringBuilder();
        for (final String n : names)
            try {
                final java.lang.reflect.Field f = o.getClass().getDeclaredField(n);
                f.setAccessible(true);
                b.append(n).append('=').append(f.get(o)).append(' ');
            } catch (final ReflectiveOperationException e) {
                b.append(n).append("=? ");
            }
        return b.toString();
    }

    /** Server chunk holder state: ticket level, full status, tickets (dev runtime uses Mojang names). */
    private static String holderInfo(final net.minecraft.server.level.ServerLevel sl, final int cx, final int cz) {
        try {
            final var cm = sl.getChunkSource().chunkMap;
            final java.lang.reflect.Method vis = net.minecraft.server.level.ChunkMap.class.getDeclaredMethod("getVisibleChunkIfPresent", long.class);
            vis.setAccessible(true);
            final net.minecraft.server.level.ChunkHolder h = (net.minecraft.server.level.ChunkHolder) vis.invoke(cm, dev.soulvoid.terravasta.Mc.packChunk(cx, cz));
            final java.lang.reflect.Method dm = net.minecraft.server.level.ChunkMap.class.getDeclaredMethod("getDistanceManager");
            dm.setAccessible(true);
            final net.minecraft.server.level.DistanceManager d = (net.minecraft.server.level.DistanceManager) dm.invoke(cm);
            final java.lang.reflect.Method td = net.minecraft.server.level.DistanceManager.class.getDeclaredMethod("getTicketDebugString", long.class);
            td.setAccessible(true);
            return " level " + (h == null ? "none" : h.getTicketLevel() + " " + h.getFullStatus())
                + " tickets " + td.invoke(d, dev.soulvoid.terravasta.Mc.packChunk(cx, cz));
        } catch (final ReflectiveOperationException e) {
            return " holder ?" + e;
        }
    }

    /** How far every chunk the server holds has come, and those whose next step was begun but is not done. */
    private static String steps(final net.minecraft.server.level.ServerLevel sl) {
        try {
            final java.lang.reflect.Field mf = net.minecraft.server.level.ChunkMap.class.getDeclaredField("updatingChunkMap");
            mf.setAccessible(true);
            final Class<?> g = net.minecraft.server.level.GenerationChunkHolder.class;
            final java.lang.reflect.Field started = g.getDeclaredField("startedWork"), refs = g.getDeclaredField("generationRefCount"), task = g.getDeclaredField("task");
            started.setAccessible(true);
            refs.setAccessible(true);
            task.setAccessible(true);
            final java.util.Map<String, Integer> count = new java.util.TreeMap<>();
            final StringBuilder open = new StringBuilder();
            for (final Object o : ((it.unimi.dsi.fastutil.longs.Long2ObjectMap<?>) mf.get(sl.getChunkSource().chunkMap)).values()) {
                final net.minecraft.server.level.ChunkHolder h = (net.minecraft.server.level.ChunkHolder) o;
                final Object st = ((java.util.concurrent.atomic.AtomicReference<?>) started.get(h)).get(), have = h.getLatestStatus();
                final Object t = ((java.util.concurrent.atomic.AtomicReference<?>) task.get(h)).get();
                final int rc = ((java.util.concurrent.atomic.AtomicInteger) refs.get(h)).get();
                count.merge((h.getTicketLevel() > 45 ? "dropped " : "") + have + "<" + st + (t != null ? " task" : "") + (rc > 0 ? " used" : ""), 1, Integer::sum);
                if (st != have && open.length() < 1500)
                    open.append(' ').append(h.getPos()).append(have).append('<').append(st).append(" L").append(h.getTicketLevel());
            }
            return count + " | begun:" + open;
        } catch (final ReflectiveOperationException e) {
            return "? " + e;
        }
    }

    private static boolean watchdog;

    /** Logs the server thread's stack whenever one server tick runs longer than a second (at most every 2 s). */
    private static void startWatchdog() {
        if (watchdog)
            return;
        watchdog = true;
        final Thread t = new Thread(() -> {
            int lastTick = -1;
            long since = System.nanoTime(), lastLog = 0;
            while (true) {
                try { Thread.sleep(250); } catch (final InterruptedException e) { return; }
                final MinecraftServer s = Minecraft.getInstance().getSingleplayerServer();
                if (s == null)
                    continue;
                final int tick = s.getTickCount();
                final long now = System.nanoTime();
                if (tick != lastTick) { lastTick = tick; since = now; continue; }
                if (now - since > 1_000_000_000L && now - lastLog > 2_000_000_000L) {
                    lastLog = now;
                    for (final var e : Thread.getAllStackTraces().entrySet())
                        if (e.getKey().getName().equals("Server thread")) {
                            final StringBuilder b = new StringBuilder();
                            int n = 0;
                            for (final StackTraceElement el : e.getValue())
                                if (n++ < 40) b.append("\n    at ").append(el);
                            LOG.info("[TV auto] slow tick {} ({} ms so far, scene tick {}):{}", tick, (now - since) / 1_000_000, sceneTick, b);
                        }
                }
            }
        }, "TV tick watchdog");
        t.setDaemon(true);
        t.start();
    }

    private static final java.util.Map<Long, StringBuilder> TRACE = new java.util.concurrent.ConcurrentHashMap<>();

    /** Chunk events with the client tick they happened at (see AutoTestNeoForge). */
    public static void trace(final int cx, final int cz, final String what) {
        if (!ON)
            return;
        final StringBuilder b = TRACE.computeIfAbsent(((long) cx << 32) | (cz & 0xffffffffL), k -> new StringBuilder());
        synchronized (b) {
            if (b.length() < 200)
                b.append(what).append('@').append(sceneTick).append(' ');
        }
    }

    static void shot(final String name) {
        final Minecraft mc = Minecraft.getInstance();



        Screenshot.grab(mc.gameDirectory, name + ".png", dev.soulvoid.terravasta.client.ClientMc.mainTarget(), c -> LOG.info("[TV auto] screenshot {}", name));

    }

    /** Ring 0 heights from the GPU against the CPU model at the same cells. */
    /** Ores in the 3x3 chunks under the player, down to 400 blocks below the surface (server copy). */
    /** What is around the player deep down: ores, stone variants, structures, and whether the cave is sealed from the sky. */
    private static Object confirmed;

    /** Answers "yes, open it" (without a backup) on whatever question screen opening an old save shows. */
    private static void confirmOpen(final net.minecraft.client.gui.screens.Screen s) {
        if (s == confirmed)
            return;
        confirmed = s;
        LOG.info("[TV auto] opening world: screen {}", s.getClass().getName());
        for (Class<?> c = s.getClass(); c != null && c != Object.class; c = c.getSuperclass())
            for (final java.lang.reflect.Field f : c.getDeclaredFields()) {
                try {
                    if (it.unimi.dsi.fastutil.booleans.BooleanConsumer.class.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        LOG.info("[TV auto] opening world: answered yes");
                        ((it.unimi.dsi.fastutil.booleans.BooleanConsumer) f.get(s)).accept(true);
                        return;
                    }
                    if (f.getType().isInterface() && f.getType().getSimpleName().equals("Listener")) {
                        f.setAccessible(true);
                        final Object l = f.get(s);
                        for (final java.lang.reflect.Method m : f.getType().getMethods())
                            if (m.getParameterCount() == 2 && m.getParameterTypes()[0] == boolean.class) {
                                LOG.info("[TV auto] opening world: proceeding without backup");
                                m.invoke(l, false, false);
                                return;
                            }
                    }
                } catch (final ReflectiveOperationException e) {
                    LOG.error("[TV auto] opening world: could not answer {}", s.getClass().getName(), e);
                }
            }
    }

    private static final net.minecraft.core.BlockPos[] RELOAD = new net.minecraft.core.BlockPos[1];
    private static final String[] RELOAD_ORES = new String[1];

    /** Ore blocks of the section holding p: count and a hash of their positions and kinds. */
    /** Fingerprints of the 3 x 3 chunk columns around the reload scene's dig (chunk pos -> one hash per section). */
    private static final java.util.Map<Long, long[]> COLUMN_FP = new java.util.HashMap<>();

    /** Every block of the middle chunk of the reload scene (section index -> 4096 state ids). */
    private static int[][] MID_IDS;
    private static int DUG_AT = -1;

    private static int[] sectionIds(final net.minecraft.world.level.chunk.LevelChunkSection s) {
        final int[] r = new int[4096];
        for (int k = 0; k < 4096; k++)
            r[k] = net.minecraft.world.level.block.Block.getId(s.getBlockState(k & 15, k >> 8, (k >> 4) & 15));
        return r;
    }

    private static long[] columnPrint(final net.minecraft.world.level.chunk.LevelChunk c) {
        final var secs = c.getSections();
        final long[] r = new long[secs.length];
        for (int i = 0; i < secs.length; i++) {
            long h = 0;
            if (!secs[i].hasOnlyAir())
                for (int y = 0; y < 16; y++)
                    for (int z = 0; z < 16; z++)
                        for (int x = 0; x < 16; x++)
                            h = h * 31 + net.minecraft.world.level.block.Block.getId(secs[i].getBlockState(x, y, z));
            r[i] = h;
        }
        return r;
    }

    private static String oreSignature(final net.minecraft.world.level.Level lvl, final net.minecraft.core.BlockPos p) {
        int n = 0, h = 0;
        for (int x = 0; x < 16; x++)
            for (int y = 0; y < 16; y++)
                for (int z = 0; z < 16; z++) {
                    final var st = lvl.getBlockState(new net.minecraft.core.BlockPos((p.getX() & ~15) + x, (p.getY() & ~15) + y, (p.getZ() & ~15) + z));
                    if (net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath().endsWith("_ore")) {
                        n++;
                        h = h * 31 + ((y << 8) | (z << 4) | x) * 7 + st.getBlock().hashCode();
                    }
                }
        return n + "/" + Integer.toHexString(h);
    }

    /** Positions dug by digCheck (the client checks it got the new ores). */
    private static final List<net.minecraft.core.BlockPos> DUG = new ArrayList<>();

    /**
     * Digs one block into solid rock at several depths around the player and counts the ores that the section then
     * holds (worldgen.DeepRock decorates solid rock on first touch): ores must appear at every depth, diamonds more
     * often the deeper it is.
     */
    private static void digCheck(final net.minecraft.server.level.ServerLevel lvl, final int px, final int pz) {
        final int cx = px >> 4, cz = pz >> 4;
        final net.minecraft.world.level.chunk.LevelChunk mid = lvl.getChunkSource().getChunkNow(cx, cz);
        // the whole column under the player, bottom to top in 512-block bands: ore blocks and cave air (worm caves and
        // caverns) must be there at every depth
        if (mid != null) {
            final StringBuilder sb = new StringBuilder();
            for (int y0 = lvl.getMinBuildHeight(); y0 < Math.min(lvl.getMaxBuildHeight(), 200); y0 += 512) {
                int ores = 0, air = 0, diamonds = 0;
                for (int y = y0; y < y0 + 512 && y < lvl.getMaxBuildHeight(); y++)
                    for (int x = 0; x < 16; x++)
                        for (int z = 0; z < 16; z++) {
                            final var st = mid.getBlockState(new net.minecraft.core.BlockPos(x, y, z));
                            if (st.isAir())
                                air++;
                            else {
                                final String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
                                if (id.endsWith("_ore"))
                                    ores++;
                                if (id.endsWith("diamond_ore"))
                                    diamonds++;
                            }
                        }
                sb.append(String.format(java.util.Locale.ROOT, " [%d..%d ores %d diamonds %d air %d]", y0, y0 + 511, ores, diamonds, air));
            }
            LOG.info("[TV auto] column profile at {},{}:{}", px, pz, sb);
        }
        for (final int y0 : new int[] {-3900, -3000, -2000, -1000}) {
            // the centre chunk is dug first, in plain (undecorated) rock near y0
            int y = y0;
            for (int yy = y0; mid != null && yy > y0 - 320 && yy > lvl.getMinBuildHeight(); yy -= 16)
                if (dev.soulvoid.terravasta.worldgen.DeepRock.undecorated(mid.getSection(mid.getSectionIndex(yy)))) {
                    y = yy;
                    break;
                }
            final java.util.Map<String, Integer> ores = new java.util.TreeMap<>();
            int sections = 0, undecorated = 0;
            final int[][] order = {{0, 0}, {-1, -1}, {-1, 0}, {-1, 1}, {0, -1}, {0, 1}, {1, -1}, {1, 0}, {1, 1}};
            for (final int[] o : order) {
                    final int dx = o[0], dz = o[1];
                    final net.minecraft.world.level.chunk.LevelChunk c = lvl.getChunkSource().getChunkNow(cx + dx, cz + dz);
                    if (c == null || y < lvl.getMinBuildHeight())
                        continue;
                    final int idx = c.getSectionIndex(y);
                    final net.minecraft.world.level.chunk.LevelChunkSection sec = c.getSection(idx);
                    final boolean wasPlain = dev.soulvoid.terravasta.worldgen.DeepRock.undecorated(sec);
                    if (wasPlain)
                        undecorated++;
                    final net.minecraft.core.BlockPos p = new net.minecraft.core.BlockPos(c.getPos().getMinBlockX() + 8, (y & ~15) + 8, c.getPos().getMinBlockZ() + 8);
                    lvl.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                    if (dx == 0 && dz == 0)
                        DUG.add(p);
                    sections++;
                    final net.minecraft.world.level.chunk.LevelChunkSection after = c.getSection(idx);
                    int centre = 0;
                    for (int i = 0; i < 4096; i++) {
                        final String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(after.getBlockState(i & 15, i >> 8, (i >> 4) & 15).getBlock()).getPath();
                        if (id.endsWith("_ore") || id.equals("tuff") || id.equals("granite") || id.equals("diorite") || id.equals("andesite"))
                            ores.merge(id.replace("deepslate_", ""), 1, Integer::sum);
                        if (id.endsWith("_ore"))
                            centre++;
                    }
                    if (dx == 0 && dz == 0)
                        LOG.info("[TV auto] dig y {}: centre section was plain rock {}, server now has {} ore blocks in it", y,
                            wasPlain, centre);
                }
            LOG.info("[TV auto] dig y {}: {} sections ({} were plain rock), blocks {}", y, sections, undecorated, ores);
        }
    }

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

    /** Painted blocks that were made with the chunks round here, and how many of them know their paint. */
    /** The same on the client: painted blocks whose paint did not reach it, and ones it would draw without the paint it has. */
    private static void clientPaint(final String name) {
        final Minecraft mc = Minecraft.getInstance();
        final int cx = mc.player.chunkPosition().x, cz = mc.player.chunkPosition().z;
        int blocks = 0, none = 0, bare = 0, stale = 0;
        for (int dx = -8; dx <= 8; dx++)
            for (int dz = -8; dz <= 8; dz++) {
                final var c = mc.level.getChunkSource().getChunk(cx + dx, cz + dz, false);
                if (c == null)
                    continue;
                for (int k = 0; k < c.getSectionsCount(); k++) {
                    final var s = c.getSection(k);
                    if (s.hasOnlyAir() || !s.getStates().maybeHas(b -> b.getBlock().getDescriptionId().startsWith("block.terravasta.painted")))
                        continue;
                    int here = 0, bad = 0;
                    for (int i = 0; i < 4096; i++) {
                        if (!s.getBlockState(i & 15, i >> 8, i >> 4 & 15).getBlock().getDescriptionId().startsWith("block.terravasta.painted"))
                            continue;
                        here++;
                        final var at = c.getPos().getBlockAt(i & 15, (c.getSectionYFromSectionIndex(k) << 4) + (i >> 8), i >> 4 & 15);
                        if (!(c.getBlockEntities().get(at) instanceof dev.soulvoid.terravasta.paint.PaintedBlockEntity e)) {
                            none++;
                            bad++;
                            continue;
                        }
                        if (e.paint() == dev.soulvoid.terravasta.paint.PaintData.PLAIN) {
                            bare++;
                            bad++;
                        }
                        if (mc.level.getModelDataManager().getAt(at).get(dev.soulvoid.terravasta.paint.PaintedBlockEntity.PAINT) != e.paint()) {
                            stale++;
                            bad++;
                        }
                    }
                    blocks += here;
                    if (bad > 0)
                        LOG.warn("[TV auto] client paint: section {} {} {}: {} of {} wrong", c.getPos().x, c.getSectionYFromSectionIndex(k), c.getPos().z, bad, here);
                }
            }
        LOG.info("[TV auto] client paint {}: {} painted blocks, {} without block entity, {} without paint, {} drawn with other data", name, blocks, none, bare, stale);
    }

    private static void paintCount(final String name, final net.minecraft.server.level.ServerLevel lvl, final int px, final int pz) {
        int chunks = 0, with = 0, blocks = 0, entities = 0, waiting = 0, lost = 0;
        for (int dx = -8; dx <= 8; dx++)
            for (int dz = -8; dz <= 8; dz++) {
                final net.minecraft.world.level.chunk.LevelChunk c = lvl.getChunkSource().getChunkNow((px >> 4) + dx, (pz >> 4) + dz);
                if (c == null)
                    continue;
                chunks++;
                final int before = blocks;
                for (int k = 0; k < c.getSectionsCount(); k++) {
                    final var s = c.getSection(k);
                    if (!s.hasOnlyAir() && s.getStates().maybeHas(b -> b.getBlock().getDescriptionId().startsWith("block.terravasta.painted")))
                        for (int i = 0; i < 4096; i++)
                            if (s.getBlockState(i & 15, i >> 8, i >> 4 & 15).getBlock().getDescriptionId().startsWith("block.terravasta.painted"))  {
                                blocks++;
                                final var at = c.getPos().getBlockAt(i & 15, (c.getSectionYFromSectionIndex(k) << 4) + (i >> 8), i >> 4 & 15);
                                if (c.getBlockEntities().get(at) != null)
                                    entities++;
                                else if (c.getBlockEntityNbt(at) != null)
                                    waiting++; // until the chunk is close enough to be sent to players
                                else
                                    lost++;
                            }
                }
                if (blocks > before)
                    with++;
            }
        LOG.info("[TV auto] paint {}: {} painted blocks, {} with their paint, {} still to load it, {} without, in {} of {} chunks", name, blocks, entities, waiting, lost, with, chunks);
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
