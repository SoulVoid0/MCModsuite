package dev.soulvoid.terravasta.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import dev.soulvoid.terravasta.core.terrain.Column;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.delta.DeltaStorage;
import dev.soulvoid.terravasta.worldgen.TerraWorlds;

/** In-world checks in the "terravasta:tv_test" dimension (Terra Vasta terrain), run by the GameTest server. */
@GameTestHolder("terravasta")
@PrefixGameTestTemplate(false)
public final class TerraTests {

    private static final Logger LOG = LogUtils.getLogger();
    static final ResourceKey<Level> DIM = ResourceKey.create(Registries.DIMENSION, dev.soulvoid.terravasta.TerraVasta.id("terravasta", "tv_test"));

    static ServerLevel level(final GameTestHelper h) {
        return h.getLevel(); // the GameTest world uses the Terra Vasta preset (-Dterravasta.gametestPreset)
    }

    /** Finds a column matching a condition by scanning the model on a coarse grid. */
    static int[] find(final TerrainModel m, final java.util.function.Predicate<Column> p, final int start) {
        for (int r = start; r < 400_000; r += 1500)
            for (int a = 0; a < 64; a++) {
                final double ang = a * Math.PI * 2 / 64;
                final int x = (int) (Math.cos(ang) * r), z = (int) (Math.sin(ang) * r);
                if (p.test(m.column(x, z)))
                    return new int[] {x, z};
            }
        return null;
    }

    @GameTest(template = "empty", timeoutTicks = 12000)
    public static void terrainMatchesModel(final GameTestHelper h) {
        final ServerLevel level = level(h);
        final TerrainModel m = TerraWorlds.model(level);
        if (m == null)
            h.fail("tv_test has no Terra Vasta model");
        final List<String> report = new ArrayList<>();
        final int[] ocean = find(m, c -> c.elevation < -1900f, 20000);
        final int[] peak = find(m, c -> c.elevation > 1400f, 20000);
        final int[] plain = find(m, c -> c.elevation > 20f && c.elevation < 120f && c.mountain < 0.05f, 3000);
        if (ocean == null || peak == null || plain == null)
            h.fail("could not find test columns");
        final long t0 = System.nanoTime();
        int chunks = 0;
        for (final int[] p : new int[][] {ocean, peak, plain}) {
            final LevelChunk c = level.getChunk(p[0] >> 4, p[1] >> 4);
            chunks++;
            final int floor = c.getHeight(Heightmap.Types.OCEAN_FLOOR, p[0] & 15, p[1] & 15);
            final int surface = c.getHeight(Heightmap.Types.WORLD_SURFACE, p[0] & 15, p[1] & 15);
            final float hm = m.column(p[0], p[1]).height;
            final var biome = level.getBiome(new BlockPos(p[0], floor + 1, p[1])).unwrapKey().map(k -> k.location().toString()).orElse("?");
            final var biomeTop = level.getBiome(new BlockPos(p[0], Math.max(floor, 63) + 1, p[1])).unwrapKey().map(k -> k.location().toString()).orElse("?");
            final String line = String.format("(%d,%d) model %.0f floor %d surface %d biome@floor %s biome@top %s", p[0], p[1], hm, floor, surface, biome, biomeTop);
            report.add(line);
            LOG.info("[TV test] {}", line);
            if (Math.abs(floor - hm) > 40)
                h.fail("terrain does not match the model: " + line);
        }
        final double ms = (System.nanoTime() - t0) / 1e6;
        LOG.info("[TV test] 3 far columns generated (with their neighbourhoods) in {} ms", (int) ms);
        // ocean column: water up to sea level
        final BlockPos sea = new BlockPos(ocean[0], 62, ocean[1]);
        if (!level.getBlockState(sea).is(Blocks.WATER))
            h.fail("no sea water at Y62 over the abyss: " + level.getBlockState(sea));
        final BlockPos deep = new BlockPos(ocean[0], (int) m.column(ocean[0], ocean[1]).height + 20, ocean[1]);
        if (!level.getBlockState(deep).is(Blocks.WATER))
            h.fail("abyss not filled with water at " + deep + ": " + level.getBlockState(deep));
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 12000)
    public static void generationSpeed(final GameTestHelper h) {
        final ServerLevel level = level(h);
        final long t0 = System.nanoTime();
        int n = 0;
        // a fresh 5x5 area far from everything
        for (int x = 0; x < 5; x++)
            for (int z = 0; z < 5; z++) {
                level.getChunk(9000 + x, -7000 + z);
                n++;
            }
        final double ms = (System.nanoTime() - t0) / 1e6;
        LOG.info("[TV test] {} full chunks (plus neighbourhood) in {} ms = {} ms per chunk", n, (int) ms, (int) (ms / n));
        h.succeed();
    }

    // ----------------------------------------------------------------- delta round trip

    @GameTest(template = "empty", timeoutTicks = 6000)
    public static void deltaRoundTrip(final GameTestHelper h) {
        final ServerLevel level = level(h);
        final ChunkPos cp = new ChunkPos(-46, 466); // mangrove swamp at about -735, 7463: trees, roots, mud, water
        final State st = new State();
        h.onEachTick(() -> {
            try {
                step(h, level, cp, st);
            } catch (final RuntimeException e) {
                if (e instanceof net.minecraft.gametest.framework.GameTestAssertException)
                    throw e;
                LOG.error("[TV test] delta round trip crashed", e);
                h.fail(e.toString());
            }
        });
    }

    static final class State {
        int phase;
        int wait;
        long[] expected;
        BlockPos chestPos;
        List<BlockPos> changed = new ArrayList<>();
        int fullSize, deltaSize;
    }

    private static void step(final GameTestHelper h, final ServerLevel level, final ChunkPos cp, final State st) {
        switch (st.phase) {
            case 0 -> {
                level.setChunkForced(cp.x, cp.z, true);
                final LevelChunk c = level.getChunk(cp.x, cp.z);
                // full-format size for comparison
                ((dev.soulvoid.terravasta.delta.DeltaChunk) c).terravasta$setTracked(false);
                final CompoundTag full = net.minecraft.world.level.chunk.storage.ChunkSerializer.write(level, c);
                ((dev.soulvoid.terravasta.delta.DeltaChunk) c).terravasta$setTracked(true);
                st.fullSize = size(full);
                // a few edits: dig a hole, build a pillar, place a chest with an item
                final int bx = cp.getMinBlockX(), bz = cp.getMinBlockZ();
                final int top = c.getHeight(Heightmap.Types.WORLD_SURFACE, 5, 5);
                for (int y = top; y > top - 6; y--) {
                    final BlockPos p = new BlockPos(bx + 5, y, bz + 5);
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
                    st.changed.add(p);
                }
                for (int y = 1; y <= 10; y++) {
                    final BlockPos p = new BlockPos(bx + 9, top + y, bz + 9);
                    level.setBlock(p, Blocks.GLOWSTONE.defaultBlockState(), 3);
                    st.changed.add(p);
                }
                st.chestPos = new BlockPos(bx + 2, top + 1, bz + 12);
                level.setBlock(st.chestPos, Blocks.CHEST.defaultBlockState(), 3);
                ((ChestBlockEntity) level.getBlockEntity(st.chestPos)).setItem(0, new ItemStack(Items.DIAMOND, 7));
                st.expected = snapshot(c);
                level.setChunkForced(cp.x, cp.z, false);
                st.phase = 1;
            }
            case 1 -> {
                // wait until the chunk has been unloaded (and saved)
                if (holderGone(level, cp)) {
                    st.phase = 2;
                } else if (++st.wait > 4000) {
                    h.fail("chunk never unloaded");
                }
            }
            case 2 -> {
                final Optional<CompoundTag> tag = level.getChunkSource().chunkMap.read(cp).join();
                if (tag.isEmpty())
                    h.fail("chunk was not saved");
                if (!DeltaStorage.isDelta(tag.get()))
                    h.fail("chunk was saved in full, not as a delta: keys " + tag.get().getAllKeys());
                st.deltaSize = size(tag.get());
                LOG.info("[TV test] chunk {} saved as delta: {} bytes compressed (full format {} bytes, {}x smaller)",
                    cp, st.deltaSize, st.fullSize, String.format("%.1f", st.fullSize / (double) st.deltaSize));
                final StringBuilder parts = new StringBuilder();
                for (final String k : tag.get().getAllKeys()) {
                    final CompoundTag one = new CompoundTag();
                    one.put(k, tag.get().get(k));
                    parts.append(k).append('=').append(size(one)).append(' ');
                }
                final CompoundTag d = tag.get().getCompound("terravasta:delta");
                final net.minecraft.nbt.ListTag bt = tag.get().getList("block_ticks", 10);
                LOG.info("[TV test] delta parts (compressed bytes each): {}; changed blocks {}; block ticks {} first {}", parts,
                    d.getIntArray("pos").length, bt.size(), bt.isEmpty() ? "-" : bt.getCompound(0));
                st.phase = 3;
            }
            case 3 -> {
                level.setChunkForced(cp.x, cp.z, true);
                final LevelChunk c = level.getChunk(cp.x, cp.z);
                final long[] now = snapshot(c);
                int diff = 0;
                BlockPos first = null;
                for (int i = 0; i < now.length; i++)
                    if (now[i] != st.expected[i]) {
                        diff++;
                        if (first == null)
                            first = new BlockPos(cp.getMinBlockX() + (i & 15), c.getMinBuildHeight() + (i >> 8), cp.getMinBlockZ() + ((i >> 4) & 15));
                    }
                if (diff > 0)
                    h.fail(diff + " blocks differ after delta reload, first at " + first + ": " + c.getBlockState(first));
                if (!(level.getBlockEntity(st.chestPos) instanceof ChestBlockEntity chest) || chest.getItem(0).getCount() != 7)
                    h.fail("chest contents lost");
                level.setChunkForced(cp.x, cp.z, false);
                LOG.info("[TV test] delta round trip OK: all {} blocks identical, chest kept", now.length);
                h.succeed();
            }
            default -> {}
        }
    }

    private static boolean holderGone(final ServerLevel level, final ChunkPos cp) {
        try {
            final var m = net.minecraft.server.level.ChunkMap.class.getDeclaredMethod("getVisibleChunkIfPresent", long.class);
            m.setAccessible(true);
            final var m2 = net.minecraft.server.level.ChunkMap.class.getDeclaredMethod("getUpdatingChunkIfPresent", long.class);
            m2.setAccessible(true);
            final var map = level.getChunkSource().chunkMap;
            return m.invoke(map, cp.toLong()) == null && m2.invoke(map, cp.toLong()) == null;
        } catch (final ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    private static int size(final CompoundTag tag) {
        try {
            final java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            NbtIo.writeCompressed(tag, out);
            return out.size();
        } catch (final java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    /** Block state ids of the whole chunk, index (y - minY) << 8 | z << 4 | x. */
    private static long[] snapshot(final LevelChunk c) {
        final int h = c.getHeight();
        final long[] out = new long[h * 256];
        final BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        final int minY = c.getMinBuildHeight();
        for (int y = 0; y < h; y++)
            for (int z = 0; z < 16; z++)
                for (int x = 0; x < 16; x++) {
                    final BlockState s = c.getBlockState(m.set(x, minY + y, z));
                    out[(y << 8) | (z << 4) | x] = net.minecraft.world.level.block.Block.getId(s);
                }
        return out;
    }

    private TerraTests() {}
}
