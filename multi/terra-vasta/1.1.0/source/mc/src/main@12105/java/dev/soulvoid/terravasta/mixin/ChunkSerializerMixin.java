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
    }
}
