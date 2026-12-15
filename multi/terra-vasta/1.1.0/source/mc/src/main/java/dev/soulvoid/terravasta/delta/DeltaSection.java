package dev.soulvoid.terravasta.delta;

/** Added to LevelChunkSection: which of its 4096 blocks changed since the chunk finished generating. */
public interface DeltaSection {
    /** Start/stop recording changes. Bits already set (blocks written by neighbouring chunks' features) are kept. */
    void terravasta$setTracking(boolean tracking);

    /** 64 longs (4096 bits, index y<<8 | z<<4 | x) or null when nothing changed. */
    long[] terravasta$changed();

    void terravasta$mark(int index);

    /**
     * True while the section is exactly what worldgen.DeepFill builds from the seed (set when it is built, cleared by
     * the first block that changes in it). Such a section is not saved: loading builds it again (ColumnStorage).
     */
    boolean terravasta$pristine();

    void terravasta$setPristine(boolean pristine);
}
