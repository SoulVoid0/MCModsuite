package dev.soulvoid.terravasta.mixin;

import java.util.stream.Stream;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.heightproviders.HeightProvider;
import net.minecraft.world.level.levelgen.placement.HeightRangePlacement;
import net.minecraft.world.level.levelgen.placement.PlacementContext;

import dev.soulvoid.terravasta.worldgen.TerraWorlds;

/**
 * Ores and other underground features (geodes, dungeons, dripstone, lava lakes...) are placed at absolute heights
 * made for a world whose surface is near Y 64. In Terra Vasta the surface can be thousands of blocks higher or lower,
 * so those heights are read as depths below the local surface instead, and the whole vanilla layering repeats every
 * 384 blocks further down (4 layers), and once more around each deep cavern layer.
 */
@Mixin(HeightRangePlacement.class)
public abstract class HeightRangePlacementMixin {

    private static final int VANILLA_MIN = -64, VANILLA_SURFACE = 64, PERIOD = 384;
    @Shadow @Final private HeightProvider height;

    @Inject(method = "getPositions", at = @At("HEAD"), cancellable = true)
    private void terravasta$relative(final PlacementContext ctx, final RandomSource random, final BlockPos pos,
        final CallbackInfoReturnable<Stream<BlockPos>> cir) {
        final net.minecraft.server.level.ServerLevel lvl = ctx.getLevel().getLevel();
        final dev.soulvoid.terravasta.core.terrain.TerrainModel model = lvl == null ? null : TerraWorlds.model(lvl);
        if (model == null)
            return;
        final int minY = ctx.getMinBuildHeight();
        int y = height.sample(random, ctx);
        // heights given relative to the world bottom (above_bottom) come out near minY: read them as vanilla's
        if (y < VANILLA_MIN && minY < VANILLA_MIN)
            y = VANILLA_MIN + (y - minY);
        final int depth = VANILLA_SURFACE - y; // below the surface of a vanilla world
        // the terrain model, not the heightmap: neighbours' features change heightmaps, and a chunk regenerated for a
        // delta save must place every feature exactly where it was the first time
        final int surface = (int) Math.floor(model.height(pos.getX(), pos.getZ()));
        final int x = pos.getX(), z = pos.getZ(), floor = minY + 4;
        final Stream.Builder<BlockPos> out = Stream.builder();
        // at most 8 layers (about 3000 blocks of rock): decorating every 384 blocks of a 30 000-block column is slow
        int k = 0;
        int yy = surface - depth;
        // sculk patches spread hundreds of blocks each and are by far the most expensive feature: one layer only
        final boolean heavy = ctx.topFeature().map(f -> f.feature().value().feature() instanceof net.minecraft.world.level.levelgen.feature.SculkPatchFeature).orElse(false);
        for (; yy > floor && k < (heavy ? 1 : 4); yy -= PERIOD, k++)
            out.add(new BlockPos(x, yy, z));
        // and once more around every massive cavern layer further down, centred on it: the caves the player can
        // reach at any depth have ores, stone variants, dungeons and the rest (solid rock between them stays plain)
        final dev.soulvoid.terravasta.worldgen.CavernLayerCache lc = dev.soulvoid.terravasta.worldgen.CavernLayerCache.CURRENT.get();
        final long key = ((long) (x >> 4) << 32) | ((z >> 4) & 0xffffffffL);
        if (lc.key != key || lc.model != model) {
            // one lookup per chunk (cavern layers drift by a few blocks across a chunk at most)
            lc.n = model.cavernLayers((x & ~15) + 8, (z & ~15) + 8, lc.layers);
            lc.key = key;
            lc.model = model;
        }
        for (int i = 0; i < lc.n && !heavy; i++) {
            final int c = (int) lc.layers[2 * i];
            if (c > surface - 4 * PERIOD)
                continue; // the surface layers already cover it
            final int ly = c + (y - VANILLA_MIN) - 96; // vanilla Y -64 lands 96 below the cavern centre
            // only what the cave reaches: the rest would be buried in solid rock nobody sees
            if (ly > floor && Math.abs(ly - c) <= dev.soulvoid.terravasta.core.terrain.TerrainModel.cavernReach(lc.layers[2 * i + 1]))
                out.add(new BlockPos(x, ly, z));
        }
        cir.setReturnValue(out.build());
    }
}
