package dev.soulvoid.terravasta.worldgen;

/** Per-thread cavern layers of the chunk being decorated (see HeightRangePlacementMixin). */
public final class CavernLayerCache {
    public static final ThreadLocal<CavernLayerCache> CURRENT = ThreadLocal.withInitial(CavernLayerCache::new);

    public long key = Long.MIN_VALUE;
    public Object model;
    public int n;
    public final float[] layers = new float[128];
}
