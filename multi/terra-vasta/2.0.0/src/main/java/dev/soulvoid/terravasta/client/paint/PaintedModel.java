package dev.soulvoid.terravasta.client.paint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;

import dev.soulvoid.terravasta.paint.PaintData;
import dev.soulvoid.terravasta.paint.PaintData.Face;
import dev.soulvoid.terravasta.paint.PaintData.Look;
import dev.soulvoid.terravasta.paint.PaintedBlockEntity;
import dev.soulvoid.terravasta.paint.PaintedBlocks;
import dev.soulvoid.terravasta.paint.Woods;

/**
 * Draws painted blocks. Every shape is made of eight half-size cubes; what is left of their sides is drawn the way the
 * design says, with a colour at each vertex worked out from the colours at the block's corners.
 */
public final class PaintedModel extends BakedModelWrapper<BakedModel> {

    private static final ChunkRenderTypeSet SOLID = ChunkRenderTypeSet.of(RenderType.solid()), BOTH = ChunkRenderTypeSet.of(RenderType.solid(), RenderType.translucent());

    /** The quads of one state in one design: [printed on it][side, 6 for the inside]. */
    record Quads(List<BakedQuad>[] solid, List<BakedQuad>[] prints, boolean printed) {}

    private record Key(BlockState state, PaintData paint) {}

    private static final int CACHE = 4096;
    private static final Map<Key, Quads> QUADS = Collections.synchronizedMap(new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(final Map.Entry<Key, Quads> e) {
            return size() > CACHE;
        }
    });
    private static final Map<BlockState, Integer> MASKS = new ConcurrentHashMap<>();

    public PaintedModel(final BakedModel as) {
        super(as);
    }

    /** Textures were loaded anew. */
    static void clear() {
        QUADS.clear();
        WoodColors.SEEN.clear();
    }

    private static PaintData paint(final ModelData d) {
        final PaintData p = d.get(PaintedBlockEntity.PAINT);
        return p == null ? PaintData.PLAIN : p;
    }

    @Override
    public List<BakedQuad> getQuads(final BlockState state, final Direction side, final RandomSource rand, final ModelData data, final RenderType type) {
        if (state == null)
            return List.of();
        final Quads q = quads(state, paint(data));
        final int i = side == null ? 6 : side.get3DDataValue();
        if (type == null) {
            if (!q.printed)
                return q.solid[i];
            final List<BakedQuad> l = new ArrayList<>(q.solid[i]);
            l.addAll(q.prints[i]);
            return l;
        }
        return type == RenderType.translucent() ? q.prints[i] : type == RenderType.solid() ? q.solid[i] : List.of();
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(final BlockState state, final RandomSource rand, final ModelData data) {
        for (final Face f : paint(data).faces())
            if (!f.layers().isEmpty())
                return BOTH;
        return SOLID;
    }

    @Override
    public TextureAtlasSprite getParticleIcon(final ModelData data) {
        return sprite(paint(data).base(), Direction.NORTH);
    }

    @Override
    public BakedModel applyTransform(final net.minecraft.world.item.ItemDisplayContext ctx, final com.mojang.blaze3d.vertex.PoseStack pose, final boolean left) {
        getTransforms().getTransform(ctx).apply(left, pose);
        return this;
    }

    @Override
    public ItemOverrides getOverrides() {
        return OVERRIDES;
    }

    private static final ItemOverrides OVERRIDES = new ItemOverrides() {
        @Override
        public BakedModel resolve(final BakedModel m, final ItemStack s, final ClientLevel level, final LivingEntity e, final int seed) {
            return m instanceof PaintedModel pm && s.getItem() instanceof BlockItem bi ? new AsItem(pm.originalModel, itemState(bi.getBlock()), PaintedBlocks.paint(s)) : m;
        }
    };

    /** The state an item is drawn in: its front to the side the inventory shows on the right. */
    static BlockState itemState(final Block b) {
        final BlockState s = b.defaultBlockState();
        return b instanceof PaintedBlocks.Stairs ? s.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH) : s;
    }

    /** One painted item. */
    private static final class AsItem extends BakedModelWrapper<BakedModel> {
        private final Quads q;
        private final List<RenderType> types;

        AsItem(final BakedModel as, final BlockState state, final PaintData paint) {
            super(as);
            q = quads(state, paint);
            types = List.of(q.printed ? net.minecraft.client.renderer.Sheets.translucentCullBlockSheet() : net.minecraft.client.renderer.Sheets.cutoutBlockSheet());
        }

        @Override
        public List<BakedQuad> getQuads(final BlockState state, final Direction side, final RandomSource rand) {
            final int i = side == null ? 6 : side.get3DDataValue();
            if (!q.printed)
                return q.solid[i];
            final List<BakedQuad> l = new ArrayList<>(q.solid[i]);
            l.addAll(q.prints[i]);
            return l;
        }

        @Override
        public BakedModel applyTransform(final net.minecraft.world.item.ItemDisplayContext ctx, final com.mojang.blaze3d.vertex.PoseStack pose, final boolean left) {
            getTransforms().getTransform(ctx).apply(left, pose);
            return this;
        }

        @Override
        public List<BakedModel> getRenderPasses(final ItemStack s, final boolean fabulous) {
            return List.of(this);
        }

        @Override
        public List<RenderType> getRenderTypes(final ItemStack s, final boolean fabulous) {
            return types;
        }

        @Override
        public boolean isCustomRenderer() {
            return false;
        }
    }

    // ------------------------------------------------------------------ geometry

    /** All quads of a state, for the preview in the painter's table. */
    static List<BakedQuad> all(final BlockState state, final PaintData paint) {
        final Quads q = quads(state, paint);
        final List<BakedQuad> l = new ArrayList<>();
        for (final List<BakedQuad> s : q.solid)
            l.addAll(s);
        for (final List<BakedQuad> s : q.prints)
            l.addAll(s);
        return l;
    }

    static Quads quads(final BlockState state, final PaintData paint) {
        final Key k = new Key(state, paint);
        Quads q = QUADS.get(k);
        if (q == null)
            QUADS.put(k, q = build(state, paint));
        return q;
    }

    /** The half-size cubes a state is made of: bit x + 2 y + 4 z. */
    private static int mask(final BlockState s) {
        return MASKS.computeIfAbsent(s, st -> {
            int m = 0;
            for (final AABB b : st.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs())
                for (int i = 0; i < 8; i++)
                    if (b.contains(0.25 + 0.5 * (i & 1), 0.25 + 0.5 * (i >> 1 & 1), 0.25 + 0.5 * (i >> 2)))
                        m |= 1 << i;
            return m;
        });
    }

    /** The side of the block the design's front ends up on; north if it does not turn. */
    static Direction front(final BlockState s, final PaintData p) {
        return p.mode() == PaintData.Mode.LOCKED || !(s.getBlock() instanceof PaintedBlocks.Painted b) ? Direction.NORTH : b.front(s);
    }

    /** Turns a vector from the design to the block, {@code out}[3]. */
    static void turn(final Direction front, final float x, final float y, final float z, final float[] out) {
        switch (front) {
            case SOUTH -> set(out, -x, y, -z);
            case EAST -> set(out, -z, y, x);
            case WEST -> set(out, z, y, -x);
            case UP -> set(out, x, -z, y);
            case DOWN -> set(out, x, z, -y);
            default -> set(out, x, y, z);
        }
    }

    private static void back(final Direction front, final float x, final float y, final float z, final float[] out) {
        switch (front) {
            case EAST -> turn(Direction.WEST, x, y, z, out);
            case WEST -> turn(Direction.EAST, x, y, z, out);
            case UP -> turn(Direction.DOWN, x, y, z, out);
            case DOWN -> turn(Direction.UP, x, y, z, out);
            default -> turn(front, x, y, z, out);
        }
    }

    private static void set(final float[] o, final float x, final float y, final float z) {
        o[0] = x;
        o[1] = y;
        o[2] = z;
    }

    static Direction turn(final Direction front, final Direction d) {
        final float[] v = new float[3];
        turn(front, d.getStepX(), d.getStepY(), d.getStepZ(), v);
        return Direction.getNearest(v[0], v[1], v[2]);
    }

    @SuppressWarnings("unchecked")
    private static Quads build(final BlockState state, final PaintData paint) {
        final List<BakedQuad>[] solid = new List[7], prints = new List[7];
        for (int i = 0; i < 7; i++) {
            solid[i] = new ArrayList<>(4);
            prints[i] = new ArrayList<>(0);
        }
        final Direction front = front(state, paint);
        // the shape as the design sees it
        final int world = mask(state);
        int m = 0;
        final float[] v = new float[3];
        for (int i = 0; i < 8; i++) {
            back(front, (i & 1) - 0.5f, (i >> 1 & 1) - 0.5f, (i >> 2) - 0.5f, v);
            if ((world >> i & 1) != 0)
                m |= 1 << ((v[0] > 0f ? 1 : 0) + (v[1] > 0f ? 2 : 0) + (v[2] > 0f ? 4 : 0));
        }
        boolean printed = false;
        for (final Direction d : Direction.values()) {
            final int axis = d.getAxis().ordinal(), up = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0;
            final Face f = paint.faces().get(d.get3DDataValue());
            printed |= !f.layers().isEmpty();
            for (int depth = 0; depth < 2; depth++) { // the side of the block itself, and the one half way in
                final int plane = depth == 0 ? up : 1 - up;
                int open = 0;
                for (int i = 0; i < 4; i++) {
                    final int c = cube(axis, plane, i & 1, i >> 1);
                    if ((m >> c & 1) != 0 && (depth == 0 || (m >> (c ^ 1 << axis) & 1) == 0))
                        open |= 1 << i;
                }
                if (open == 0)
                    continue;
                final float at = depth == 0 ? up : 0.5f;
                final Pen pen = new Pen(paint, f, d, front, axis, at, depth == 0 ? solid[turn(front, d).get3DDataValue()] : solid[6],
                    depth == 0 ? prints[turn(front, d).get3DDataValue()] : prints[6]);
                if (open == 15 && pen.flat())
                    pen.side(0f, 0f, 1f, 1f);
                else
                    for (int i = 0; i < 4; i++)
                        if ((open >> i & 1) != 0)
                            pen.side(0.5f * (i & 1), 0.5f * (i >> 1), 0.5f * (i & 1) + 0.5f, 0.5f * (i >> 1) + 0.5f);
            }
        }
        return new Quads(solid, prints, printed);
    }

    /** Index of the cube at {@code plane} along an axis and (p, q) along the other two. */
    private static int cube(final int axis, final int plane, final int p, final int q) {
        return axis == 0 ? plane | p << 1 | q << 2 : axis == 1 ? plane << 1 | p | q << 2 : plane << 2 | p | q << 1;
    }

    /** Draws parts of one side of the design. */
    private static final class Pen {
        private final PaintData paint;
        private final Face face;
        private final Direction d, front, to;
        private final int axis;
        private final float at;
        private final List<BakedQuad> solid, prints;
        private final TextureAtlasSprite sprite;
        private final boolean bare;
        private final int wood;

        Pen(final PaintData paint, final Face face, final Direction d, final Direction front, final int axis, final float at, final List<BakedQuad> solid,
            final List<BakedQuad> prints) {
            this.paint = paint;
            this.face = face;
            this.d = d;
            this.front = front;
            this.to = turn(front, d);
            this.axis = axis;
            this.at = at;
            this.solid = solid;
            this.prints = prints;
            boolean none = true;
            for (int i = 0; i < 8; i++)
                none &= at == 0.5f || (i >> axis & 1) == (at > 0.5f ? 1 : 0) ? paint.corners().get(i) == PaintData.BARE : true;
            final Block from = Woods.of(paint.base(), face.look());
            final TextureAtlasSprite own = sprite(from, face.look() == Look.END ? Direction.UP : face.look() == Look.PLANKS || face.look() == Look.SMOOTH ? d : Direction.NORTH);
            final TextureAtlasSprite grey = atlas(GreySprites.grey(own.contents().name()));
            bare = none;
            sprite = none || grey == null ? own : grey;
            wood = none || grey == null ? 0xffffff : WoodColors.of(own);
        }

        /** Whether one quad will do: the colour runs evenly over it. */
        boolean flat() {
            if (bare)
                return true;
            final int a = color(0f, 0f), b = color(1f, 0f), c = color(0f, 1f), e = color(1f, 1f);
            for (int s = 0; s <= 16; s += 8)
                if (Math.abs((a >> s & 255) + (e >> s & 255) - (b >> s & 255) - (c >> s & 255)) > 6)
                    return false;
            return true;
        }

        /** The colour at (p, q) of the side, between those of the eight corners. */
        private int color(final float p, final float q) {
            if (bare)
                return 0xffffff;
            final float x = axis == 0 ? at : p, y = axis == 1 ? at : axis == 0 ? p : q, z = axis == 2 ? at : q;
            float r = 0f, g = 0f, b = 0f;
            for (int i = 0; i < 8; i++) {
                final float w = ((i & 1) == 0 ? 1f - x : x) * ((i & 2) == 0 ? 1f - y : y) * ((i & 4) == 0 ? 1f - z : z);
                final int own = paint.corners().get(i), c = own == PaintData.BARE ? wood : own;
                r += w * (c >> 16 & 255);
                g += w * (c >> 8 & 255);
                b += w * (c & 255);
            }
            return Math.round(r) << 16 | Math.round(g) << 8 | Math.round(b);
        }

        void side(final float p0, final float q0, final float p1, final float q1) {
            if (face.look() != Look.SMOOTH)
                quad(solid, sprite, p0, q0, p1, q1, 0f, 0f, 1f, 1f, 0, 0f);
            else {
                // planks without their joints: the clean three rows of a board again and again
                final boolean qIsV = axis != 0; // which of p and q runs down the texture
                final float a = qIsV ? q0 : p0, b = qIsV ? q1 : p1;
                for (int i = 0; i < 6; i++) {
                    final float s = Math.max(a, i * 3 / 16f), e = Math.min(b, Math.min(16, i * 3 + 3) / 16f);
                    if (e - s < 0.001f)
                        continue;
                    final float shift = i * 3 / 16f;
                    if (qIsV)
                        quad(solid, sprite, p0, s, p1, e, 0f, shift, 1f, 1f, 1, 0f);
                    else
                        quad(solid, sprite, s, q0, e, q1, 0f, shift, 1f, 1f, 1, 0f);
                }
            }
            for (int i = 0; i < face.layers().size(); i++) {
                final TextureAtlasSprite s = atlas(face.layers().get(i).pattern().value().assetId().withPrefix("entity/banner/"));
                if (s != null) // a banner is 20 x 40 pixels of a 64 x 64 texture
                    quad(prints, s, p0, q0, p1, q1, 1 / 64f, 1 / 64f, 20 / 64f, 40 / 64f, 2 | face.layers().get(i).color() << 2, 0.0008f * (i + 1));
            }
        }

        /**
         * One quad from (p0, q0) to (p1, q1). Its texture is the part of the sprite from (tu, tv), tw x th in size, that would
         * cover the whole side.
         *
         * @param kind 0 as it is, 1 shifted up by tv (smooth planks), 2 a print in the colour above bit 2
         */
        private void quad(final List<BakedQuad> out, final TextureAtlasSprite s, final float p0, final float q0, final float p1, final float q1, final float tu, final float tv,
                          final float tw, final float th, final int kind, final float lift) {
            final float[][] c = {{p0, q0}, {p1, q0}, {p1, q1}, {p0, q1}};
            final float[][] pos = new float[4][3];
            final float[] uv = new float[8];
            final int[] col = new int[4];
            final float off = (d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : -1) * lift;
            for (int i = 0; i < 4; i++) {
                final float p = c[i][0], q = c[i][1];
                final float x = axis == 0 ? at + off : p, y = axis == 1 ? at + off : axis == 0 ? p : q, z = axis == 2 ? at + off : q;
                turn(front, x - 0.5f, y - 0.5f, z - 0.5f, pos[i]);
                final float u = switch (d) {
                    case NORTH -> 1f - x;
                    case WEST -> z;
                    case EAST -> 1f - z;
                    default -> x;
                };
                // rows are counted from the bottom for smooth planks, so that they are cut where the quads are
                float t = switch (d) {
                    case UP -> z;
                    case DOWN -> kind == 1 ? z : 1f - z;
                    default -> kind == 1 ? y : 1f - y;
                };
                if (kind == 1)
                    t = Math.max(0f, Math.min(3 / 16f, t - tv)) - tv;
                uv[2 * i] = s.getU(tu + tw * u);
                uv[2 * i + 1] = s.getV(tv + th * t);
                col[i] = (kind & 3) == 2 ? kind >> 2 & 0xffffff : color(p, q);
            }
            emit(out, s, pos, uv, col);
        }

        /** Puts the corners in the order the game expects on this side (its shading goes by it). */
        private void emit(final List<BakedQuad> out, final TextureAtlasSprite s, final float[][] pos, final float[] uv, final int[] col) {
            // is it wound the right way round, seen from outside?
            final float ax = pos[1][0] - pos[0][0], ay = pos[1][1] - pos[0][1], az = pos[1][2] - pos[0][2];
            final float bx = pos[2][0] - pos[0][0], by = pos[2][1] - pos[0][1], bz = pos[2][2] - pos[0][2];
            final float n = (ay * bz - az * by) * to.getStepX() + (az * bx - ax * bz) * to.getStepY() + (ax * by - ay * bx) * to.getStepZ();
            final int step = n > 0f ? 1 : 3;
            int first = 0;
            float best = -9f;
            for (int i = 0; i < 4; i++) {
                final float x = pos[i][0], y = pos[i][1], z = pos[i][2];
                final float score = switch (to) {
                    case DOWN -> z - x;
                    case UP -> -x - z;
                    case NORTH -> x + y;
                    case SOUTH -> y - x;
                    case WEST -> y - z;
                    case EAST -> y + z;
                };
                if (score > best) {
                    best = score;
                    first = i;
                }
            }
            final QuadBakingVertexConsumer b = new QuadBakingVertexConsumer();
            b.setSprite(s);
            b.setDirection(to);
            b.setShade(true);
            b.setHasAmbientOcclusion(true);
            b.setTintIndex(-1);
            for (int k = 0; k < 4; k++) {
                final int i = first + k * step & 3;
                b.addVertex(pos[i][0] + 0.5f, pos[i][1] + 0.5f, pos[i][2] + 0.5f).setColor(col[i] >> 16 & 255, col[i] >> 8 & 255, col[i] & 255, 255)
                    .setUv(uv[2 * i], uv[2 * i + 1]).setUv2(0, 0).setNormal(to.getStepX(), to.getStepY(), to.getStepZ());
            }
            out.add(b.bakeQuad());
        }
    }

    // ------------------------------------------------------------------ textures

    // nullable
    static TextureAtlasSprite atlas(final ResourceLocation id) {
        final TextureAtlasSprite s = Minecraft.getInstance().getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS).getSprite(id);
        return s.contents().name().equals(MissingTextureAtlasSprite.getLocation()) ? null : s;
    }

    /** What a block shows on a side. */
    static TextureAtlasSprite sprite(final Block b, final Direction side) {
        final BlockState s = b.defaultBlockState();
        final BakedModel m = Minecraft.getInstance().getBlockRenderer().getBlockModel(s);
        final List<BakedQuad> q = m.getQuads(s, side, RandomSource.create(42L), ModelData.EMPTY, null);
        return q.isEmpty() ? m.getParticleIcon(ModelData.EMPTY) : q.get(0).getSprite();
    }

    /** The mean colour of a sprite, as it has to be on a grey one to look like the wood. */
    static final class WoodColors {
        private static final Map<ResourceLocation, Integer> SEEN = new ConcurrentHashMap<>();

        static int of(final TextureAtlasSprite s) {
            return SEEN.computeIfAbsent(s.contents().name(), k -> {
                long r = 0, g = 0, b = 0;
                final int w = s.contents().width(), h = s.contents().height();
                for (int y = 0; y < h; y++)
                    for (int x = 0; x < w; x++) {
                        final int c = s.getPixelRGBA(0, x, y);
                        r += c & 255;
                        g += c >> 8 & 255;
                        b += c >> 16 & 255;
                    }
                final float n = w * h * 222f / 255f;
                return Math.min(255, Math.round(r / n)) << 16 | Math.min(255, Math.round(g / n)) << 8 | Math.min(255, Math.round(b / n));
            });
        }
    }
}
