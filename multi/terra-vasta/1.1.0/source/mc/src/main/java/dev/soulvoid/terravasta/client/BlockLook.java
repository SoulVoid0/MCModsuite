package dev.soulvoid.terravasta.client;

import java.util.IdentityHashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Average colour of a block's face as the player sees it: the mean of its texture, times its tint. Grass and
 * leaves that Minecraft tints by biome get the biome's grass / foliage colour. Render thread only.
 */
public final class BlockLook {

    /** Untinted colour and the kind of tint of a face. */
    private record Face(int rgb, int tint) {}

    private static final int TINT_NONE = 0, TINT_GRASS = 1, TINT_FOLIAGE = 2, TINT_FIXED = 3;
    private static final Map<BlockState, Face> TOP = new IdentityHashMap<>(), SIDE = new IdentityHashMap<>();

    public static void clear() {
        TOP.clear();
        SIDE.clear();
    }

    /** 0xRRGGBB of the block's top (or side) face in a biome with these grass / foliage colours. */
    public static int color(final BlockState state, final boolean top, final int grass, final int foliage) {
        final Map<BlockState, Face> cache = top ? TOP : SIDE;
        Face f = cache.get(state);
        if (f == null) {
            f = face(state, top ? Direction.UP : Direction.NORTH);
            cache.put(state, f);
        }
        return switch (f.tint >>> 24) {
            case TINT_GRASS -> mul(f.rgb, grass);
            case TINT_FOLIAGE -> mul(f.rgb, foliage);
            case TINT_FIXED -> mul(f.rgb, f.tint & 0xFFFFFF);
            default -> f.rgb;
        };
    }

    private static int mul(final int a, final int b) {
        final int r = ((a >> 16) & 255) * ((b >> 16) & 255) / 255;
        final int g = ((a >> 8) & 255) * ((b >> 8) & 255) / 255;
        final int bl = (a & 255) * (b & 255) / 255;
        return (r << 16) | (g << 8) | bl;
    }

    private static int mapColor(final BlockState s) {
        try {
            return s.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).col;
        } catch (final RuntimeException e) {
            return 0x7F7F7F;
        }
    }

    private static Face face(final BlockState state, final Direction dir) {
//#if MC < 12105
        try {
            final Minecraft mc = Minecraft.getInstance();
            final net.minecraft.client.resources.model.BakedModel model = mc.getBlockRenderer().getBlockModel(state);
            final net.minecraft.util.RandomSource r = net.minecraft.util.RandomSource.create(42L);
            java.util.List<net.minecraft.client.renderer.block.model.BakedQuad> quads = model.getQuads(state, dir, r);
            if (quads.isEmpty())
                quads = model.getQuads(state, null, r);
            if (quads.isEmpty())
                return new Face(mapColor(state), 0);
            final net.minecraft.client.renderer.block.model.BakedQuad q = quads.get(0);
            final int avg = average(q.getSprite());
            if (avg < 0)
                return new Face(mapColor(state), 0);
            if (!q.isTinted())
                return new Face(avg, 0);
            final int tint = mc.getBlockColors().getColor(state, null, null, q.getTintIndex());
            if (tint == -1)
                return new Face(avg, 0);
//#if MC >= 12104
//$$            final int foliageDefault = net.minecraft.world.level.FoliageColor.FOLIAGE_DEFAULT;
//#else
            final int foliageDefault = net.minecraft.world.level.FoliageColor.getDefaultColor();
//#endif
            if (state.is(BlockTags.LEAVES) && tint == foliageDefault)
                return new Face(avg, TINT_FOLIAGE << 24);
//#if MC >= 11904
            if (tint == net.minecraft.world.level.GrassColor.getDefaultColor())
//#else
//$$            if (tint == net.minecraft.world.level.GrassColor.get(0.5, 1.0))
//#endif
                return new Face(avg, TINT_GRASS << 24);
            if (state.is(BlockTags.LEAVES) || state.is(net.minecraft.world.level.block.Blocks.VINE))
                return new Face(avg, (TINT_FIXED << 24) | (tint & 0xFFFFFF));
            return new Face(avg, TINT_GRASS << 24);
        } catch (final RuntimeException e) {
            return new Face(mapColor(state), 0);
        }
//#else
//$$        final boolean leaves = state.is(BlockTags.LEAVES);
//$$        return new Face(leaves ? 0x9a9a9a : mapColor(state), leaves ? TINT_FOLIAGE << 24 : 0);
//#endif
    }

//#if MC < 12105
    private static java.lang.reflect.Field imageField;

    /** Alpha-weighted mean colour of a sprite's pixels, or -1. */
    private static int average(final net.minecraft.client.renderer.texture.TextureAtlasSprite sprite) {
        try {
            final Object contents = sprite.contents();
            if (imageField == null) {
                for (final java.lang.reflect.Field f : contents.getClass().getDeclaredFields())
                    if (f.getType() == com.mojang.blaze3d.platform.NativeImage.class) {
                        f.setAccessible(true);
                        imageField = f;
                        break;
                    }
                if (imageField == null)
                    return -1;
            }
            final com.mojang.blaze3d.platform.NativeImage img = (com.mojang.blaze3d.platform.NativeImage) imageField.get(contents);
            if (img == null)
                return -1;
            final int w = Math.min(img.getWidth(), sprite.contents().width()), h = Math.min(img.getHeight(), sprite.contents().height());
            long r = 0, g = 0, b = 0, a = 0;
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
//#if MC >= 12102
//$$                    final int argb = img.getPixel(x, y);
//$$                    final int pa = argb >>> 24, pr = (argb >> 16) & 255, pg = (argb >> 8) & 255, pb = argb & 255;
//#else
                    final int abgr = img.getPixelRGBA(x, y);
                    final int pa = abgr >>> 24, pb = (abgr >> 16) & 255, pg = (abgr >> 8) & 255, pr = abgr & 255;
//#endif
                    r += (long) pr * pa;
                    g += (long) pg * pa;
                    b += (long) pb * pa;
                    a += pa;
                }
            if (a == 0)
                return -1;
            return (int) (r / a) << 16 | (int) (g / a) << 8 | (int) (b / a);
        } catch (final ReflectiveOperationException | RuntimeException e) {
            return -1;
        }
    }
//#endif

    private BlockLook() {}
}
