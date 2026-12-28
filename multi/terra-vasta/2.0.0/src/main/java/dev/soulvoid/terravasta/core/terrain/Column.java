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

    /** Water surface of the lake this column lies in (shape 2), NaN = no lake. */
    public float lakeLevel = Float.NaN;
    /** Kind of mountain (shape 2): 0 none, 1 fold, 2 fault-block, 3 dome, 4 plateau, 5 volcanic; and how much of it (0..1). */
    public int rock;
    public float rockWeight;

    /** Shape 3: climate zone ({@code Climate.TROPICAL..POLAR}), mean temperature (°C) and rain (mm a year). */
    public int zone;
    public float tempC, rain;
    /** Shape 3: mean temperature this place would have at sea level, and 0..1 how seasonal it is. */
    public float seaC, season;
    /** Shape 3: dominant fault kind near the column ({@code Plates.KIND_*}) and distance to the nearest fault. */
    public int fault;
    public float faultDist;
    /** Shape 3: nearest inactive (ancient) fault: kind, distance and age in million years; 0 kind = none near. */
    public int oldFault;
    public float oldFaultDist = Float.MAX_VALUE, oldFaultAge;
    /** Shape 3: the kind of region ({@code Regions}), and how much of plains it is here (0..1). */
    public int region;
    public float plains;
    /** Shape 3: 1 + class of the road that runs under this column in a tunnel, 0 none. */
    public int tunnel;
    /** Shape 3: which continent (-1 none) and the continent field before coast detail. */
    public int continentId = -1;
    /** Shape 3: river here (pattern | regime | tributary flag, see RiverNet), 0 none. */
    public int riverKind;
    /** Shape 3: inside an abandoned city's built area (1) or on a road bed (road 0..1). */
    public int city;
    public float road;
    /** Shape 3: in a city, distance from its centre over its radius (0 downtown .. 0.9 at the edge). */
    public float cityT;
    /** Shape 3: on a farmstead, 1 + what this part of it is ({@code FarmPlan} kinds), 0 off farms. */
    public int farm;
    /** Shape 3: on the plot of a lone building, 1 + its kind ({@code SitePlan}), 0 elsewhere. */
    public int site;
    /** Shape 3: road surface here: 1 a lane, 2 a country road, 3 a highway, 0 none. */
    public int roadClass;
    /** Shape 3: blocks to the edge of the nearest country road or highway (0 or less on it), if one is near. */
    public float roadDist = Float.MAX_VALUE;
    /** Shape 3: 0..1 how far the ground was levelled for something built here (no overhang noise there). */
    public float smooth;

    // Vanilla multi-noise climate parameters (same ranges as vanilla), so any mod's biomes keep working.
    public float temperature, humidity, continentalness, erosion, weirdness;

    /** Massive cavern layer under this column (filled lazily by the 3D density; NaN = not computed yet). */
    public float cavStrength = Float.NaN, cavY, cavHalf;
    public int cavLayer = Integer.MIN_VALUE;
}
