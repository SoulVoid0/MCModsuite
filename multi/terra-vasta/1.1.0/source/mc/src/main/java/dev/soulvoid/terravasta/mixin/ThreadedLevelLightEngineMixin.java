package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

import dev.soulvoid.terravasta.TallLight;

/** Before 1.20: buried sections of tall worlds get no light storage, see {@link TallLight}. */
@Mixin(ThreadedLevelLightEngine.class)
public abstract class ThreadedLevelLightEngineMixin {

    @Redirect(method = "*", require = 1,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;getSections()[Lnet/minecraft/world/level/chunk/LevelChunkSection;"))
    private LevelChunkSection[] terravasta$sections(final ChunkAccess chunk) {
        return TallLight.capture(chunk.getSections());
    }

    @Redirect(method = "*", require = 1,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;hasOnlyAir()Z"))
    private boolean terravasta$onlyAir(final LevelChunkSection section) {
        return TallLight.hasOnlyAir(section);
    }
}
