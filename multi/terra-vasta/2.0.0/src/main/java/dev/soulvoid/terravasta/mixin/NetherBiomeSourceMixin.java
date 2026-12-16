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

import dev.soulvoid.terravasta.worldgen.NetherBiomes;

/**
 * The nether's biome source in a Terra Vasta world answers from the overworld's map at 1:8 (worldgen.NetherBiomes).
 * Everything that asks for a nether biome goes through here: chunk generation, structures, /locate biome.
 */
@Mixin(MultiNoiseBiomeSource.class)
public abstract class NetherBiomeSourceMixin implements NetherBiomes.Linked {

    @Unique
    private volatile NetherBiomes terravasta$link;

    @Override
    public void terravasta$link(final NetherBiomes link) {
        terravasta$link = link;
    }

    @Override
    public NetherBiomes terravasta$linked() {
        return terravasta$link;
    }

    @Inject(method = "getNoiseBiome(IIILnet/minecraft/world/level/biome/Climate$Sampler;)Lnet/minecraft/core/Holder;",
        at = @At("HEAD"), cancellable = true)
    private void terravasta$fromOverworld(final int x, final int y, final int z, final Climate.Sampler sampler,
                                          final CallbackInfoReturnable<Holder<Biome>> cir) {
        final NetherBiomes l = terravasta$link;
        if (l != null)
            cir.setReturnValue(l.biome(x, z));
    }
}
