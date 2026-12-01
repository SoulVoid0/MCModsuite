package dev.soulvoid.terravasta.client;

import dev.soulvoid.terravasta.core.terrain.TerrainModel;

/**
 * Villages and other surface structures for the far terrain. Uses the world's own structure placement rules (spacing,
 * salt, frequency, exclusion zones, biome lists), so it finds the same spots the game will generate them at, modded
 * structure sets included. Each one becomes a few blocky buildings drawn with the far trees.
 */
public final class FarStructures {

    /** Shape types read by tree.vsh: house (pitched roof), flat roof, tower, pyramid. */
    public static final int HOUSE = 0, FLAT = 1, TOWER = 2, PYRAMID = 3;

    /** Receives one building: position, half width, body height, colours, shape. */
    public interface Sink {
        boolean building(int x, int z, float halfWidth, float height, int wall, int roof, int shape);
    }

    /** Finds structure starts in a block area and hands their buildings to the sink. */
    public interface Scanner {
        void scan(int minX, int minZ, int maxX, int maxZ, Sink sink);
    }

    /** A scanner for the integrated server's level, or null when this version or world has none. */
    public static Scanner scanner(final Object serverLevel, final FarBiomes.Sampler sampler, final TerrainModel model) {
//#if MC >= 12001 && MC < 12102
        final net.minecraft.server.level.ServerLevel lvl = (net.minecraft.server.level.ServerLevel) serverLevel;
        final net.minecraft.world.level.chunk.ChunkGeneratorStructureState state = lvl.getChunkSource().getGeneratorState();
        final java.util.List<net.minecraft.core.Holder<net.minecraft.world.level.levelgen.structure.StructureSet>> sets = state.possibleStructureSets();
        final long seed = state.getLevelSeed();
        final int sea = model.settings.seaLevel();
        return (minX, minZ, maxX, maxZ, sink) -> {
            final int cx0 = minX >> 4, cz0 = minZ >> 4, cx1 = (maxX - 1) >> 4, cz1 = (maxZ - 1) >> 4;
            for (final net.minecraft.core.Holder<net.minecraft.world.level.levelgen.structure.StructureSet> h : sets) {
                final net.minecraft.world.level.levelgen.structure.StructureSet set = h.value();
                if (!(set.placement() instanceof net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement rs))
                    continue;
                final int sp = rs.spacing();
                if (sp <= 0)
                    continue;
                boolean surface = false;
                for (final var e : set.structures())
                    surface |= e.structure().value().step() == net.minecraft.world.level.levelgen.GenerationStep.Decoration.SURFACE_STRUCTURES;
                if (!surface)
                    continue;
                for (int rz = Math.floorDiv(cz0, sp); rz <= Math.floorDiv(cz1, sp); rz++)
                    for (int rx = Math.floorDiv(cx0, sp); rx <= Math.floorDiv(cx1, sp); rx++) {
                        final net.minecraft.world.level.ChunkPos p = rs.getPotentialStructureChunk(seed, rx * sp, rz * sp);
                        if (p.x < cx0 || p.x > cx1 || p.z < cz0 || p.z > cz1)
                            continue;
                        final int bx = p.getMiddleBlockX(), bz = p.getMiddleBlockZ();
                        final float top = model.column(bx, bz).height;
                        if (top < sea + 0.5f)
                            continue;
                        boolean ok;
                        try {
                            ok = rs.isStructureChunk(state, p.x, p.z);
                        } catch (final RuntimeException ex) {
                            ok = false;
                        }
                        if (!ok)
                            continue;
                        final net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biome = sampler.at(bx, (int) top, bz);
                        for (final var e : set.structures()) {
                            final net.minecraft.world.level.levelgen.structure.Structure st = e.structure().value();
                            if (st.step() != net.minecraft.world.level.levelgen.GenerationStep.Decoration.SURFACE_STRUCTURES
                                || !st.biomes().contains(biome))
                                continue;
                            final String name = e.structure().unwrapKey().map(k -> k.location().toString()).orElse("?");
                            if (!emit(name, bx, bz, seed, sink))
                                return;
                            break;
                        }
                    }
            }
        };
//#else
//$$        return null;
//#endif
    }

    private static int hash(final long seed, final int x, final int z, final int n) {
        int h = (int) seed ^ (int) (seed >>> 32) ^ x * 0x27d4eb2d ^ z * 0x165667b1 ^ n * 0x9e3779b9;
        h ^= h >>> 15;
        h *= 0x85ebca6b;
        h ^= h >>> 13;
        h *= 0xc2b2ae35;
        return h ^ (h >>> 16);
    }

    /** Buildings of one structure by its id. False when the sink is full. */
    static boolean emit(final String id, final int x, final int z, final long seed, final Sink sink) {
        final String n = id.toLowerCase(java.util.Locale.ROOT);
        if (n.contains("ruined_portal") || n.contains("shipwreck") || n.contains("ocean") || n.contains("buried")
            || n.contains("fossil") || n.contains("trail_ruins") || n.contains("ancient_city") || n.contains("mineshaft"))
            return true;
        if (n.contains("village")) {
            int wall = 0xBC9862, roof = 0x6E4F2C, shape = HOUSE;
            if (n.contains("desert")) { wall = 0xD9CB94; roof = 0xCDBB80; shape = FLAT; }
            else if (n.contains("savanna")) { wall = 0xB8662F; roof = 0x8C4A22; }
            else if (n.contains("snowy")) { wall = 0x8C6C46; roof = 0xEEF3F8; }
            else if (n.contains("taiga")) { wall = 0x7A5A36; roof = 0x4E3A22; }
            final int houses = 9 + (hash(seed, x, z, 0) & 15);
            // bell / meeting point tower in the middle, houses along a loose spiral of roads
            if (!sink.building(x, z, 2.5f, 7f, wall, roof, TOWER))
                return false;
            for (int i = 0; i < houses; i++) {
                final int r = hash(seed, x, z, i + 1);
                final double ang = i * 2.39996 + (r & 255) / 255.0;
                final double dist = 14 + 7.5 * Math.sqrt(i + 1) + ((r >>> 8) & 15);
                final int hx = x + (int) Math.round(Math.cos(ang) * dist), hz = z + (int) Math.round(Math.sin(ang) * dist);
                final float hw = 2.5f + ((r >>> 12) & 3);
                final float hh = 4f + ((r >>> 14) & 3);
                if (!sink.building(hx, hz, hw, hh, wall, roof, ((r >>> 16) & 7) == 0 && shape == HOUSE ? FLAT : shape))
                    return false;
            }
            return true;
        }
        if (n.contains("pillager_outpost") || n.contains("outpost"))
            return sink.building(x, z, 3.5f, 20f, 0x4A3420, 0x3A2A1A, TOWER);
        if (n.contains("mansion"))
            return sink.building(x, z, 18f, 22f, 0x4B3320, 0x2E2016, HOUSE) && sink.building(x + 22, z, 10f, 16f, 0x4B3320, 0x2E2016, HOUSE);
        if (n.contains("desert_pyramid"))
            return sink.building(x, z, 10.5f, 5f, 0xD8C990, 0xD8C990, PYRAMID);
        if (n.contains("jungle"))
            return sink.building(x, z, 6.5f, 6f, 0x6F7F5E, 0x5F7050, PYRAMID);
        if (n.contains("igloo"))
            return sink.building(x, z, 3.5f, 3f, 0xF2F6FA, 0xF2F6FA, PYRAMID);
        if (n.contains("swamp_hut") || n.contains("witch"))
            return sink.building(x, z, 3.5f, 6f, 0x5A4632, 0x3E3022, HOUSE);
        // any other (modded) surface structure: a stone building
        return sink.building(x, z, 5.5f, 8f, 0x8A8A86, 0x5A5A58, HOUSE);
    }

    private FarStructures() {}
}
