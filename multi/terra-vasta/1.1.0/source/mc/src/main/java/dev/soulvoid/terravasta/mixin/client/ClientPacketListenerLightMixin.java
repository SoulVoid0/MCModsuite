package dev.soulvoid.terravasta.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import dev.soulvoid.terravasta.TallLight;

/** Before 1.20: the client light engine leaves buried sections of tall worlds out too, see {@link TallLight}. */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerLightMixin {

    @Redirect(method = "enableChunkLight", require = 1,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/LevelChunk;getSections()[Lnet/minecraft/world/level/chunk/LevelChunkSection;"))
    private LevelChunkSection[] terravasta$sections(final LevelChunk chunk) {
        return TallLight.capture(chunk.getSections());
    }

    @Redirect(method = "enableChunkLight", require = 1,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;hasOnlyAir()Z"))
    private boolean terravasta$onlyAir(final LevelChunkSection section) {
        return TallLight.hasOnlyAir(section);
    }
}
