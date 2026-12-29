package dev.soulvoid.terravasta.worldgen;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatterns;

import dev.soulvoid.terravasta.core.terrain.Mat;
import dev.soulvoid.terravasta.paint.PaintData;
import dev.soulvoid.terravasta.paint.PaintedBlockEntity;

/** The painted blocks of the generated houses: what the design numbers in {@link Mat#design} look like. */
final class CityPaint {

    private static final Block[] WOODS = {Blocks.OAK_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.BIRCH_PLANKS, Blocks.DARK_OAK_PLANKS};
    /** Wallpapers and shop fronts. */
    private static final List<ResourceKey<BannerPattern>> PAPERS = List.of(BannerPatterns.STRIPE_SMALL, BannerPatterns.RHOMBUS_MIDDLE, BannerPatterns.FLOWER, BannerPatterns.STRIPE_CENTER),
        FRONTS = List.of(BannerPatterns.BORDER, BannerPatterns.STRIPE_MIDDLE, BannerPatterns.CIRCLE_MIDDLE, BannerPatterns.CURLY_BORDER);

    private record Saved(RegistryAccess of, Tag[] tags) {}

    private static volatile Saved saved = new Saved(null, null);

    /** The saved form of the painted block at a place. Any thread. */
    static CompoundTag save(final RegistryAccess access, final int x, final int y, final int z, final int design) {
        Saved s = saved;
        if (s.of != access)
            saved = s = new Saved(access, new Tag[4096]);
        Tag paint = s.tags[design];
        if (paint == null)
            s.tags[design] = paint = PaintData.CODEC.encodeStart(access.createSerializationContext(NbtOps.INSTANCE), paint(access, design)).getOrThrow();
        final CompoundTag t = new CompoundTag();
        t.putString("id", "terravasta:painted");
        t.putInt("x", x);
        t.putInt("y", y);
        t.putInt("z", z);
        t.put(PaintedBlockEntity.KEY, paint.copy());
        return t;
    }

    private static List<Integer> corners(final int design) {
        final int a = Mat.DYES[design & 15], low = (design >> 10 & 3) == Mat.FADED ? PaintData.mix(a, Mat.DYES[design >> 4 & 15]) : a;
        final List<Integer> c = new ArrayList<>(8); // faded: the lower half of each block is mixed with another colour
        for (int i = 0; i < 8; i++)
            c.add((i & 2) == 0 ? low : a);
        return c;
    }

    private static final byte[] COLOURS = new byte[4096];

    static {
        for (int i = 0; i < COLOURS.length; i++)
            COLOURS[i] = (byte) PaintData.colour(corners(i));
    }

    /** The colour of a design as the block state has it ({@code PaintedBlocks.COLOUR}). */
    static int colour(final int design) {
        return COLOURS[design];
    }

    private static PaintData paint(final RegistryAccess access, final int design) {
        final int b = Mat.DYES[design >> 4 & 15], how = design >> 10 & 3;
        PaintData p = new PaintData(WOODS[design >> 8 & 3], corners(design), PaintData.PLAIN.faces(), PaintData.Mode.TURNS);
        if (how == Mat.PAPERED) // painted boards outside, wallpaper in the rooms behind them
            p = p.withFace(Direction.SOUTH.get3DDataValue(), printed(access, PAPERS.get(design & 3), b));
        if (how == Mat.PATTERNED)
            p = p.withFace(Direction.NORTH.get3DDataValue(), printed(access, FRONTS.get(design >> 4 & 3), b));
        return p;
    }

    private static PaintData.Face printed(final RegistryAccess access, final ResourceKey<BannerPattern> pattern, final int color) {
        final Holder<BannerPattern> h = access.registryOrThrow(Registries.BANNER_PATTERN).getHolder(pattern).orElse(null);
        return new PaintData.Face(PaintData.Look.SMOOTH, h == null ? List.of() : List.of(new PaintData.Layer(h, color)));
    }

    private CityPaint() {}
}
