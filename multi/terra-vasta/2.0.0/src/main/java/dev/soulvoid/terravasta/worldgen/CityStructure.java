package dev.soulvoid.terravasta.worldgen;

import java.util.Optional;

import com.mojang.serialization.MapCodec;

import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

/**
 * The abandoned cities of planet worlds (shape 3) as a structure, so {@code /locate structure terravasta:abandoned_city}
 * finds them. The cities themselves are part of the terrain (TerrainModel's ruins); this structure never places
 * anything, it only gives the command a name to look up. {@code ChunkGeneratorLocateMixin} answers the search from
 * the terrain model's city list.
 */
public final class CityStructure extends Structure {

    public static final MapCodec<CityStructure> CODEC = simpleCodec(CityStructure::new);
    public static final StructureType<CityStructure> TYPE = () -> CODEC;

    public CityStructure(final StructureSettings settings) {
        super(settings);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(final GenerationContext context) {
        return Optional.empty();
    }

    @Override
    public StructureType<?> type() {
        return TYPE;
    }
}
