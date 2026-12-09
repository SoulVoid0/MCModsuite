package dev.soulvoid.terravasta.mixin;

import java.util.Arrays;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.levelgen.Heightmap;

import dev.soulvoid.terravasta.worldgen.SurfaceFloor;

/**
 * ModernFix (optimize_surface_rules) copies every block of a column into an array before the surface rule runs. In a
 * 32768-tall Terra Vasta column that is 8 million block reads per chunk, which made chunk generation several times
 * slower with ModernFix installed. The surface rule only looks at the top of the column (mixin.SurfaceSystemMixin),
 * so in Terra Vasta worlds only that part is copied. Does nothing when ModernFix is not installed.
 */
@Pseudo
@Mixin(targets = "org.embeddedt.modernfix.world.gen.PrefetchingBlockColumn", remap = false)
public abstract class ModernFixPrefetchMixin {

    @Shadow private BlockState[] states;
    @Shadow private ChunkAccess chunk;
    @Shadow private LevelChunkSection[] sections;
    @Shadow private int minBuildHeight;
    @Shadow private int localX;
    @Shadow private int localZ;

    /** Leading entries of states known to hold a block (the part below the floor is never read, but must not be null). */
    @Unique private int terravasta$primed;
    /** Entries from here to the top are known to be air (0 = nothing known yet). */
    @Unique private int terravasta$airFrom;

    @Inject(method = "prefetch", at = @At("HEAD"), cancellable = true, require = 0)
    private void terravasta$prefetchTop(final ChunkAccess c, final int x, final int z, final CallbackInfo ci) {
        final int floor = SurfaceFloor.get();
        if (floor == Integer.MIN_VALUE || c.getHeight() != states.length)
            return; // not Terra Vasta: ModernFix's own copy
        chunk = c;
        sections = c.getSections();
        minBuildHeight = c.getMinBuildHeight();
        localX = x;
        localZ = z;
        final int len = states.length;
        // one section of margin under the floor, for rules that look a block or two below
        final int first = Math.max(0, ((floor - minBuildHeight) >> 4) - 1);
        final int start = first << 4;
        if (terravasta$primed < start) {
            Arrays.fill(states, terravasta$primed, start, Blocks.STONE.defaultBlockState());
            terravasta$primed = start;
        }
        // everything above the column's highest block is air at this step; copy one section of margin above it
        final int ws = c.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
        final int last = Math.max(first, Math.min(sections.length, ((ws - minBuildHeight) >> 4) + 2));
        final int top = last << 4;
        final BlockState air = Blocks.AIR.defaultBlockState();
        for (int s = first, base = start; s < last; s++, base += 16) {
            final LevelChunkSection sec = sections[s];
            if (sec.hasOnlyAir()) {
                Arrays.fill(states, base, base + 16, air);
                continue;
            }
            final PalettedContainer<BlockState> p = sec.getStates();
            for (int y = 0; y < 16; y++)
                states[base + y] = p.get(x, y, z);
        }
        int airFrom = terravasta$airFrom == 0 ? len : terravasta$airFrom;
        if (top < airFrom)
            Arrays.fill(states, top, airFrom, air);
        terravasta$airFrom = top; // entries below top were just written with real blocks
        ci.cancel();
    }
}
