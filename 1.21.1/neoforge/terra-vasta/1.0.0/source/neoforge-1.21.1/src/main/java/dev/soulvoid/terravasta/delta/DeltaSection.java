package dev.soulvoid.terravasta.delta;

/** Added to LevelChunkSection: which of its 4096 blocks changed since the chunk finished generating. */
public interface DeltaSection {
    void terravasta$setTracking(boolean tracking);

    /** 64 longs (4096 bits, index y<<8 | z<<4 | x) or null when nothing changed. */
    long[] terravasta$changed();

    void terravasta$mark(int index);
}
