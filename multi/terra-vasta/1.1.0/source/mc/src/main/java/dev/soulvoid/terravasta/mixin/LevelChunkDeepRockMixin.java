package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import dev.soulvoid.terravasta.worldgen.DeepRock;

/** Solid rock gets its ores the first time a block in or next to it changes (see {@link DeepRock}). */
@Mixin(LevelChunk.class)
public abstract class LevelChunkDeepRockMixin {

    @Shadow @Final Level level;

    @Inject(method = "setBlockState", at = @At("HEAD"))
//#if MC >= 12105
    private void terravasta$decorateRock(final BlockPos pos, final BlockState state, final int flags,
//#else
//$$    private void terravasta$decorateRock(final BlockPos pos, final BlockState state, final boolean moving,
//#endif
        final CallbackInfoReturnable<BlockState> cir) {
        if (level instanceof ServerLevel sl)
            DeepRock.touch(sl, (LevelChunk) (Object) this, pos);
    }
}
