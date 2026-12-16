package dev.soulvoid.terravasta.mixin;

import java.util.Optional;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.structures.MineshaftStructure;

import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.worldgen.TerraWorlds;

/**
 * Mineshafts all the way down. Vanilla puts a mineshaft anywhere between the world bottom and sea level, which in a
 * world thousands of blocks deep leaves each depth with almost none. In Terra Vasta worlds every mineshaft goes
 * anywhere from just under the local surface (land or sea floor) down to just above bedrock, and a second set of them
 * (terravasta:deep_mineshafts, told apart by its generation step) brings the number per depth back up. That second set
 * does nothing in other worlds.
 */
@Mixin(MineshaftStructure.class)
public abstract class MineshaftStructureMixin {

    @Inject(method = "findGenerationPoint", at = @At("HEAD"), cancellable = true)
    private void terravasta$deepOnlyInTv(final Structure.GenerationContext ctx,
                                         final CallbackInfoReturnable<Optional<Structure.GenerationStub>> cir) {
        if (((Structure) (Object) this).step() == GenerationStep.Decoration.UNDERGROUND_DECORATION
            && TerraWorlds.model(ctx.randomState()) == null)
            cir.setReturnValue(Optional.empty());
    }

    /**
     * The structure's biome check runs at the stub's position, which vanilla puts at the mineshaft's depth: deep down
     * that is a Terra Vasta deep-cave biome no mineshaft lists, so every deep one was dropped. Check the biome above it.
     */
    @Inject(method = "findGenerationPoint", at = @At("RETURN"), cancellable = true)
    private void terravasta$surfaceBiome(final Structure.GenerationContext ctx,
                                         final CallbackInfoReturnable<Optional<Structure.GenerationStub>> cir) {
        final Optional<Structure.GenerationStub> stub = cir.getReturnValue();
        final TerrainModel model = TerraWorlds.model(ctx.randomState());
        if (model == null || stub == null || stub.isEmpty())
            return;
        final BlockPos p = stub.get().position();
        final int surface = (int) Math.floor(model.height(p.getX(), p.getZ()));
        if (p.getY() < surface - 64)
            cir.setReturnValue(Optional.of(new Structure.GenerationStub(new BlockPos(p.getX(), surface - 32, p.getZ()), stub.get().generator())));
    }

    @Redirect(method = "generatePiecesAndAdjust", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/levelgen/structure/pieces/StructurePiecesBuilder;moveBelowSeaLevel(IILnet/minecraft/util/RandomSource;I)I"))
    private int terravasta$anyDepth(final StructurePiecesBuilder builder, final int seaLevel, final int minY, final RandomSource random,
                                    final int amount, final StructurePiecesBuilder same, final Structure.GenerationContext ctx) {
        final TerrainModel model = TerraWorlds.model(ctx.randomState());
        if (model == null)
            return builder.moveBelowSeaLevel(seaLevel, minY, random, amount);
        final ChunkPos cp = ctx.chunkPos();
        final int surface = (int) Math.floor(model.height(cp.getMiddleBlockX(), cp.getMiddleBlockZ()));
        return builder.moveBelowSeaLevel(surface - 16, minY + 6, random, amount);
    }
}
