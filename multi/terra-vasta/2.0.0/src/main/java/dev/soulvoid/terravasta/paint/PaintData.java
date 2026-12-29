package dev.soulvoid.terravasta.paint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BannerPattern;

import dev.soulvoid.terravasta.core.terrain.Mat;

/**
 * How a painted block looks: the wood it was made of, a colour for each of its eight corners (an eighth of the
 * block each, with hard edges), what each side shows and the patterns printed on it, and how it turns when it is placed.
 *
 * @param corners RGB per corner, {@link #BARE} where the wood shows; index: 1 = east, 2 = top, 4 = south
 * @param faces   per side, in the order of {@code Direction}: down, up, north, south, west, east. North is the front of a
 *                block that turns.
 */
public record PaintData(Block base, List<Integer> corners, List<Face> faces, Mode mode) {

    public static final int BARE = -1, MAX_LAYERS = 6;

    /** What a side is made of. */
    public enum Look implements StringRepresentable {
        PLANKS("planks"), SMOOTH("smooth"), BARK("bark"), STRIPPED("stripped"), END("end");

        public static final Codec<Look> CODEC = StringRepresentable.fromEnum(Look::values);
        private final String name;

        Look(final String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    /** How the paint turns with the block: always the same way, its front towards whoever places it, or up and down as well. */
    public enum Mode implements StringRepresentable {
        LOCKED("locked"), TURNS("turns"), ALL_WAYS("all_ways");

        public static final Codec<Mode> CODEC = StringRepresentable.fromEnum(Mode::values);
        private final String name;

        Mode(final String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public record Layer(Holder<BannerPattern> pattern, int color) {
        public static final Codec<Layer> CODEC = RecordCodecBuilder.create(i -> i.group(
            BannerPattern.CODEC.fieldOf("pattern").forGetter(Layer::pattern), Codec.INT.fieldOf("color").forGetter(Layer::color)).apply(i, Layer::new));
        public static final StreamCodec<RegistryFriendlyByteBuf, Layer> STREAM = StreamCodec.composite(
            BannerPattern.STREAM_CODEC, Layer::pattern, ByteBufCodecs.INT, Layer::color, Layer::new);
    }

    public record Face(Look look, List<Layer> layers) {
        public static final Face PLAIN = new Face(Look.PLANKS, List.of());
        public static final Codec<Face> CODEC = RecordCodecBuilder.create(i -> i.group(
            Look.CODEC.optionalFieldOf("look", Look.PLANKS).forGetter(Face::look),
            Layer.CODEC.sizeLimitedListOf(MAX_LAYERS).optionalFieldOf("layers", List.of()).forGetter(Face::layers)).apply(i, Face::new));
        public static final StreamCodec<RegistryFriendlyByteBuf, Face> STREAM = StreamCodec.composite(
            ByteBufCodecs.idMapper(n -> Look.values()[Math.floorMod(n, Look.values().length)], Look::ordinal), Face::look,
            Layer.STREAM.apply(ByteBufCodecs.list(MAX_LAYERS)), Face::layers, Face::new);
    }

    public static final PaintData PLAIN = new PaintData(Blocks.OAK_PLANKS, Collections.nCopies(8, BARE), Collections.nCopies(6, Face.PLAIN), Mode.TURNS);

    public static final Codec<PaintData> CODEC = RecordCodecBuilder.create(i -> i.group(
        BuiltInRegistries.BLOCK.byNameCodec().optionalFieldOf("base", Blocks.OAK_PLANKS).forGetter(PaintData::base),
        Codec.INT.listOf(8, 8).optionalFieldOf("corners", PLAIN.corners).forGetter(PaintData::corners),
        Face.CODEC.listOf(6, 6).optionalFieldOf("faces", PLAIN.faces).forGetter(PaintData::faces),
        Mode.CODEC.optionalFieldOf("mode", Mode.TURNS).forGetter(PaintData::mode)).apply(i, PaintData::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, PaintData> STREAM = StreamCodec.composite(
        ByteBufCodecs.registry(net.minecraft.core.registries.Registries.BLOCK), PaintData::base,
        ByteBufCodecs.INT.apply(ByteBufCodecs.list(8)), PaintData::corners,
        Face.STREAM.apply(ByteBufCodecs.list(6)), PaintData::faces,
        ByteBufCodecs.idMapper(n -> Mode.values()[Math.floorMod(n, 3)], Mode::ordinal), PaintData::mode, PaintData::new);

    public PaintData {
        corners = corners.size() == 8 ? List.copyOf(corners) : Collections.nCopies(8, BARE);
        faces = faces.size() == 6 ? List.copyOf(faces) : Collections.nCopies(6, Face.PLAIN);
    }

    public PaintData withBase(final Block b) {
        return b == base ? this : new PaintData(b, corners, faces, mode);
    }

    public PaintData withMode(final Mode m) {
        return new PaintData(base, corners, faces, m);
    }

    public PaintData withCorner(final int corner, final int rgb) {
        final List<Integer> c = new ArrayList<>(corners);
        c.set(corner, rgb);
        return new PaintData(base, c, faces, mode);
    }

    public PaintData withAll(final int rgb) {
        return new PaintData(base, Collections.nCopies(8, rgb), faces, mode);
    }

    public PaintData withFace(final int side, final Face f) {
        final List<Face> l = new ArrayList<>(faces);
        l.set(side, f);
        return new PaintData(base, corners, l, mode);
    }

    /** The number of the dye nearest to a paint, plus one; 0 if most of the wood shows. */
    public static int colour(final List<Integer> corners) {
        int r = 0, g = 0, b = 0, n = 0;
        for (final int c : corners)
            if (c != BARE) {
                r += c >> 16 & 255;
                g += c >> 8 & 255;
                b += c & 255;
                n++;
            }
        if (n <= 4)
            return 0;
        int best = 0, off = Integer.MAX_VALUE;
        for (int i = 0; i < Mat.DYES.length; i++) {
            final int dr = r / n - (Mat.DYES[i] >> 16 & 255), dg = g / n - (Mat.DYES[i] >> 8 & 255), db = b / n - (Mat.DYES[i] & 255);
            final int d = dr * dr + dg * dg + db * db;
            if (d < off) {
                off = d;
                best = i + 1;
            }
        }
        return best;
    }

    public int colour() {
        return colour(corners);
    }

    /** The colours mixed the way leather armour mixes its dyes: the mean, as bright as the paints were on average. */
    public static int mix(final int... rgb) {
        int r = 0, g = 0, b = 0, bright = 0;
        for (final int c : rgb) {
            final int cr = c >> 16 & 255, cg = c >> 8 & 255, cb = c & 255;
            bright += Math.max(cr, Math.max(cg, cb));
            r += cr;
            g += cg;
            b += cb;
        }
        final int n = Math.max(1, rgb.length);
        r /= n;
        g /= n;
        b /= n;
        final float mean = (float) bright / n, top = Math.max(1, Math.max(r, Math.max(g, b)));
        return Math.min(255, (int) (r * mean / top)) << 16 | Math.min(255, (int) (g * mean / top)) << 8 | Math.min(255, (int) (b * mean / top));
    }
}
