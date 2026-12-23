package dev.soulvoid.terravasta.worldgen;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.KelpBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import dev.soulvoid.terravasta.core.planet.Climate;
import dev.soulvoid.terravasta.core.terrain.Column;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;

/**
 * What lives in the lakes and rivers of the land. Minecraft goes by the biome and by sea level, so water higher up would
 * stay empty: its beds get meadows of seagrass, stands of waterweed and, in warm shallows, lily pads as they generate, and
 * schools of fish gather in them round the players.
 */
public final class LakeLife {

    private static final int NEAR = 24, FAR = 60, MAX_FISH = 36, MAX_SQUID = 3;

    // ------------------------------------------------------------------------------------------------------ plants

    /** Plants the lake and river beds of a chunk; call once its surface is in. */
    public static void plant(final TerrainModel m, final ChunkAccess chunk) {
        final int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int z = z0; z < z0 + 16; z++)
            for (int x = x0; x < x0 + 16; x++) {
                final Column c = m.column(x, z);
                if (!(c.lakeLevel > c.height))
                    continue;
                final int water = Mth.floor(c.lakeLevel);
                final int bed = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x & 15, z & 15);
                final int depth = water - bed;
                if (depth < 1 || !chunk.getBlockState(p.set(x, bed, z)).isCollisionShapeFullBlock(chunk, p)
                    || !open(chunk, p.set(x, bed + 1, z)))
                    continue;
                column(chunk, p, x, z, bed, depth, c.river > 0.3f, c.tempC, m.s);
            }
    }

    private static void column(final ChunkAccess chunk, final BlockPos.MutableBlockPos p, final int x, final int z, final int bed, final int depth,
        final boolean river, final float tempC, final int seed) {
        final int h = hash(x, z, seed);
        final float r = (h & 1023) / 1023f, r2 = (h >>> 10 & 1023) / 1023f;
        final float cold = tempC < 0f ? 0.5f : 1f;
        // lily pads lie on still, shallow, warm water
        if (!river && depth <= 4 && tempC > 9f && patch(x, z, 9, seed + 3) > 0.62f && r2 < 0.3f) {
            final int y = bed + depth + 1;
            if (open(chunk, p.set(x, y - 1, z)) && chunk.getBlockState(p.set(x, y, z)).isAir())
                chunk.setBlockState(p, Blocks.LILY_PAD.defaultBlockState(), false);
        }
        // stands of tall weed, from the depth where they can stand up to where light gives out
        if (!river && depth >= 5 && depth <= 40 && patch(x, z, 19, seed + 1) > 0.60f && r < 0.45f * cold) {
            final int tall = Math.min(24, Math.max(2, depth - 2 - (int) (r2 * depth * 0.6f)));
            int y = bed + 1;
            for (int i = 1; i < tall && open(chunk, p.set(x, y + 1, z)); i++, y++)
                chunk.setBlockState(p.set(x, y, z), Blocks.KELP_PLANT.defaultBlockState(), false);
            chunk.setBlockState(p.set(x, y, z), Blocks.KELP.defaultBlockState().setValue(KelpBlock.AGE, 20 + (h >>> 20 & 5)), false);
            return;
        }
        // meadows of seagrass, thick in the light, thinner in the deep and where the water runs
        final float meadow = Mth.clamp((patch(x, z, 13, seed + 2) - 0.25f) * 2f, 0f, 1f);
        final float share = Mth.lerp(meadow, 0.12f, 0.8f) * (depth <= 24 ? 1f : 0.3f) * (river ? 0.5f : 1f) * cold;
        if (r >= share)
            return;
        if (depth >= 3 && r2 < 0.45f && open(chunk, p.set(x, bed + 2, z))) {
            final BlockState tall = Blocks.TALL_SEAGRASS.defaultBlockState();
            chunk.setBlockState(p.set(x, bed + 1, z), tall.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER), false);
            chunk.setBlockState(p.set(x, bed + 2, z), tall.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER), false);
        } else {
            chunk.setBlockState(p.set(x, bed + 1, z), Blocks.SEAGRASS.defaultBlockState(), false);
        }
    }

    private static boolean open(final ChunkAccess chunk, final BlockPos p) {
        final BlockState s = chunk.getBlockState(p);
        return s.is(Blocks.WATER) && s.getFluidState().isSource();
    }

    /** Smooth 0..1 noise with features about {@code size} blocks across. */
    static float patch(final int x, final int z, final int size, final int seed) {
        final int i = Math.floorDiv(x, size), j = Math.floorDiv(z, size);
        final float u = Mth.frac((x - i * size) / (float) size), v = Mth.frac((z - j * size) / (float) size);
        final float su = u * u * (3 - 2 * u), sv = v * v * (3 - 2 * v);
        return Mth.lerp(sv, Mth.lerp(su, unit(i, j, seed), unit(i + 1, j, seed)), Mth.lerp(su, unit(i, j + 1, seed), unit(i + 1, j + 1, seed)));
    }

    private static float unit(final int i, final int j, final int seed) {
        return (hash(i, j, seed) & 0xFFFF) / 65535f;
    }

    private static int hash(final int x, final int z, final int seed) {
        int h = x * 0x27d4eb2d ^ z * 0x165667b1 ^ seed * 0x9e3779b9;
        h = (h ^ h >>> 15) * 0x2c1b3c6d;
        h = (h ^ h >>> 12) * 0x297a2d39;
        return h ^ h >>> 15;
    }

    // -------------------------------------------------------------------------------------------------------- fish

    /** Once a second: brings a school of fish into the water near a player where there are few. */
    public static void tick(final ServerLevel level) {
        if (level.getGameTime() % 20 != 0 || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)
            || !level.tickRateManager().runsNormally())
            return;
        final TerrainModel m = TerraWorlds.model(level);
        if (m == null || m.planet() == null)
            return;
        for (final ServerPlayer player : level.players())
            if (!player.isSpectator())
                around(level, m, player);
    }

    private static void around(final ServerLevel level, final TerrainModel m, final ServerPlayer player) {
        final RandomSource rnd = level.getRandom();
        for (int attempt = 0; attempt < 6; attempt++) {
            final double a = rnd.nextDouble() * Math.PI * 2, d = NEAR + rnd.nextDouble() * (FAR - NEAR);
            final int x = Mth.floor(player.getX() + Math.cos(a) * d), z = Mth.floor(player.getZ() + Math.sin(a) * d);
            if (!level.isPositionEntityTicking(new BlockPos(x, 0, z)))
                continue;
            final Column c = m.column(x, z);
            if (!(c.lakeLevel > c.height + 2.5f) || Math.abs(c.lakeLevel - player.getY()) > 48)
                continue;
            final int bed = Mth.floor(c.height) + 1, water = Mth.floor(c.lakeLevel), depth = water - bed;
            final List<WaterAnimal> there = level.getEntitiesOfClass(WaterAnimal.class,
                new AABB(player.blockPosition()).inflate(FAR + 16, 64, FAR + 16));
            final long squid = there.stream().filter(e -> e.getType() == EntityType.SQUID).count();
            if (there.size() - squid >= MAX_FISH)
                return;
            final boolean deep = depth >= 12 && squid < MAX_SQUID && rnd.nextInt(8) == 0;
            final EntityType<? extends WaterAnimal> type = deep ? EntityType.SQUID
                : c.zone == Climate.TROPICAL ? EntityType.TROPICAL_FISH : rnd.nextInt(3) == 0 ? EntityType.COD : EntityType.SALMON;
            school(level, type, x, z, bed, water, deep ? 1 : 4 + rnd.nextInt(5), rnd);
            return;
        }
    }

    private static void school(final ServerLevel level, final EntityType<? extends WaterAnimal> type, final int x, final int z, final int bed,
        final int water, final int count, final RandomSource rnd) {
        final int y = Mth.randomBetweenInclusive(rnd, Math.max(bed, water - 12), water - 1);
        SpawnGroupData group = null;
        for (int n = 0; n < count; n++) {
            final BlockPos p = new BlockPos(x + rnd.nextInt(7) - 3, Mth.clamp(y + rnd.nextInt(3) - 1, bed, water - 1), z + rnd.nextInt(7) - 3);
            if (!level.isLoaded(p) || !level.getBlockState(p).is(Blocks.WATER) || !level.getBlockState(p.above()).is(Blocks.WATER))
                continue;
            final Mob fish = type.create(level);
            if (fish == null)
                return;
            fish.moveTo(p.getX() + 0.5, p.getY() + 0.3, p.getZ() + 0.5, rnd.nextFloat() * 360f, 0f);
            group = net.neoforged.neoforge.event.EventHooks.finalizeMobSpawn(fish, level, level.getCurrentDifficultyAt(p), MobSpawnType.NATURAL, group);
            if (!fish.isSpawnCancelled())
                level.addFreshEntityWithPassengers(fish);
        }
    }

    private LakeLife() {}
}
