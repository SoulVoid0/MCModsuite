package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.MiscOverworldFeatures;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.LevelLoadListener;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.level.storage.ServerLevelData;

import dev.soulvoid.terravasta.worldgen.TvSpawn;

/** Spawn on dry land in Terra Vasta worlds; also moves an existing spawn that sits in the ocean. */
@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {

    @Inject(method = "setInitialSpawn", at = @At("HEAD"), cancellable = true)
    private static void terravasta$spawn(final ServerLevel level, final ServerLevelData data, final boolean bonusChest,
        final boolean debug, final LevelLoadListener listener, final CallbackInfo ci) {
        if (debug)
            return;
        final BlockPos pos = TvSpawn.find(level);
        if (pos == null)
            return;
        data.setSpawn(LevelData.RespawnData.of(level.dimension(), pos, 0.0F, 0.0F));
        if (bonusChest)
            level.registryAccess().lookup(
//#if MC >= 260300
                Registries.FEATURE)
//#else
//$$                Registries.CONFIGURED_FEATURE)
//#endif
                .flatMap(r -> r.get(MiscOverworldFeatures.BONUS_CHEST))
                .ifPresent(f -> f.value().place(level, level.getChunkSource().getGenerator(), level.getRandom(), pos));
        ci.cancel();
    }

    @Inject(method = "prepareLevels", at = @At("HEAD"))
    private void terravasta$fixWetSpawn(final CallbackInfo ci) {
        final ServerLevel level = ((MinecraftServer) (Object) this).overworld();
        final LevelData.RespawnData r = level.getRespawnData();
        if (TvSpawn.isWet(level, r.pos())) {
            final BlockPos pos = TvSpawn.find(level);
            if (pos != null)
                level.setRespawnData(LevelData.RespawnData.of(level.dimension(), pos, r.yaw(), r.pitch()));
        }
    }

    /** Picks the block position packing for this world before any of its levels exist (see TallWorlds). */
    @Inject(method = "createLevels", at = @At("HEAD"))
    private void terravasta$packing(final CallbackInfo ci) {
        boolean wide = true;
        for (final net.minecraft.world.level.dimension.LevelStem stem
            : ((MinecraftServer) (Object) this).registryAccess().registryOrThrow(Registries.LEVEL_STEM)) {
            final net.minecraft.world.level.dimension.DimensionType t = stem.type().value();
            wide &= dev.soulvoid.terravasta.TallWorlds.fitsWide(t.minY(), t.height());
        }
        dev.soulvoid.terravasta.TallWorlds.use(!wide);
    }
}
