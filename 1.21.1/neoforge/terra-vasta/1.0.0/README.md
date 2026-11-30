# Terra Vasta 1.0.0

Realistic world generation and long-distance rendering in one mod. Mountains reach nearly 2,000 blocks and oceans are about 2,000 blocks deep. Climate zones span 10,000+ blocks. The whole world can be seen out to 32,768 blocks, drawn on the GPU from the seed alone. Saves store only the blocks you changed. The mod also adds blocky volumetric clouds with local rain, and built-in shader effects with a spooky mode.

| | |
|---|---|
| Minecraft | 1.21.1 |
| Loader | NeoForge 21.1.x (built against 21.1.234) |
| Side | Client + server. The server part works on its own. Without the client part you simply don't get the far terrain, clouds or shaders. |
| License | AGPL-3.0-or-later |
| Mod id | `terravasta` |

## Using it

1. Put `terra-vasta-1.0.0.jar` in `mods/`. The server needs it too.
2. Create a world and press **World Type** until it shows **Terra Vasta (Realistic)**. On a dedicated server, set `level-type=terravasta:realistic` in `server.properties` before the world is created.
3. Existing worlds are not changed. Only worlds created with the Terra Vasta preset use the new terrain, delta saves and local rain. The sky, clouds and shader effects work in every overworld.

## Worldgen

- **World height.** The world runs from Y -2032 to 2032. That is 4,064 blocks, the largest height Minecraft 1.21.1 allows (the data format caps it at 4,064). Sea level stays at 63.
  - Mountains go up to about Y 1,968 (around 1,900 blocks above sea level).
  - The deep ocean floor averages about Y -1,995, so deep oceans are around 2,000 blocks deep.
  - Mountains "tens of thousands of blocks tall" are not possible in vanilla's chunk format. Any mod claiming that does it with cubic chunks, which no current loader supports for 1.21.1.
- **What the terrain is made of:**
  - Continents and ocean basins about 16,000 blocks across, with continental shelves and steep slopes into the abyss.
  - Abyssal hills, seamount chains and plateaus.
  - Ridged mountain ranges with eroded valleys, and rivers that cut down to sea level.
  - Caves in a 250-block band under the surface. The deep stone below is solid (deepslate below Y 8). Bedrock is at the world floor.
- **Biomes** are still chosen by Minecraft's normal multi-noise biome source.
  - Terra Vasta replaces the climate noise with its own, derived from the terrain:
    - temperature drops with altitude, so mountains get snowy biomes on top;
    - rivers produce river biomes;
    - coasts produce beaches;
    - deep basins produce deep oceans.
  - The climate noise uses wavelengths of 16,000 to 40,000 blocks. Measured on the test seed, biome zones run 8,000 to 20,000 blocks across.
- **Compatible with biome, tree and structure mods.** Mods that add biomes to the overworld biome source (directly or via TerraBlender-style APIs), trees and features through biome modifiers, or structures through structure sets all work. They are placed on the new terrain the normal way.
  - Very tall worlds can expose mods that hard-code Y ranges. For example, an ore that only spawns between Y -64 and 0 still spawns only there.
- **Water and lava.** Vanilla's aquifers do not work at this height (they would flood everything below Y -54 with lava), so Terra Vasta has its own:
  - oceans and lakes are filled to sea level;
  - caves above sea level are dry;
  - caves just under the sea floor are flooded;
  - lava sits only in the deepest 40 blocks of the world.

## Delta saves

In a Terra Vasta world, a chunk is saved as only the blocks that changed after it finished generating: blocks you placed, broke or replaced, plus anything that grew, flowed or burned. Block entities, entities, ticks and the like are saved as usual. When the chunk is loaded again, the game regenerates it from the seed and applies your changes on top.

- **Size.** Measured on a mangrove-swamp chunk (trees, roots, mud, water) with a chest: the delta was 2.6 KB against 13.9 KB for the normal save (both compressed), about 5x smaller. Most of what remained was leaf-update ticks that run within a second in normal play. After loading, every one of the chunk's 1,040,384 blocks matched the original. Region files store chunks in 4 KB sectors, so an untouched chunk takes one sector instead of four.
- **Trees, ores and structures are not saved,** because world generation is fully determined by the seed and the chunk position.
- **Cross-chunk features.** Some blocks are placed into a chunk by a neighbouring chunk's features, such as tree canopies or sculk patches. Those are stored in the delta too, so they come back even if the neighbour is still loaded.
- **Busy chunks.** A chunk with more than `maxDeltaBlocksPerChunk` changes (32,768 by default) is saved in full, as vanilla does.
- **Updating mods changes regenerated chunks.** If you add, remove or update a mod that changes world generation (new biomes, trees or structures), chunks saved as deltas regenerate with the new generation, and your changes are applied on top. To freeze a world before doing that:
  1. Set `deltaStorage = false`.
  2. Load the world. Every chunk that loads is written back as a full chunk.
  3. Visit the areas you care about.
- **Removing the mod.** Do not remove Terra Vasta from a world that used delta saves. Vanilla cannot read delta chunks and would generate fresh terrain there. Convert the world first as above (or use a pre-generator with `deltaStorage = false`).

## Far terrain (seed LOD)

The client gets the world seed from the server, computes the terrain heightfield on the GPU, and draws the world as blocky columns out to `distanceBlocks`. The default is 32,768 blocks; the setting goes up to 262,144.

- **Exact match with the real world.** The GPU code is an exact port of the generator's math. On load it is checked against the server-side terrain: the average difference was 0.0000 blocks and the maximum 0.02 blocks.
- **Detail levels.** It works like Distant Horizons/Voxy seed generation, but needs no chunk generation and no disk cache. Eight nested rings run from 8-block cells near you to 1,024-block cells at the horizon. They recompute on the GPU as you move.
- **What you see.** Terrain shape, water, beaches, snow lines, rock faces and the colours of the climate zone. Individual trees and structures are not shown, because those need real chunk generation.
- **Voxy and Distant Horizons.** They draw on top where they have data, so the two combine.
- **Fog.** Vanilla's fog is moved out to the far terrain and Terra Vasta's height-dependent haze is used instead.
- **Seed sharing.** The server shares the seed (`shareSeedWithClients`, on by default). Turn it off if your seed must stay secret. The server owner in single player always gets it.

## Sky, clouds, rain and shaders

- **Sky.** Atmospheric sky with sunsets, horizon glow, a sun disk, stars and moon phases.
- **Shadows.** Mountains cast shadows across valleys (computed from the terrain heightfield), and blocks cast short screen-space shadows.
- **Sun rays.** Sun rays shine through gaps in clouds, trees and ridges.
- **Haze.** Height-dependent haze is used for distance.
- **Clouds.** Blocky volumetric clouds sit about 1,100 blocks up (the height is configurable). They drift with a seeded wind and are visible out to the far-terrain distance.
- **Local rain.** In a Terra Vasta world, rain falls only under raining clouds: showers and storm cells drift across the map, and you can see grey rain curtains hanging under distant clouds.
  - The server and the client agree on where it rains. Crops, cauldrons, fire, `isRainingAt` and so on follow the local weather.
  - The global `/weather` sets the season: `clear` gives only occasional showers, `rain` gives widespread rain, and `thunder` gives storms.
- **Spooky mode.** Spooky mode darkens and desaturates the image, adds a cold tint and a vignette, and halves the stars. Toggle it with the **Toggle Spooky Mode** key (unbound by default; set it in Controls) or with `shaders.spookyMode` in the config. `spookyDarkness` sets how dark it gets.
- **Iris and Oculus.** When an Iris/Oculus shaderpack is active, all of Terra Vasta's shader effects, sky and clouds switch off, and the pack takes over. The far terrain also turns off unless `drawWithShaderpack = true`.

## Compatibility with the other MCModsuite mods

| Mod | How they work together |
|---|---|
| Voxy Atmosphere Compat | Voxy, Simple Clouds and Project Atmosphere render as normal. Terra Vasta's own clouds switch off when Simple Clouds or Project Atmosphere is installed. |
| PMWeather Advanced Compat / PMWeather | PMWeather owns the weather: Terra Vasta's local rain and clouds switch off, and its sky and shader effects stay on. |
| Create Long-Haul Tracks | Works in Terra Vasta worlds. Track routes over 2,000-block mountains get long, so tunnels are a good idea. |

Terra Vasta uses no code from other mods. Its noise, terrain, shaders and renderer were written for it.

## Config

`config/terravasta-common.toml` (server):
- `deltaStorage`
- `maxDeltaBlocksPerChunk`
- `localWeather`
- `showersInClearWeather`
- `shareSeedWithClients`

`config/terravasta-client.toml`:
- `farTerrain.*`: `enabled`, `distanceBlocks`, `ringResolution`, `drawWithShaderpack`, `replaceVanillaFog`
- `shaders.*`: `enabled`, `sky`, `godrays`, `shadows`, `shadowStrength`, `spookyMode`, `spookyDarkness`
- `clouds.*`: `enabled`, `cloudBaseY`

These can also be changed in game: Mods → Terra Vasta → Config.

## Performance notes

- **The far terrain runs entirely on the GPU.** It only recomputes rings when you move into new cells, a few rings per frame. Lower `ringResolution` or `distanceBlocks` on weak GPUs.
- **Generating chunks costs more than vanilla.** A Terra Vasta chunk is 4,064 blocks tall with up to ~2,000 blocks of stone in each column. In tests, generation took about 0.13 s per chunk on one core, a few times the cost of vanilla. Exploring fast in a new area loads chunks more slowly than vanilla. Chunk pre-generators help, and with delta saves the pre-generated area costs almost no disk space.
- **The heightfield runs twice.** The terrain math runs on the CPU for chunk generation and on the GPU for the far terrain.

## Tested

- **Unit tests (terrain model):**
  - world statistics: mountain heights, ocean depth, land share;
  - ridges;
  - biome zone size;
  - speed;
  - fixed reference values.
- **GameTests (dedicated server):**
  - the generated world matches the model: ocean floor at Y -2,003 in a deep ocean, a peak at Y 1,513, water and biomes correct;
  - chunk generation speed;
  - a full delta save/regenerate round trip (all 1,040,384 blocks identical).
- **Client autotest** (NeoForge client, software OpenGL):
  - created a Terra Vasta world;
  - flew to a mountain range, a valley at sunrise, a coast, a 2,000-block overview, a rain area and spooky mode, with screenshots;
  - checked the GPU heightfield against the server model.

## Not done yet

- **Other Minecraft versions and loaders.** The terrain, weather and shader code is in a loader-independent `common` module. Fabric, Forge and other Minecraft versions need their own small MC layer (mixins, events, registration), and those ports are not in this release.
- **Trees and buildings in the far terrain.** They are not drawn there yet. Pair with Voxy for that.
