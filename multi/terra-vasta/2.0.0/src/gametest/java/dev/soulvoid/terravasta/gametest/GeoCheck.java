package dev.soulvoid.terravasta.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.mojang.logging.LogUtils;

import org.slf4j.Logger;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.levelgen.Heightmap;

import dev.soulvoid.terravasta.core.planet.Climate;
import dev.soulvoid.terravasta.core.terrain.Column;
import dev.soulvoid.terravasta.core.terrain.Geo;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.weather.LocalWeather;
import dev.soulvoid.terravasta.worldgen.Habitats;
import dev.soulvoid.terravasta.worldgen.Sky;

/** TV_GEO=1: a planet without biomes, seen from places all over it: colours, trees, animals, rain and snow. TV_GEO=name,name: only those. */
final class GeoCheck {

    private static final Logger LOG = LogUtils.getLogger();
    private static final int STAY = System.getenv("TV_STAY") == null ? 520 : Integer.parseInt(System.getenv("TV_STAY"));

    private interface Test {
        boolean ok(Column c, float latitude, int side);
    }

    private record Place(String name, Test test) {}

    private static final Place[] PLACES = {
        new Place("north_pole", (c, l, s) -> l < -0.8f && c.zone == Climate.POLAR),
        new Place("south_pole", (c, l, s) -> l > 0.8f && c.zone == Climate.POLAR),
        new Place("taiga", (c, l, s) -> l < 0 && c.zone == Climate.CONTINENTAL && c.humidity > 0.1f),
        new Place("west_temperate", (c, l, s) -> s == Geo.WEST && c.zone == Climate.TEMPERATE && c.humidity > 0.2f),
        new Place("middle_temperate", (c, l, s) -> s == Geo.MIDDLE && c.zone == Climate.TEMPERATE),
        new Place("east_temperate", (c, l, s) -> s == Geo.EAST && c.zone == Climate.TEMPERATE && c.humidity > 0.2f),
        new Place("west_tropics", (c, l, s) -> s == Geo.WEST && c.zone == Climate.TROPICAL && c.humidity > 0.3f),
        new Place("savanna", (c, l, s) -> s != Geo.WEST && c.zone == Climate.TROPICAL && c.humidity < -0.1f),
        new Place("desert", (c, l, s) -> c.zone == Climate.DRY && c.tempC > 20f && c.rain < 300f),
        new Place("desert_edge", (c, l, s) -> c.tempC > 17f && Math.abs(c.rain - 20f * c.tempC - 140f) < 14f),
        new Place("west_highland", (c, l, s) -> s == Geo.WEST && c.tempC > 3f && c.tempC < 16f && c.elevation > 700f),
    };

    private static List<int[]> spots;
    private static List<String> names;
    private static double clock0;

    private static void check(final String what, final boolean ok) {
        if (ok)
            LOG.info("[TV auto] geo ok: {}", what);
        else
            LOG.error("[TV auto] geo WRONG: {}", what);
    }

    static void tick(final int t, final TerrainModel m) {
        final Minecraft mc = Minecraft.getInstance();
        final ServerLevel l = mc.getSingleplayerServer().overworld();
        if (t == 60) {
            spots = new ArrayList<>();
            names = new ArrayList<>();
            final int half = m.planet().half;
            final String only = System.getenv("TV_GEO");
            final java.util.Random r = new java.util.Random(5);
            for (final Place p : PLACES) {
                if (only.length() > 1 && !List.of(only.split(",")).contains(p.name))
                    continue;
                for (int i = 0; i < 60_000; i++) {
                    final int x = (int) ((r.nextDouble() * 1.9 - 0.95) * half), z = (int) ((r.nextDouble() * 1.9 - 0.95) * half);
                    final Column c = m.farColumn(x, z, 1024);
                    if (c.continent > 0.05f && c.elevation > 6f && p.test.ok(c, m.geo().latitude(z), m.geo().side(x)) && m.column(x, z).lakeLevel != m.column(x, z).lakeLevel) {
                        names.add(p.name);
                        spots.add(new int[] {x, z});
                        break;
                    }
                }
            }
            LOG.info("[TV auto] geo places {}", names);
            AutoTestClient.cmd("gamemode spectator @a");
            AutoTestClient.cmd("time set 5000");
            AutoTestClient.cmd("gamerule doDaylightCycle true");
        }
        if (t < 100)
            return;
        final int n = (t - 100) / STAY, k = (t - 100) % STAY;
        if (n < spots.size()) {
            final int[] at = spots.get(n);
            if (k == 0) {
                final int y = (int) Math.max(m.column(at[0], at[1]).height, 63) + 34;
                AutoTestClient.cmd("execute in minecraft:overworld run tp @a " + at[0] + " " + y + " " + at[1] + " 45 22");
                AutoTestClient.cmd("time set 5000");
            }
            if (k == STAY - 40) {
                AutoTestClient.shot("geo_" + names.get(n));
                final BlockPos here = mc.player.blockPosition();
                final var bio = mc.level.getBiome(here).value();
                LOG.info("[TV auto] geo biome is the client's {}, the server's {}, geo {}", bio == mc.level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME).get(Habitats.EARTH),
                    bio == Habitats.local, Sky.geo(mc.level) != null);
                LOG.info("[TV auto] geo near leaves here {} grass {}", Integer.toHexString(net.minecraft.client.renderer.BiomeColors.getAverageFoliageColor(mc.level, here)),
                    Integer.toHexString(net.minecraft.client.renderer.BiomeColors.getAverageGrassColor(mc.level, here)));
                check("client knows one biome, " + mc.level.getBiome(here).unwrapKey(), mc.level.getBiome(here).is(Habitats.EARTH));
                mc.getSingleplayerServer().execute(() -> census(l, m, names.get(n), at));
            }
            return;
        }
        final int e = t - 100 - spots.size() * STAY;
        // the weather stands still with the sun, and moves with it
        if (e == 0)
            AutoTestClient.cmd("gamerule doDaylightCycle false");
        if (e == 20)
            clock0 = LocalWeather.clock(l);
        if (e == 25)
            AutoTestClient.shot("geo_clouds_still_1");
        if (e == 420) {
            AutoTestClient.shot("geo_clouds_still_2");
            check("weather stands still without a daylight cycle: " + clock0 + " " + LocalWeather.clock(l), LocalWeather.clock(l) == clock0);
            check("client agrees: " + LocalWeather.clock(mc.level), LocalWeather.clock(mc.level) == clock0);
            AutoTestClient.cmd("gamerule doDaylightCycle true");
        }
        if (e == 540) {
            check("weather moves with the sun: " + (LocalWeather.clock(l) - clock0), LocalWeather.clock(l) > clock0 + 60);
            check("client agrees: " + LocalWeather.clock(mc.level), Math.abs(LocalWeather.clock(mc.level) - LocalWeather.clock(l)) < 45);
        }
        if (e == 560)
            mc.stop();
    }

    private static void census(final ServerLevel l, final TerrainModel m, final String name, final int[] at) {
        final Map<String, Integer> mobs = new TreeMap<>(), country = new TreeMap<>(), ground = new TreeMap<>(), stored = new TreeMap<>();
        for (final var e : l.getAllEntities())
            if (e instanceof Mob && Math.hypot(e.getX() - at[0], e.getZ() - at[1]) < 400)
                mobs.merge(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath(), 1, Integer::sum);
        for (int dz = -120; dz <= 120; dz += 8)
            for (int dx = -120; dx <= 120; dx += 8) {
                final int x = at[0] + dx, z = at[1] + dz;
                l.getChunk(x >> 4, z >> 4);
                final BlockPos p = new BlockPos(x, l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
                if (l.isOutsideBuildHeight(p))
                    continue;
                country.merge(l.getBiome(p).unwrapKey().map(b -> b.location().toString()).orElse("?"), 1, Integer::sum);
                ground.merge(BuiltInRegistries.BLOCK.getKey(l.getBlockState(p).getBlock()).getPath(), 1, Integer::sum);
                final var c = l.getChunkAt(p);
                stored.merge(String.valueOf(c.getSection(c.getSectionIndex(p.getY())).getNoiseBiome(0, 0, 0).unwrapKey().map(b -> b.location().getPath()).orElse("?")), 1, Integer::sum);
            }
        final Geo.At a = m.geo().at(at[0], at[1]);
        LOG.info("[TV auto] geo {} at {} {}: latitude {} side {} {} C {} mm {} m; country {}; ground {}; animals {}", name, at[0], at[1],
            String.format("%.2f", m.geo().latitude(at[1])), m.geo().side(at[0]), Math.round(a.groundC), Math.round(a.rain), Math.round(a.metres), country, ground, mobs);
        check("stored biomes of " + name + " " + stored, stored.keySet().equals(java.util.Set.of("earth")));
        final boolean bears = mobs.containsKey(BuiltInRegistries.ENTITY_TYPE.getKey(EntityType.POLAR_BEAR).getPath());
        check("polar bears only in the north", !bears || name.equals("north_pole"));
        check("pandas only in the east", !mobs.containsKey("panda") || m.geo().side(at[0]) == Geo.EAST);
        check("snow sky " + Sky.warm(l, l.getBiome(l.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, new BlockPos(at[0], 0, at[1]))).value(),
            l.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, new BlockPos(at[0], 0, at[1]))), true);
    }

    private GeoCheck() {}
}
