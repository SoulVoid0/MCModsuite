# Terra Vasta 1.5.9 (Minecraft 1.21.1, NeoForge)

Create works in tall worlds, with rope and elevator pulleys that reach from the top of the world to the bottom. Monsters spawn again deep underground, and the nether's biomes follow the overworld's map at 1:8.

## Create

Tested with Create 6.0.10 (with its Flywheel 1.0.6 and Ponder) on NeoForge 21.1.268, together with the full mod list from 1.5.8 (Lithium, ModernFix, Sodium, ImmediatelyFast, FerriteCore, ScalableLux and the rest). It loads, generates and runs with no errors.

- **Pulleys reach the whole world.** Create caps rope length at 384 blocks (the `maxRopeLength` server option). In a Terra Vasta world that cap is raised to 65,536 blocks, so a rope pulley or an elevator pulley goes all the way down to the world bottom. Tested: both pulleys placed at y 89 reach 4,184 blocks down, to the bottom of the world. Ropes still stop at the first solid block, as in Create. In normal (not tall) worlds the Create option is left alone.
- **Performance.** Measured back to back with and without Create, same seed and same flights:

| | without Create | with Create |
|---|---|---|
| server ticks over 50 ms (stalls) | 0 | 0 |
| chunks ready after a long flight | 505 of 529 | 505 of 529 |
| chunks ready after a far teleport, then 20 s later | 494 / 529 | 460 / 529, then 505 |
| chunk decoration (ores, trees, Create ores) | 11.7 – 13.1 ms | 12.9 – 14.4 ms |

Create adds about 1 ms per chunk of decoration (its own ores) and nothing else measurable, with no stalls. Long ropes are drawn by Flywheel as GPU instances, one per block of rope.

## Monsters spawn deep underground

Below about 320 blocks under the surface nothing spawned any more. Two reasons: vanilla only tried spawn spots near the surface band, and deep down the biome is deep dark, which allows no monsters at all.

- Every player deeper down now gets spawn attempts in a band around its own height (within 128 blocks sideways), shared fairly between players.
- Below y −64 (where vanilla's deep dark ends) deep dark uses the normal cave monster list: zombies, skeletons, creepers, spiders, endermen. Vanilla-depth deep dark keeps its no-spawn rule (wardens and sculk stay as they are).

Tested at y −3,345: 0 monsters before, 70 after 40 seconds (creepers, zombies, skeletons, spiders, an enderman, a zombie villager).

## Nether biomes line up with the overworld

The nether biome at (x, z) now comes from the overworld's surface biome at (8x, 8z), so walking through a portal leads to the matching place and biome borders line up at 1:8:

| overworld | nether |
|---|---|
| desert, badlands, savanna, other hot and dry | basalt deltas |
| jungle, swamp, mangrove, bamboo | crimson forest |
| forest, taiga, grove, woodland | warped forest |
| snow, ice, frozen, peaks (anything cold) | soul sand valley |
| plains, oceans, rivers, beaches, everything else | nether wastes |

Only the biomes change; the nether's terrain is its own. Modded overworld biomes are sorted by name and temperature. Turn it off with `worldgen.netherBiomesMatchOverworld = false` in the common config. It applies only when the overworld is Terra Vasta terrain; already generated nether chunks keep their biomes.

Tested: 441 of 441 checked nether spots match the overworld map (plains → nether wastes, savanna → basalt deltas, forest → warped forest, swamp → crimson forest).

Everything from 1.5.8 still holds: the rebuilt chunk storage, no holes, no freezes after a teleport.
