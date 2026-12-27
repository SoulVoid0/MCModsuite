package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;

import dev.soulvoid.terravasta.worldgen.Habitats;

/** What grows where in a planet world (worldgen.Habitats). Ahead of TerraBlender, which answers for itself when asked from there. */
@Mixin(value = MultiNoiseBiomeSource.class, priority = 500)
public abstract class HabitatSourceMixin implements Habitats.Linked {

    @Unique
    private volatile Habitats terravasta$habitats;

    @Override
    public void terravasta$habitats(final Habitats h) {
        terravasta$habitats = h;
    }

    @Override
    public Habitats terravasta$habitats() {
        return terravasta$habitats;
    }

    @Inject(method = "getNoiseBiome(IIILnet/minecraft/world/level/biome/Climate$Sampler;)Lnet/minecraft/core/Holder;",
        at = @At("HEAD"), cancellable = true)
    private void terravasta$byPlace(final int x, final int y, final int z, final Climate.Sampler sampler, final CallbackInfoReturnable<Holder<Biome>> cir) {
        final Habitats h = terravasta$habitats;
        final Holder<Biome> b = h == null ? null : h.answer(x, y, z, sampler);
        if (b != null)
            cir.setReturnValue(b);
    }
}
