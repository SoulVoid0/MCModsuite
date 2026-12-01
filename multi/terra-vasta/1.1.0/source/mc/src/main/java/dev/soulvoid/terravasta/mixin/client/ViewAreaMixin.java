package dev.soulvoid.terravasta.mixin.client;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ViewArea;
//#if MC >= 12002
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
//#else
//$$import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;
//#endif
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/**
 * Vanilla keeps a render section (with five GPU buffers) for every 16-block section of the full world height inside
 * the render distance: 158 000 of them for a 4064-tall world at 12 chunks. Vanilla already skips sections more than
 * render distance above or below the camera, so this keeps only that vertical window and slides it with the camera.
 * Worlds no taller than the window are unchanged.
 */
@Mixin(ViewArea.class)
public abstract class ViewAreaMixin {

//#if MC >= 12002
    @Unique private static final String GET_AT = "getRenderSectionAt";
//#else
//$$    @Unique private static final String GET_AT = "getRenderChunkAt";
//#endif

    @Shadow @Final protected Level level;
//#if MC >= 12002
    @Shadow protected int sectionGridSizeY;
    @Shadow protected int sectionGridSizeX;
    @Shadow protected int sectionGridSizeZ;
    @Shadow public SectionRenderDispatcher.RenderSection[] sections;
//#else
//$$    @Shadow protected int chunkGridSizeY;
//$$    @Shadow protected int chunkGridSizeX;
//$$    @Shadow protected int chunkGridSizeZ;
//$$    @Shadow public ChunkRenderDispatcher.RenderChunk[] chunks;
//#endif

    @Unique private boolean terravasta$window;
    @Unique private int terravasta$base; // lowest section Y in the window

//#if MC >= 12002
    @Shadow
    private int getSectionIndex(final int x, final int y, final int z) {
        throw new AssertionError();
    }
//#else
//$$    @Shadow
//$$    private int getChunkIndex(final int x, final int y, final int z) {
//$$        throw new AssertionError();
//$$    }
//$$
//$$    @Unique private int sectionGridSizeX, sectionGridSizeY, sectionGridSizeZ; // mirrors, see terravasta$sync
//$$    @Unique private ChunkRenderDispatcher.RenderChunk[] sections;
//$$
//$$    @Unique
//$$    private int getSectionIndex(final int x, final int y, final int z) {
//$$        return getChunkIndex(x, y, z);
//$$    }
//#endif

    /** Old versions name the grid fields after chunks: copy them into the section-named mirrors. */
    @Unique
    private void terravasta$sync() {
//#if MC < 12002
//$$        sectionGridSizeX = chunkGridSizeX;
//$$        sectionGridSizeY = chunkGridSizeY;
//$$        sectionGridSizeZ = chunkGridSizeZ;
//$$        sections = chunks;
//#endif
    }

    @Inject(method = "setViewDistance", at = @At("TAIL"))
    private void terravasta$window(final int distance, final CallbackInfo ci) {
//#if MC >= 12102
        final int win = Math.max(2 * (distance + 1) + 1, Mth.smallestEncompassingPowerOfTwo(2 * distance + 1) + 1);
//#else
//$$        final int win = 2 * (distance + 1) + 1;
//#endif
        terravasta$window = level.getSectionsCount() > win;
        if (terravasta$window) {
//#if MC >= 12002
            sectionGridSizeY = win;
//#else
//$$            chunkGridSizeY = win;
//#endif
        }
        terravasta$sync();
        terravasta$base = level.getMinSection();
    }

//#if MC >= 12102
    @Shadow private net.minecraft.core.SectionPos cameraSectionPos;
    @Shadow private int viewDistance;
    @Shadow @Final protected net.minecraft.client.renderer.LevelRenderer levelRenderer;

    @Inject(method = "repositionCamera", at = @At("HEAD"), cancellable = true)
    private void terravasta$reposition(final net.minecraft.core.SectionPos cam, final CallbackInfo ci) {
        if (!terravasta$window)
            return;
        ci.cancel();
        terravasta$base = Mth.clamp(cam.y() - sectionGridSizeY / 2, level.getMinSection(), level.getMaxSection() - sectionGridSizeY);
        for (int i = 0; i < sectionGridSizeX; i++) {
            final int x0 = cam.x() - viewDistance, x = x0 + Math.floorMod(i - x0, sectionGridSizeX);
            for (int l = 0; l < sectionGridSizeZ; l++) {
                final int z0 = cam.z() - viewDistance, z = z0 + Math.floorMod(l - z0, sectionGridSizeZ);
                for (int o = 0; o < sectionGridSizeY; o++) {
                    final int y = terravasta$base + Math.floorMod(o - terravasta$base, sectionGridSizeY);
                    final SectionRenderDispatcher.RenderSection s = sections[getSectionIndex(i, o, l)];
                    final long node = net.minecraft.core.SectionPos.asLong(x, y, z);
                    if (s.getSectionNode() != node)
                        s.setSectionNode(node);
                }
            }
        }
        cameraSectionPos = cam;
        levelRenderer.getSectionOcclusionGraph().invalidate();
    }

    /** Every lookup (setDirty, getRenderSectionAt, the occlusion graph) goes through here. */
    @Inject(method = "getRenderSection(III)Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;", at = @At("HEAD"), cancellable = true)
    private void terravasta$section(final int x, final int y, final int z, final CallbackInfoReturnable<SectionRenderDispatcher.RenderSection> cir) {
        if (!terravasta$window)
            return;
        if (y < terravasta$base || y >= terravasta$base + sectionGridSizeY
            || Math.abs(x - cameraSectionPos.x()) > viewDistance || Math.abs(z - cameraSectionPos.z()) > viewDistance) {
            cir.setReturnValue(null);
            return;
        }
        cir.setReturnValue(sections[getSectionIndex(Math.floorMod(x, sectionGridSizeX), Math.floorMod(y, sectionGridSizeY), Math.floorMod(z, sectionGridSizeZ))]);
    }
//#else
    @Inject(method = "repositionCamera", at = @At("HEAD"), cancellable = true)
    private void terravasta$reposition(final double camX, final double camZ, final CallbackInfo ci) {
        if (!terravasta$window)
            return;
        ci.cancel();
        terravasta$sync();
        final double camY = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().y;
        final int cy = Mth.floor(camY) >> 4;
        terravasta$base = Mth.clamp(cy - sectionGridSizeY / 2, level.getMinSection(), level.getMaxSection() - sectionGridSizeY);
        final int i = Mth.ceil(camX), j = Mth.ceil(camZ);
        final int lx = sectionGridSizeX * 16, lz = sectionGridSizeZ * 16;
        final int bx = i - 8 - lx / 2, bz = j - 8 - lz / 2;
        for (int k = 0; k < sectionGridSizeX; k++) {
            final int x = bx + Math.floorMod(k * 16 - bx, lx);
            for (int k1 = 0; k1 < sectionGridSizeZ; k1++) {
                final int z = bz + Math.floorMod(k1 * 16 - bz, lz);
                for (int k2 = 0; k2 < sectionGridSizeY; k2++) {
                    final int sy = terravasta$base + Math.floorMod(k2 - terravasta$base, sectionGridSizeY);
//#if MC >= 12002
                    final SectionRenderDispatcher.RenderSection s = sections[getSectionIndex(k, k2, k1)];
//#else
//$$                    final ChunkRenderDispatcher.RenderChunk s = sections[getSectionIndex(k, k2, k1)];
//#endif
                    final BlockPos o = s.getOrigin();
                    if (x != o.getX() || sy * 16 != o.getY() || z != o.getZ())
                        s.setOrigin(x, sy * 16, z);
                }
            }
        }
    }

    @Inject(method = "setDirty", at = @At("HEAD"), cancellable = true)
    private void terravasta$setDirty(final int sx, final int sy, final int sz, final boolean main, final CallbackInfo ci) {
        if (!terravasta$window)
            return;
        terravasta$sync();
        ci.cancel();
        if (sy < terravasta$base || sy >= terravasta$base + sectionGridSizeY)
            return;
        sections[getSectionIndex(Math.floorMod(sx, sectionGridSizeX), Math.floorMod(sy, sectionGridSizeY), Math.floorMod(sz, sectionGridSizeZ))]
            .setDirty(main);
    }

    @Inject(method = GET_AT, at = @At("HEAD"), cancellable = true)
//#if MC >= 12002
    private void terravasta$at(final BlockPos pos, final CallbackInfoReturnable<SectionRenderDispatcher.RenderSection> cir) {
//#else
//$$    private void terravasta$at(final BlockPos pos, final CallbackInfoReturnable<ChunkRenderDispatcher.RenderChunk> cir) {
//#endif
        if (!terravasta$window)
            return;
        terravasta$sync();
        final int sy = Math.floorDiv(pos.getY(), 16);
        if (sy < terravasta$base || sy >= terravasta$base + sectionGridSizeY) {
            cir.setReturnValue(null);
            return;
        }
        cir.setReturnValue(sections[getSectionIndex(Mth.positiveModulo(Math.floorDiv(pos.getX(), 16), sectionGridSizeX),
            Math.floorMod(sy, sectionGridSizeY), Mth.positiveModulo(Math.floorDiv(pos.getZ(), 16), sectionGridSizeZ))]);
    }
//#endif
}
