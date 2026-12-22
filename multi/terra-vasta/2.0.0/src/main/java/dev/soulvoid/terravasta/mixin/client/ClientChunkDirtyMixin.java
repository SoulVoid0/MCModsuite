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
 * unbroken run of them is marked as one box (the run plus one section all round), the union the per-section calls would
 * have marked, less the neighbours' sections that hold only air. When a light mod puts the light in while the chunk is unpacked, everything the
 * chunk asks for is marked in one go at the end (hence the priority: its hook must come before ours).
 */
@Mixin(value = ClientPacketListener.class, priority = 1500)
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
        } else if (x == terravasta$x && z == terravasta$z && y < terravasta$base) {
            final long[] old = terravasta$dirty.toLongArray();
            final BitSet was = BitSet.valueOf(old);
            terravasta$dirty.clear();
            for (int k = was.nextSetBit(0); k >= 0; k = was.nextSetBit(k + 1))
                terravasta$dirty.set(k + terravasta$base - y);
            terravasta$base = y;
        } else if (x != terravasta$x || z != terravasta$z) {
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










        final net.minecraft.client.renderer.LevelRenderer lr = Minecraft.getInstance().levelRenderer;
        final ClientLevel level = Minecraft.getInstance().level;
        for (int dz = -1; dz <= 1; dz++)
            for (int dx = -1; dx <= 1; dx++) {
                // in the chunks around it nothing but the light changed: their empty sections (most of a tall world is
                // sky) have nothing to draw again, and a chunk that is not here yet marks itself when it comes
                net.minecraft.world.level.chunk.LevelChunkSection[] around = null;
                if (level != null && (dx != 0 || dz != 0)) {
                    final net.minecraft.world.level.chunk.LevelChunk c = level.getChunkSource().getChunk(terravasta$x + dx, terravasta$z + dz, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false);
                    if (c == null)
                        continue;
                    around = c.getSections();
                }
                for (int a = d.nextSetBit(0); a >= 0; ) {
                    final int b = d.nextClearBit(a) - 1;
                    for (int y = terravasta$base + a - 1; y <= terravasta$base + b + 1; y++) {
                        if (around != null) {
                            final int i = y - level.getMinSection();
                            if (i < 0 || i >= around.length || around[i].hasOnlyAir())
                                continue;
                        }
                        lr.setSectionDirty(terravasta$x + dx, y, terravasta$z + dz);
                    }
                    a = d.nextSetBit(b + 1);
                }
            }

        d.clear();
    }

    /** After the switch to the render thread, which leaves the method by an exception. */
    @Inject(method = "handleLevelChunkWithLight", require = 0, at = @At(value = "INVOKE", shift = At.Shift.AFTER,
        target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/util/thread/BlockableEventLoop;)V"))
    private void terravasta$chunkHead(final net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket packet, final CallbackInfo ci) {
        terravasta$depth = 0; // whatever an exception left behind
        terravasta$dirty.clear();
        terravasta$begin();
    }

    @Inject(method = "handleLevelChunkWithLight", at = @At("TAIL"), require = 0)
    private void terravasta$chunkTail(final net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket packet, final CallbackInfo ci) {
        if (terravasta$depth > 0)
            terravasta$flush();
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
