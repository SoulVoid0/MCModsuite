package dev.soulvoid.terravasta.worldgen;

/** Implemented by every LevelChunkSection (mixin.SectionSharingMixin). */
public interface SharedSection {
    /** True while the section still uses the shared single-block container (nothing written to it yet). */
    boolean terravasta$isShared();
}
