package dev.soulvoid.terravasta.worldgen;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;

/** One shared single-value container per block state / biome (see mixin.SectionSharingMixin). */
public final class SharedSections {

    private static final Map<BlockState, PalettedContainer<BlockState>> STATES = new ConcurrentHashMap<>();
    private static final Map<Holder<Biome>, PalettedContainerRO<Holder<Biome>>> BIOMES = new ConcurrentHashMap<>();

    /** A container holds one value when it serializes to a handful of bytes (bits 0, one palette id, no data). */
    private static boolean single(final PalettedContainerRO<?> c) {
        return c.getSerializedSize() <= 8;
    }

    // nullable: null if not single-valued
    public static PalettedContainer<BlockState> states(final PalettedContainer<BlockState> c) {
        if (c == null || !single(c))
            return null;
        final BlockState s = c.get(0, 0, 0);
        final PalettedContainer<BlockState> shared = STATES.computeIfAbsent(s, k -> unlocked(c.recreate()));
        return shared;
    }

    public static PalettedContainerRO<Holder<Biome>> biomes(final PalettedContainerRO<Holder<Biome>> c) {
        if (c == null)
            return c;
        if (!single(c)) {
            // filled biome containers keep the initial value in their palette, so check the 64 entries themselves
            final Holder<Biome> b = c.get(0, 0, 0);
            for (int i = 1; i < 64; i++)
                if (c.get(i & 3, (i >> 2) & 3, i >> 4) != b)
                    return c;
            if (!(c instanceof PalettedContainer<Holder<Biome>> pc))
                return c;
            return BIOMES.computeIfAbsent(b, k -> unlocked(of(pc, b)));
        }
        final PalettedContainerRO<Holder<Biome>> shared = BIOMES.computeIfAbsent(c.get(0, 0, 0), k -> unlocked(c.recreate()));
        return shared;
    }

    static PalettedContainerRO<Holder<Biome>> ofOne(final PalettedContainer<Holder<Biome>> c) {
        return unlocked(c);
    }

    /** Shared containers are read by many threads (saving, chunk packets) and never written, so they skip the lock check. */
    private static <T> PalettedContainer<T> unlocked(final PalettedContainer<T> c) {
        ((dev.soulvoid.terravasta.mixin.PalettedContainerAccessor) c).terravasta$setThreadingDetector(NO_LOCK);
        return c;
    }

    private static final net.minecraft.util.ThreadingDetector NO_LOCK = new net.minecraft.util.ThreadingDetector("shared") {
        @Override
        public void checkAndLock() {}

        @Override
        public void checkAndUnlock() {}
    };

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static <T> PalettedContainer<T> of(final PalettedContainer<T> like, final T value) {
        final dev.soulvoid.terravasta.mixin.PalettedContainerAccessor a = (dev.soulvoid.terravasta.mixin.PalettedContainerAccessor) like;



        return new PalettedContainer<>((net.minecraft.core.IdMap) a.terravasta$registry(), value, a.terravasta$strategy());

    }

    private SharedSections() {}
}
