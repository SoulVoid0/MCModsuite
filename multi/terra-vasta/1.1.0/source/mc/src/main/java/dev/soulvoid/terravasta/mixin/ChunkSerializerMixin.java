package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;

import dev.soulvoid.terravasta.delta.DeltaStorage;

@Mixin(ChunkSerializer.class)
public abstract class ChunkSerializerMixin {

    @Inject(method = "write", at = @At("RETURN"))
    private static void terravasta$writeDelta(final ServerLevel level, final ChunkAccess chunk, final CallbackInfoReturnable<CompoundTag> cir) {
        LevelChunk lc = null;
        if (chunk instanceof LevelChunk l)
            lc = l;
        else if (chunk instanceof ImposterProtoChunk ip)
            lc = ip.getWrapped();
        if (lc != null)
            DeltaStorage.toDelta(level, lc, cir.getReturnValue());
    }
}
