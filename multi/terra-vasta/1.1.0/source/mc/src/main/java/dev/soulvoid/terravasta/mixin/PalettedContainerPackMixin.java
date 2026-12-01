package dev.soulvoid.terravasta.mixin;

import java.util.List;
import java.util.Optional;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.IdMap;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;

import dev.soulvoid.terravasta.delta.DeltaStorage;

/**
 * See ChunkSerializerMixin: sections of a chunk saved as a delta are dropped from the tag, so do not pack them. Sections
 * holding a single block or biome are written straight from their one palette entry.
 */
@Mixin(PalettedContainer.class)
public abstract class PalettedContainerPackMixin<T> {

    @Inject(method = "pack", at = @At("HEAD"), cancellable = true)
    private void terravasta$skip(final IdMap<T> registry, final PalettedContainer.Strategy strategy,
        final CallbackInfoReturnable<PalettedContainerRO.PackedData<T>> cir) {
        final PalettedContainer<T> self = (PalettedContainer<T>) (Object) this;
        final int[] n = new int[1];
        // one palette entry: vanilla would hash all 4096 values only to write that single entry and no data
        if (DeltaStorage.SKIP_SECTIONS.get() || !self.maybeHas(t -> ++n[0] > 1))
            cir.setReturnValue(new PalettedContainerRO.PackedData<>(List.of(((PalettedContainer<T>) (Object) this).get(0, 0, 0)), Optional.empty()));
    }
}
