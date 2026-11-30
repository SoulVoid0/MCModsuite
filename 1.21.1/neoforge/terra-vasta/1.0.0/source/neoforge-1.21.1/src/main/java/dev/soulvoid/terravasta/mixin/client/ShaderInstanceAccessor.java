package dev.soulvoid.terravasta.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.renderer.ShaderInstance;

@Mixin(ShaderInstance.class)
public interface ShaderInstanceAccessor {
    @Accessor("lastProgramId")
    static void terravasta$setLastProgramId(final int id) {
        throw new AssertionError();
    }

    @Accessor("lastAppliedShader")
    static void terravasta$setLastAppliedShader(final ShaderInstance s) {
        throw new AssertionError();
    }
}
