# Terra Vasta 1.5.2 (Minecraft 1.21.1, NeoForge)

Faster generation of new terrain.

- Biomes are sampled in full detail only around the surface. Deep rock gets one lookup per section and open sky reuses the surface biome. Vanilla did 64 lookups for every one of the 2,048 sections in a Tall column.
- Deep cavern sections are carved straight from the terrain model instead of going through vanilla's full noise fill.
- Ore layers repeat at most 8 times (down to about 3,000 blocks below the surface).
- Saving skips the per-block encoding of sections that hold a single block or biome (most of a tall column).

Measured in the test world: about 10 chunks per second generated, up from about 6.6 in 1.5.1. Ores, caverns and far terrain checks unchanged.
