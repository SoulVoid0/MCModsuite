package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.chunk.LevelChunk;

import dev.soulvoid.terravasta.worldgen.TerraWorlds;

/**
 * Vanilla picks a random height between the world bottom and the surface for each spawn attempt. In a world thousands
 * of blocks deep almost every attempt lands in solid rock, so mobs barely spawn. In Terra Vasta worlds attempts go to
 * the surface and the cave band beneath it, and around the height of every player deeper down (before, nothing ever
 * spawned more than about 320 blocks under the surface).
 */
@Mixin(NaturalSpawner.class)
public abstract class NaturalSpawnerMixin {

    @Inject(method = "getRandomPosWithin", at = @At("RETURN"), cancellable = true)
    private static void terravasta$nearSurface(final Level level, final LevelChunk chunk, final CallbackInfoReturnable<BlockPos> cir) {
        if (!(level instanceof ServerLevel sl) || TerraWorlds.model(sl) == null)
            return;
        final BlockPos p = cir.getReturnValue();
        final int top = chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, p.getX(), p.getZ()) + 1;
        final int bottom = level.getMinBuildHeight();
        final int lo = Math.max(bottom, top - 320);
        // Players deeper down (mobs only spawn 24..128 blocks from a player, so a band under the surface never reaches
        // them): each such player within reach of this chunk gets an equal share of the attempts, in a band around
        // its own height.
        int deep = 0, pick = -1;
        final var players = sl.players();
        for (int i = 0; i < players.size(); i++) {
            final var pl = players.get(i);
            if (pl.isSpectator() || pl.getY() >= lo - 64)
                continue;
            final double dx = pl.getX() - p.getX(), dz = pl.getZ() - p.getZ();
            if (dx * dx + dz * dz > 128 * 128)
                continue;
            deep++;
            if (level.getRandom().nextInt(deep) == 0)
                pick = i; // reservoir sampling: one player, each equally likely
        }
        if (deep > 0 && level.getRandom().nextInt(deep + 1) != 0) {
            final int py = Mth.floor(players.get(pick).getY());
            final int a = Math.max(bottom, py - 64), b = Math.min(top, py + 64);
            if (a <= b) {
                cir.setReturnValue(new BlockPos(p.getX(), Mth.randomBetweenInclusive(level.getRandom(), a, b), p.getZ()));
                return;
            }
        }
        cir.setReturnValue(new BlockPos(p.getX(), Mth.randomBetweenInclusive(level.getRandom(), lo, top), p.getZ()));
    }

    /** The animals a new chunk comes with: by place on the planet (worldgen.Fauna). */
    @org.spongepowered.asm.mixin.injection.Redirect(method = "spawnMobsForChunkGeneration", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/biome/MobSpawnSettings;getMobs(Lnet/minecraft/world/entity/MobCategory;)Lnet/minecraft/util/random/WeightedRandomList;"))
    private static net.minecraft.util.random.WeightedRandomList<net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData> terravasta$animals(
        final net.minecraft.world.level.biome.MobSpawnSettings settings, final net.minecraft.world.entity.MobCategory category,
        final net.minecraft.world.level.ServerLevelAccessor level, final net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biome,
        final net.minecraft.world.level.ChunkPos chunk, final net.minecraft.util.RandomSource random) {
        final dev.soulvoid.terravasta.worldgen.Habitats h = dev.soulvoid.terravasta.worldgen.Habitats.of(level.getLevel());
        if (h == null)
            return settings.getMobs(category);
        final int x = chunk.getMiddleBlockX(), z = chunk.getMiddleBlockZ();
        final BlockPos pos = new BlockPos(x, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG, x, z), z);
        return dev.soulvoid.terravasta.worldgen.Fauna.at(h, biome, category, settings.getMobs(category), pos, true);
    }

    /** The level mobsAt is answering for (it is static and the generator call below does not get it). */
    @org.spongepowered.asm.mixin.Unique
    private static final ThreadLocal<ServerLevel> terravasta$level = new ThreadLocal<>();
    @org.spongepowered.asm.mixin.Unique
    private static final ThreadLocal<BlockPos> terravasta$pos = new ThreadLocal<>();

    @Inject(method = "mobsAt", at = @At("HEAD"))
    private static void terravasta$rememberLevel(final ServerLevel level, final net.minecraft.world.level.StructureManager structures,
                                                 final net.minecraft.world.level.chunk.ChunkGenerator generator, final net.minecraft.world.entity.MobCategory category,



                                                 final BlockPos pos, final net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biome,

                                                 final org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<?> cir) {
        terravasta$level.set(level);
        terravasta$pos.set(pos);
    }

    /**
     * Far below the surface the biome is deep dark nearly everywhere, and deep dark lets no monster spawn: below a few
     * hundred blocks nothing spawned at all. Below the depth where vanilla has deep dark (y -64), monsters use the
     * ordinary cave list (zombies, skeletons, spiders, creepers...) there. Vanilla-depth deep dark keeps its rule.
     */

















    @org.spongepowered.asm.mixin.injection.ModifyArg(method = "mobsAt", index = 0, require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkGenerator;getMobsAt(Lnet/minecraft/core/Holder;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/entity/MobCategory;Lnet/minecraft/core/BlockPos;)"



            + "Lnet/minecraft/util/random/WeightedRandomList;"))

    private static net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> terravasta$deepCaveMobs(
        final net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biome) {
        final ServerLevel level = terravasta$level.get();
        if (level == null || !biome.is(net.minecraft.world.level.biome.Biomes.DEEP_DARK) || TerraWorlds.model(level) == null)
            return biome;
        final BlockPos pos = terravasta$pos.get();
        if (pos == null || pos.getY() >= -64)
            return biome;
        return level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BIOME)
            .get(net.minecraft.world.level.biome.Biomes.DRIPSTONE_CAVES).<net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>>map(h -> h).orElse(biome);
    }
}
