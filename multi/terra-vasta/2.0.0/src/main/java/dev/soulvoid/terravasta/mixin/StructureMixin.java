package dev.soulvoid.terravasta.mixin;

import java.util.Optional;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.level.levelgen.structure.Structure;

import dev.soulvoid.terravasta.worldgen.Ruins;
import dev.soulvoid.terravasta.worldgen.TerraWorlds;

/** Villages, outposts and other surface structures keep off the abandoned cities, roads, farms and lone buildings. */
@Mixin(Structure.class)
public abstract class StructureMixin {

    @Inject(method = "findValidGenerationPoint", at = @At("HEAD"), cancellable = true)
    private void terravasta$offRuins(final Structure.GenerationContext ctx, final CallbackInfoReturnable<Optional<Structure.GenerationStub>> cir) {
        final Structure self = (Structure) (Object) this;
        if (Ruins.blocks(TerraWorlds.model(ctx.randomState()), self, ctx.chunkPos().getMiddleBlockX(), ctx.chunkPos().getMiddleBlockZ()))
            cir.setReturnValue(Optional.empty());
    }
}
