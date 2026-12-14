# Terra Vasta 1.5.10 (Minecraft 1.21.1, NeoForge)

Biomes O' Plenty works in Terra Vasta worlds, and what you build now shows up in the far terrain, block by block, after the world is saved.

## Biomes O' Plenty

Before this version Biomes O' Plenty loaded but none of its biomes ever generated in a Terra Vasta world: TerraBlender (which BOP uses to add its biomes) only adds them to dimension types it knows, and Terra Vasta's tall overworld was not one of them. It is now.

Tested with Biomes O' Plenty 21.1.0.14, TerraBlender 4.1.0.8 and GlitchCore 2.1.0.2, together with Create and the full mod list from 1.5.8:

- Of 6,400 surface spots sampled over a 30,000 block wide area, 3,160 are BOP biomes (30 different ones, from orchards and redwood forests to volcanic plains and bayous). The rest are vanilla.
- BOP's own ground and trees generate: volcanic plains have black sand and mossy black sand, orchards have flowering oak leaves.
- **The nether uses BOP's nether biomes too**, still lined up with the overworld at 1:8: volcanic land becomes erupting inferno, crags and cliffs crystalline chasm, fungal and mystic land undergrowth, BOP's marshes, bogs and bayous visceral heap, dead forests and wastelands withered abyss. Everything else maps as in 1.5.9. Tested: 441 of 441 checked nether spots match the overworld map.
- Speed is unchanged: chunk generation 55–72 ms per chunk and decoration 9–12 ms with BOP, 505 of 529 chunks ready after a long flight and after a far teleport, no server stalls.

## What you build shows in the far terrain

Every block a player places is remembered (and forgotten again when a player breaks it). Each time the world is saved (autosave, pausing, leaving the world, a server shutdown or restart), the record is checked against the world, written to `<world>/terravasta/builds/`, and sent to the players. When you join, you get it at once. The far terrain then draws your builds as real blocks with their own colours: one cube per block up to 1 km away, then 2, 4 and 8 block cubes further out, always finer than the terrain around them. Where the game draws the real chunks, the far copy is hidden.

- Counted: solid blocks (walls, floors, glass, fences, slabs, stairs...). Not counted: flowers, torches, rails and other blocks you can walk through.
- Only blocks placed by players (and Create deployers) count. Blocks placed with /fill, /setblock, WorldEdit or a Create schematicannon do not.
- Tested: a 9 x 9 tower 41 blocks tall (1,361 blocks placed, one broken again): 1,360 recorded, saved in a 3 KB file, sent and drawn; visible from 320 and 700 blocks away. After closing the game and opening the world again, all 1,360 blocks came back at once.
- Options: `farTerrain.recordBuilds` (common config) and `farTerrain.builds` (client config).
- Works on Fabric too; Forge clients do not get the builds.

## Fixed: freeze when going to the nether

Arriving in the nether froze the server for one to three seconds (in 1.5.9 as well). The nether's chunks are generated behind the queue of tall overworld chunks, and the player's water check waited for them. Every dimension of a Terra Vasta world now waits for chunks the way the overworld does. Tested: no server stall on the way to the nether.

Everything from 1.5.9 still holds: Create pulleys reach the world bottom, monsters spawn deep down, nether biomes follow the overworld at 1:8.
