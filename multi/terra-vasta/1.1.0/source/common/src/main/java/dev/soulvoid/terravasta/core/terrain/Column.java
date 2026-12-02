package dev.soulvoid.terravasta.core.terrain;

/** Everything the generator knows about one block column. Mutable; owned by a per-thread cache. */
public final class Column {
    public int x, z;
    /** Surface height (Y of the top solid block, as a float before rounding). */
    public float height;
    /** Elevation relative to sea level (negative = ocean floor depth). */
    public float elevation;
    /** Continent value: below 0 is ocean. */
    public float continent;
    /** 0..1 how much this column belongs to a mountain range. */
    public float mountain;
    /** 0..1 ridge value inside the range. */
    public float ridge;
    /** 0..1 river channel (1 = river bed). */
    public float river;
    /** Overhang/cliff amplitude for the 3D noise near the surface. */
    public float roughness;

    // Vanilla multi-noise climate parameters (same ranges as vanilla), so any mod's biomes keep working.
    public float temperature, humidity, continentalness, erosion, weirdness;

    /** Massive cavern layer under this column (filled lazily by the 3D density; NaN = not computed yet). */
    public float cavStrength = Float.NaN, cavY, cavHalf;
    public int cavLayer = Integer.MIN_VALUE;
}
