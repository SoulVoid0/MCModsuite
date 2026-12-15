package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;

import dev.soulvoid.terravasta.delta.DeltaStorage;

/** Saving is split in two: the changed blocks are captured with the chunk copy (main thread), the tag written later. */
@Mixin(SerializableChunkData.class)
public abstract class ChunkSerializerMixin {

    @Unique
    private CompoundTag terravasta$delta;

    @Inject(method = "copyOf", at = @At("RETURN"))
    private static void terravasta$capture(final ServerLevel level, final ChunkAccess chunk, final CallbackInfoReturnable<SerializableChunkData> cir) {
        LevelChunk lc = null;
        if (chunk instanceof LevelChunk l)
            lc = l;
        else if (chunk instanceof ImposterProtoChunk ip)
            lc = ip.getWrapped();
        if (lc != null)
            ((ChunkSerializerMixin) (Object) cir.getReturnValue()).terravasta$delta = DeltaStorage.capture(level, lc);
    }

    /** A delta chunk's sections are dropped from the tag anyway: don't pack thousands of them first (memory, save time). */
    @org.spongepowered.asm.mixin.injection.Redirect(method = "write", at = @At(value = "FIELD", opcode = org.objectweb.asm.Opcodes.GETFIELD,
        target = "Lnet/minecraft/world/level/chunk/storage/SerializableChunkData;sectionData:Ljava/util/List;"))
    private java.util.List<?> terravasta$sections(final SerializableChunkData self) {
        return terravasta$delta != null ? java.util.List.of() : self.sectionData();
    }

    @Inject(method = "write", at = @At("RETURN"))
    private void terravasta$writeDelta(final CallbackInfoReturnable<CompoundTag> cir) {
        if (terravasta$delta != null)
            DeltaStorage.applyTo(cir.getReturnValue(), terravasta$delta);
        else
            terravasta$writeY(((SerializableChunkData) (Object) this).sectionData(), cir.getReturnValue());
    }

    // ------------------------------------------------------------------ section heights
    // Vanilla saves each section's height as one byte, which only reaches sections -128..127. A tall world has 2048
    // sections: every full save wrapped the heights around and the chunk came back scrambled (sections overwriting
    // each other, most of the column air: the holes down to bedrock). A section whose height does not fit a byte also
    // gets its real height as an int, and is put back at that height when read.

    @Unique
    private static final String Y = "terravasta:y";
    @Unique
    private static final ThreadLocal<int[]> terravasta$realY = new ThreadLocal<>();
    /** Which of those sections held blocks (the others are light only, outside the world: no section). */
    @Unique
    private static final ThreadLocal<boolean[]> terravasta$hasBlocks = new ThreadLocal<>();

    @Unique
    private static void terravasta$writeY(final java.util.List<SerializableChunkData.SectionData> data, final CompoundTag tag) {
        if (!(tag.get("sections") instanceof net.minecraft.nbt.ListTag list))
            return;
        int p = 0;
        for (final SerializableChunkData.SectionData sd : data) {
            // vanilla writes a section only when it has blocks or light, in this order
            if (sd.chunkSection() == null && sd.blockLight() == null && sd.skyLight() == null)
                continue;
            if (p >= list.size() || !(list.get(p) instanceof CompoundTag c)
                || !net.minecraft.nbt.ByteTag.valueOf((byte) sd.y()).equals(c.get("Y"))) {
                org.slf4j.LoggerFactory.getLogger("Terra Vasta").warn("[Terra Vasta] unexpected section list layout, section heights not saved");
                return;
            }
            p++;
            if (sd.y() != (byte) sd.y())
                c.putInt(Y, sd.y());
        }
    }

    /**
     * Before vanilla reads the sections: remember each one's real height (in list order) and give it a byte height
     * vanilla accepts; the real ones go back on below. A chunk saved before this fix gets its heights back from the
     * order: the sections are always written bottom to top with none missing.
     */
    @org.spongepowered.asm.mixin.injection.ModifyVariable(method = "parse", at = @At("HEAD"), argsOnly = true)
    private static CompoundTag terravasta$readY(final CompoundTag tag) {
        terravasta$realY.remove();
        if (!(tag.get("sections") instanceof net.minecraft.nbt.ListTag list) || list.isEmpty())
            return tag;
//#if MC >= 12105
        final int yPos = tag.getIntOr("yPos", 0);
//#else
//$$        final int yPos = tag.getInt("yPos");
//#endif
        boolean marked = false;
        for (final net.minecraft.nbt.Tag t : list)
            if (t instanceof CompoundTag c && c.contains(Y)) {
                marked = true;
                break;
            }
        final int[] real = new int[list.size()];
        java.util.Arrays.fill(real, Integer.MIN_VALUE);
        if (marked) {
            for (int i = 0; i < list.size(); i++)
                if (list.get(i) instanceof CompoundTag c && c.contains(Y))
//#if MC >= 12105
                    real[i] = c.getIntOr(Y, 0);
//#else
//$$                    real[i] = c.getInt(Y);
//#endif
        } else {
            if (yPos >= -128 && yPos + list.size() - 2 <= 127)
                return tag; // a byte holds every height of this world: nothing was lost
            // saved before the fix: count the sections holding blocks up from the bottom section (the light-only ones
            // sit one below and one above the world)
            int k = 0, firstBlocks = -1;
            for (int i = 0; i < list.size(); i++)
                if (list.get(i) instanceof CompoundTag c && c.contains("block_states")) {
                    if (firstBlocks < 0)
                        firstBlocks = i;
                    real[i] = yPos + k++;
                }
            if (firstBlocks < 0)
                return tag;
            for (int i = 0; i < list.size(); i++)
                if (real[i] == Integer.MIN_VALUE)
                    real[i] = i < firstBlocks ? yPos - 1 : yPos + k; // light only, below or above the world
            org.slf4j.LoggerFactory.getLogger("Terra Vasta").info("[Terra Vasta] chunk {},{} was saved with wrapped section heights, restored from their order",
//#if MC >= 12105
                tag.getIntOr("xPos", 0), tag.getIntOr("zPos", 0));
//#else
//$$                tag.getInt("xPos"), tag.getInt("zPos"));
//#endif
        }
        for (int i = 0; i < list.size(); i++)
            if (real[i] != Integer.MIN_VALUE && list.get(i) instanceof CompoundTag c)
                c.putByte("Y", (byte) 0); // any height vanilla reads as inside the world, replaced below
        final boolean[] blocks = new boolean[list.size()];
        for (int i = 0; i < list.size(); i++)
            blocks[i] = list.get(i) instanceof CompoundTag c && c.contains("block_states");
        terravasta$realY.set(real);
        terravasta$hasBlocks.set(blocks);
        return tag;
    }

    @Inject(method = "parse", at = @At("RETURN"))
    private static void terravasta$restoreY(final CallbackInfoReturnable<SerializableChunkData> cir) {
        final int[] real = terravasta$realY.get();
        final boolean[] blocks = terravasta$hasBlocks.get();
        terravasta$hasBlocks.remove();
        terravasta$realY.remove();
        final SerializableChunkData d = cir.getReturnValue();
        if (real == null || d == null)
            return;
        final java.util.List<SerializableChunkData.SectionData> list = d.sectionData();
        if (list.size() != real.length) {
            org.slf4j.LoggerFactory.getLogger("Terra Vasta").warn("[Terra Vasta] unexpected section list layout, section heights not restored");
            return;
        }
        for (int i = 0; i < real.length; i++)
            if (real[i] != Integer.MIN_VALUE) {
                final SerializableChunkData.SectionData sd = list.get(i);
                list.set(i, new SerializableChunkData.SectionData(real[i], blocks[i] ? sd.chunkSection() : null, sd.blockLight(), sd.skyLight()));
            }
    }
}
