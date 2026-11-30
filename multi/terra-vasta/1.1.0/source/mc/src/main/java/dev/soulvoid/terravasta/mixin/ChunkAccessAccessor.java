package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseChunk;

@Mixin(ChunkAccess.class)
public interface ChunkAccessAccessor {
    @Accessor("noiseChunk")
    NoiseChunk terravasta$getNoiseChunk();

    @Accessor("noiseChunk")
    void terravasta$setNoiseChunk(NoiseChunk chunk);
}
