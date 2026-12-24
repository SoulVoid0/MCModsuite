package dev.soulvoid.terravasta.mixin.compat;

import java.lang.reflect.Method;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import dev.soulvoid.terravasta.client.SeedGenChunk;

/** Voxy SeedGen: the world it shows to other mods' features keeps the chunks it hands out ({@link SeedGenChunk}). */
@Pseudo
@Mixin(targets = "mobius.voxyseedgen.terrain.TreeGrower$StandIn", remap = false)
public abstract class SeedGenChunkMixin {

    @Unique
    private final SeedGenChunk[] terravasta$chunks = new SeedGenChunk[16];

    @Inject(method = "invoke", at = @At(value = "INVOKE", target = "Lmobius/voxyseedgen/terrain/TreeGrower$StandIn;answer(Lmobius/voxyseedgen/terrain/TreeGrower$StandIn$Call;[Ljava/lang/Object;)Ljava/lang/Object;"), cancellable = true, remap = false, require = 0)
    private void terravasta$chunk(final Object proxy, final Method method, final Object[] args, final CallbackInfoReturnable<Object> cir) {
        if (args == null || args.length != 4 || !(args[2] instanceof ChunkStatus) || !(args[0] instanceof Integer x) || !(args[1] instanceof Integer z))
            return;
        final int at = (x & 3) | (z & 3) << 2;
        final SeedGenChunk c = SeedGenChunk.of(terravasta$chunks[at], (WorldGenLevel) proxy, x, z);
        if (c != null)
            cir.setReturnValue(terravasta$chunks[at] = c);
    }
}
