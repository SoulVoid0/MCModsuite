package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.MiscOverworldFeatures;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.world.level.storage.ServerLevelData;

import dev.soulvoid.terravasta.worldgen.TvSpawn;

/** Spawn on a road (planet worlds) or dry land in Terra Vasta worlds; also moves an existing spawn that sits in the ocean. */
@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {

    @Inject(method = "setInitialSpawn", at = @At("HEAD"), cancellable = true)
    private static void terravasta$spawn(final ServerLevel level, final ServerLevelData data, final boolean bonusChest,
        final boolean debug, final CallbackInfo ci) {
        if (debug)
            return;
        final TvSpawn.Start start = TvSpawn.find(level);
        if (start == null)
            return;
        TvSpawn.set(level, data, start);
        if (bonusChest)
            level.registryAccess().registry(Registries.CONFIGURED_FEATURE)
                .flatMap(r -> r.getHolder(MiscOverworldFeatures.BONUS_CHEST))
                .ifPresent(f -> f.value().place(level, level.getChunkSource().getGenerator(), level.getRandom(), start.pos()));
        ci.cancel();
    }

    @Inject(method = "prepareLevels", at = @At("HEAD"))
    private void terravasta$fixWetSpawn(final ChunkProgressListener listener, final CallbackInfo ci) {
        final ServerLevel level = ((MinecraftServer) (Object) this).overworld();
        if (TvSpawn.isWet(level, level.getSharedSpawnPos())) {
            final TvSpawn.Start start = TvSpawn.find(level);
            if (start != null)
                level.setDefaultSpawnPos(start.pos(), start.yaw());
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

    /** The nether's biomes follow the overworld's map (worldgen.NetherBiomes). */
    @Inject(method = "createLevels", at = @At("RETURN"))
    private void terravasta$linkNether(final CallbackInfo ci) {
        dev.soulvoid.terravasta.worldgen.NetherBiomes.link((MinecraftServer) (Object) this);
    }
}
