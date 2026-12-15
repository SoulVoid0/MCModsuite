package dev.soulvoid.terravasta.mixin.client;

import java.util.BitSet;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;

/**
 * A chunk arriving marks every one of its sections dirty along with that section's 26 neighbours: once when its
 * light is switched on and once per light layer. In a world hundreds of sections tall that is some 60,000 rebuild
 * requests per chunk, nearly all repeats, made on the render thread, which shows as a hitch while chunks stream in.
 * The same sections are marked here, once each: the sections asked for are collected while the loop runs, then each
 * unbroken run of them is marked as one box (the run plus one section all round), which is exactly the union the
 * per-section calls would have marked.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientChunkDirtyMixin {

    @Unique private final BitSet terravasta$dirty = new BitSet();
    @Unique private int terravasta$base, terravasta$x, terravasta$z, terravasta$depth;

    @Unique
    private void terravasta$begin() {
        terravasta$depth++;
    }

    @Unique
    private void terravasta$mark(final ClientLevel level, final int x, final int y, final int z) {
        if (terravasta$depth == 0) {
            level.setSectionDirtyWithNeighbors(x, y, z);
            return;
        }
        if (terravasta$dirty.isEmpty()) {
            terravasta$x = x;
            terravasta$z = z;
            terravasta$base = y;
        } else if (x != terravasta$x || z != terravasta$z || y < terravasta$base) {
            // not the column this pass started on (does not happen in vanilla): mark it the plain way
            level.setSectionDirtyWithNeighbors(x, y, z);
            return;
        }
        terravasta$dirty.set(y - terravasta$base);
    }

    @Unique
    private void terravasta$flush() {
        if (--terravasta$depth > 0)
            return;
        terravasta$depth = 0;
        final BitSet d = terravasta$dirty;
        if (d.isEmpty())
            return;
//#if MC >= 260200
        final ClientLevel level = Minecraft.getInstance().level;
        for (int a = d.nextSetBit(0); a >= 0; ) {
            final int b = d.nextClearBit(a) - 1;
            if (level != null)
                level.setSectionRangeDirty(terravasta$x - 1, terravasta$base + a - 1, terravasta$z - 1,
                    terravasta$x + 1, terravasta$base + b + 1, terravasta$z + 1);
            a = d.nextSetBit(b + 1);
        }
//#else
//$$        final net.minecraft.client.renderer.LevelRenderer lr = Minecraft.getInstance().levelRenderer;
//$$        for (int a = d.nextSetBit(0); a >= 0; ) {
//$$            final int b = d.nextClearBit(a) - 1;
//$$            for (int y = terravasta$base + a - 1; y <= terravasta$base + b + 1; y++)
//$$                for (int dz = -1; dz <= 1; dz++)
//$$                    for (int dx = -1; dx <= 1; dx++)
//$$                        lr.setSectionDirty(terravasta$x + dx, y, terravasta$z + dz);
//$$            a = d.nextSetBit(b + 1);
//$$        }
//#endif
        d.clear();
    }

    @Inject(method = "enableChunkLight", at = @At("HEAD"), require = 0)
    private void terravasta$enableHead(final CallbackInfo ci) {
        terravasta$begin();
    }

    @Redirect(method = "enableChunkLight", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/multiplayer/ClientLevel;setSectionDirtyWithNeighbors(III)V"))
    private void terravasta$enableMark(final ClientLevel level, final int x, final int y, final int z) {
        terravasta$mark(level, x, y, z);
    }

    @Inject(method = "enableChunkLight", at = @At("TAIL"), require = 0)
    private void terravasta$enableTail(final CallbackInfo ci) {
        terravasta$flush();
    }

    @Inject(method = "readSectionList", at = @At("HEAD"), require = 0)
    private void terravasta$lightHead(final CallbackInfo ci) {
        terravasta$begin();
    }

    @Redirect(method = "readSectionList", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/multiplayer/ClientLevel;setSectionDirtyWithNeighbors(III)V"))
    private void terravasta$lightMark(final ClientLevel level, final int x, final int y, final int z) {
        terravasta$mark(level, x, y, z);
    }

    @Inject(method = "readSectionList", at = @At("TAIL"), require = 0)
    private void terravasta$lightTail(final CallbackInfo ci) {
        terravasta$flush();
    }
}
