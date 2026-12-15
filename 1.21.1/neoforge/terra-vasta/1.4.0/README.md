# Terra Vasta 1.4.0 (NeoForge 1.21.1)

Realistic world generation and long-distance rendering in one mod.

## New in 1.4.0
- **Villages and structures in the far terrain.** Villages (plains, desert, savanna, snowy, taiga), pillager outposts, woodland mansions, desert and jungle temples, igloos, witch huts and modded surface structures show up as blocky buildings kilometres away, at the exact spots the game will generate them (uses the world's own structure placement rules and biome lists). Singleplayer / LAN host. Option `farTerrain.structures`.
- **Massive caves.** Huge caverns, up to ~800 blocks tall and hundreds wide, with stone pillars, deep under the surface (in addition to the normal tunnels and caverns). Option `worldgen.massiveCaves` (new chunks only).
- **Step up full blocks.** Players walk up 1-block steps without jumping; hold sneak to stop at ledges. Option `player.stepUpFullBlocks` (needs the mod on the server).
- **In-game settings fixed.** The Config button in the mod list opens a settings screen with every option (tooltips explain each one; Done saves).
- **Lower resource use.** The far terrain no longer processes the cells a finer ring covers (about a quarter less vertex work per ring), and the far-biome worker only samples the strip of new cells when a ring moves instead of the whole ring.

## Install
Put `terra-vasta-1.4.0-neoforge-1.21.1.jar` in `mods/`. Create a world with the "Terra Vasta (Realistic)" world type.
