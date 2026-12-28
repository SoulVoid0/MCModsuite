package dev.soulvoid.terravasta.mixin.compat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.client.color.block.BlockColor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;

import dev.soulvoid.terravasta.client.VoxyTint;

/** Voxy asks for the one colour a block has in a biome; in planet worlds the place decides ({@link VoxyTint}). */
@Pseudo
@Mixin(targets = "me.cortex.voxy.client.core.model.ModelFactory", remap = false)
public abstract class VoxyColourMixin {

    @WrapMethod(method = "captureColourConstant", remap = false, require = 0)
    private static int terravasta$byPlace(final BlockColor colours, final BlockState state, final Biome biome, final Operation<Integer> voxy) {
        VoxyTint.asking(true);
        final int colour;
        try {
            colour = voxy.call(colours, state, biome);
        } finally {
            if (VoxyTint.isAsking())
                VoxyTint.asking(false);
        }
        // a block that makes something else of the colour it gets cannot work with a marker
        return VoxyTint.isMarker(colour) ? colour : voxy.call(colours, state, biome);
    }
}
