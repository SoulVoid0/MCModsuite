package dev.soulvoid.terravasta.net;

import io.netty.buffer.Unpooled;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
//#if MC >= 12005
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
//#endif

import dev.soulvoid.terravasta.TerraVasta;

/**
 * Server -> client: what players have built in a dimension (Builds), for the far terrain. {@code first} starts a new
 * record for the dimension, {@code last} says the record is complete. The body is per chunk: x, z, block count, then
 * per block its position in the chunk (x | z << 4 | (y - minY) << 8) and its block state id.
 */
public record FarBuildsPayload(ResourceLocation dimension, boolean first, boolean last, int minY, byte[] body)
//#if MC >= 12005
    implements CustomPacketPayload
//#endif
{

    public static final ResourceLocation ID = TerraVasta.id("far_builds");

    public void write(final FriendlyByteBuf b) {
        b.writeResourceLocation(dimension);
        b.writeBoolean(first);
        b.writeBoolean(last);
        b.writeVarInt(minY);
        b.writeByteArray(body);
    }

    public static FarBuildsPayload read(final FriendlyByteBuf b) {
        return new FarBuildsPayload(b.readResourceLocation(), b.readBoolean(), b.readBoolean(), b.readVarInt(), b.readByteArray(1 << 24));
    }

    /** Calls the sink for every chunk in the body. */
    public void chunks(final ChunkSink sink) {
        final FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.wrappedBuffer(body));
        while (b.isReadable()) {
            final int cx = b.readVarInt(), cz = b.readVarInt(), n = b.readVarInt();
            final int[] blocks = new int[n * 2];
            for (int i = 0; i < blocks.length; i++)
                blocks[i] = b.readVarInt();
            sink.chunk(cx, cz, blocks);
        }
    }

    public interface ChunkSink {
        /** blocks: (local position, block state id) pairs */
        void chunk(int cx, int cz, int[] blocks);
    }

    /** Builds payloads chunk by chunk. */
    public static final class Writer {
        private final ResourceLocation dim;
        private final boolean first;
        private final FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        private int minY;

        public Writer(final ResourceLocation dim, final boolean first) {
            this.dim = dim;
            this.first = first;
        }

        public void chunk(final int cx, final int cz, final int minY, final Int2IntOpenHashMap blocks) {
            this.minY = minY;
            buf.writeVarInt(cx).writeVarInt(cz).writeVarInt(blocks.size());
            for (final Int2IntMap.Entry e : blocks.int2IntEntrySet())
                buf.writeVarInt(e.getIntKey()).writeVarInt(e.getIntValue());
        }

        public int size() {
            return buf.writerIndex();
        }

        public FarBuildsPayload finish(final boolean last) {
            final byte[] body = new byte[buf.writerIndex()];
            buf.getBytes(0, body);
            buf.release();
            return new FarBuildsPayload(dim, first, last, minY, body);
        }
    }

//#if MC >= 12005
    public static final Type<FarBuildsPayload> TYPE = new Type<>(ID);
    public static final StreamCodec<FriendlyByteBuf, FarBuildsPayload> CODEC = CustomPacketPayload.codec(FarBuildsPayload::write, FarBuildsPayload::read);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
//#endif
}
