package dev.soulvoid.terravasta.mixin.compat;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

/**
 * Voxy SeedGen lays out the land in the order of a list, the nearest first, and only looks where the player is when it is
 * through with one: the first held the whole circle round where they joined, the next up to 2048 tiles of 64 chunks, ten
 * minutes' work and more. Whoever had moved on saw nothing of it. Now the lists are short, and one is dropped when the
 * player has left the place it was made for.
 */
@Pseudo
@Mixin(targets = "mobius.voxyseedgen.voxy.SeedFill", remap = false)
public abstract class SeedGenNearestMixin {

    /** Chunks. */
    @Unique private static final int TERRAVASTA$AWAY = 16;

    @Shadow(remap = false) @Final private int threads;
    @Shadow(remap = false) @Final private boolean continuous;

    /** The middle of the list being worked through. */
    @Shadow(remap = false) private volatile int centerChunkX;
    @Shadow(remap = false) private volatile int centerChunkZ;

    @Unique
    private int terravasta$list() {
        return Math.max(1, threads) * 8;
    }

    /** Tiles a thread takes at a time. */
    @ModifyVariable(method = "work", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false, require = 0)
    private int terravasta$few(final int batch) {
        return Math.min(batch, 2);
    }

    @Redirect(method = "work", at = @At(value = "INVOKE", target = "Ljava/util/concurrent/atomic/AtomicInteger;getAndAdd(I)I"), remap = false, require = 0)
    private int terravasta$stillThere(final AtomicInteger next, final int batch) {
        final Player player = continuous ? Minecraft.getInstance().player : null;
        if (player != null && Math.max(Math.abs((player.getBlockX() >> 4) - centerChunkX), Math.abs((player.getBlockZ() >> 4) - centerChunkZ)) > TERRAVASTA$AWAY)
            return Integer.MAX_VALUE; // past the end: what is left comes with a later list
        return next.getAndAdd(batch);
    }

    /** What the first list leaves out comes with the next ones. */
    @Inject(method = "tileOrder", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void terravasta$first(final CallbackInfoReturnable<long[]> cir) {
        final long[] all = cir.getReturnValue();
        if (continuous && all != null && all.length > terravasta$list())
            cir.setReturnValue(Arrays.copyOf(all, terravasta$list()));
    }

    @ModifyConstant(method = {"tilesUnwritten", "tilesAskedFor"}, constant = @Constant(intValue = 2048), remap = false, require = 0)
    private int terravasta$next(final int most) {
        return Math.min(most, terravasta$list());
    }
}
