package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.level.lighting.LevelLightEngine;

import dev.soulvoid.terravasta.delta.ColumnStorage;

/**
 * Terra Vasta chunks are saved in their own section format (delta.ColumnStorage): vanilla's stores section heights in
 * a byte, which a world thousands of blocks tall overflows.
 */
@Mixin(value = ChunkSerializer.class, priority = 1100)
public abstract class ChunkSerializerMixin {

    /** Vanilla's section loop does not run for Terra Vasta chunks (it would encode every section, then be thrown away). */
    @Redirect(method = "write",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/lighting/LevelLightEngine;getMaxLightSection()I"))
    private static int terravasta$noVanillaSections(final LevelLightEngine engine, final ServerLevel level, final ChunkAccess chunk) {
        return ColumnStorage.applies(level) ? engine.getMinLightSection() : engine.getMaxLightSection();
    }

    @Inject(method = "write", at = @At("RETURN"))
    private static void terravasta$write(final ServerLevel level, final ChunkAccess chunk, final CallbackInfoReturnable<CompoundTag> cir) {
        if (ColumnStorage.applies(level))
            ColumnStorage.write(level, chunk, cir.getReturnValue());
    }

    @Inject(method = "read", at = @At("HEAD"))
    private static void terravasta$beforeRead(final ServerLevel level, final PoiManager poi,
//#if MC >= 12005
                                              final net.minecraft.world.level.chunk.storage.RegionStorageInfo info,
//#endif
                                              final ChunkPos pos, final CompoundTag tag, final CallbackInfoReturnable<ProtoChunk> cir) {
        ColumnStorage.beforeRead(level, tag);
    }

    @Inject(method = "read", at = @At("RETURN"))
    private static void terravasta$afterRead(final ServerLevel level, final PoiManager poi,
//#if MC >= 12005
                                             final net.minecraft.world.level.chunk.storage.RegionStorageInfo info,
//#endif
                                             final ChunkPos pos, final CompoundTag tag, final CallbackInfoReturnable<ProtoChunk> cir) {
        ColumnStorage.afterRead(level, poi, pos, tag, cir.getReturnValue());
    }
}
