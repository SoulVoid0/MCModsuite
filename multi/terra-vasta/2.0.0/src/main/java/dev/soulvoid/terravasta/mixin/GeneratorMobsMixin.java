package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.random.WeightedRandomList;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.chunk.ChunkGenerator;

import dev.soulvoid.terravasta.worldgen.Fauna;
import dev.soulvoid.terravasta.worldgen.Habitats;

/** Animals by place on the planet (worldgen.Fauna) as they appear over time; for new chunks see NaturalSpawnerMixin. */
@Mixin(ChunkGenerator.class)
public abstract class GeneratorMobsMixin {

    @Shadow @Final protected BiomeSource biomeSource;

    @Redirect(method = "getMobsAt", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/biome/MobSpawnSettings;getMobs(Lnet/minecraft/world/entity/MobCategory;)Lnet/minecraft/util/random/WeightedRandomList;"))
    private WeightedRandomList<MobSpawnSettings.SpawnerData> terravasta$byPlace(final MobSpawnSettings settings, final MobCategory of,
        final Holder<Biome> biome, final StructureManager structures, final MobCategory category, final BlockPos pos) {
        final Habitats h = Habitats.of(biomeSource);
        return h == null ? settings.getMobs(of) : Fauna.at(h, biome, category, settings.getMobs(of), pos, false);
    }
}
