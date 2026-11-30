package dev.soulvoid.terravasta.delta;

/** Added to LevelChunk. */
public interface DeltaChunk {
    /** Contents = world generation + recorded changes, so the chunk may be saved as a delta. */
    boolean terravasta$tracked();

    void terravasta$setTracked(boolean tracked);

    /** This chunk was regenerated from the seed and its saved changes were put back (not a new chunk). */
    boolean terravasta$restored();
}
