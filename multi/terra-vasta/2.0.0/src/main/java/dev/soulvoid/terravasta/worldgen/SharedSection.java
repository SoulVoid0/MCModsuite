package dev.soulvoid.terravasta.worldgen;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;

/** Implemented by every LevelChunkSection (mixin.SectionSharingMixin). */
public interface SharedSection {
    /** True while the section still uses the shared single-block container (nothing written to it yet). */
    boolean terravasta$isShared();

    /**
     * Gives the section its own, already filled block container with its block counts (world generation builds
     * containers in one go, see DeepRock).
     */
    void terravasta$install(PalettedContainer<BlockState> states, short nonEmpty, short tickingBlocks, short tickingFluids);

    void terravasta$setBiomes(net.minecraft.world.level.chunk.PalettedContainerRO<net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>> biomes);
}
