package dev.soulvoid.terravasta;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

import net.minecraft.world.level.chunk.LevelChunkSection;

import dev.soulvoid.terravasta.mixin.LevelChunkSectionAccessor;

/**
 * Before 1.20 the light engine keeps light arrays for every non-empty section and copies its whole section map on
 * each update: with thousands of solid sections per column it runs out of memory. In tall worlds, solid sections
 * buried under at least {@link #COVER} more solid sections get no light storage (they are dark anyway; sections holding a light source are kept); a block
 * change in one turns its light storage on again (LevelLightEngineMixin).
 */
public final class TallLight {
    /** Full sections above a section before it is left out. */
    public static final int COVER = 4;
    private static final int TALL = 1024;

    private static final ThreadLocal<Set<LevelChunkSection>> SKIP = ThreadLocal.withInitial(() -> Collections.emptySet());

    /** Called with a chunk's section array right before vanilla loops over it to enable light. */
    public static LevelChunkSection[] capture(final LevelChunkSection[] sections) {
        if (sections.length * 16 < TALL) {
            SKIP.set(Collections.emptySet());
            return sections;
        }
        final Set<LevelChunkSection> skip = Collections.newSetFromMap(new IdentityHashMap<>());
        int fullAbove = 0;
        for (int i = sections.length - 1; i >= 0; i--) {
            final LevelChunkSection s = sections[i];
            final boolean full = s != null && ((LevelChunkSectionAccessor) s).terravasta$nonEmpty() >= 4096;
            if (full && fullAbove >= COVER && !s.maybeHas(st -> st.getLightEmission() > 0))
                skip.add(s);
            fullAbove = full ? fullAbove + 1 : 0;
        }
        SKIP.set(skip);
        return sections;
    }

    /** hasOnlyAir as the light setup should see it. */
    public static boolean hasOnlyAir(final LevelChunkSection s) {
        return s.hasOnlyAir() || SKIP.get().contains(s);
    }

    private TallLight() {}
}
