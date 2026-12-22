package dev.soulvoid.terravasta.worldgen;

import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

import dev.soulvoid.terravasta.core.terrain.Landmarks;

/**
 * What the mod builds on planet worlds (shape 3), as structures, so {@code /locate structure terravasta:abandoned_city}
 * and its like find it. It is all part of the terrain (TerrainModel's ruins); these structures never place anything, they
 * only give the command a name to look up. {@code kind} is one of {@link Landmarks#NAMES}. {@code ChunkGeneratorLocateMixin}
 * answers the search from the terrain model.
 */
public final class CityStructure extends Structure {

    public static final MapCodec<CityStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i
        .group(settingsCodec(i), Codec.STRING.optionalFieldOf("kind", Landmarks.NAMES[0]).forGetter(s -> s.kind)).apply(i, CityStructure::new));
    public static final StructureType<CityStructure> TYPE = () -> CODEC;

    private final String kind;

    public CityStructure(final StructureSettings settings, final String kind) {
        super(settings);
        this.kind = kind;
    }

    /** Index into {@link Landmarks#NAMES}, -1 if there is no such thing. */
    public int landmark() {
        return Landmarks.kind(kind);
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
