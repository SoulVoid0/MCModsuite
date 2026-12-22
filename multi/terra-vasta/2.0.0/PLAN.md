# Terra Vasta 2.0.0 — plan

NeoForge 1.21.1 only. Remade from the 1.x code (one project, no `//#if` preprocessor, no Fabric/Forge targets),
with the 1.21.1 source (Soumeh/1.21.1-Deobfuscated, Yarn names; local NeoForge sources, Mojang names) read to find
what to improve. Principal's choices: planet with poles at z = ±1,000,000 (equator z = 0), at most 20 continents.

## Done means

- A new world type (shape 3, "Terra Vasta Planet") generates, in game, on NeoForge 1.21.1:
  - a planet 4,000,000 x 2,000,000 blocks (x ±2M, z ±1M), open ocean beyond; 14 to 20 continents (never more than
    20), each roughly 250k–550k blocks across, with peninsulas and offshore islands (continental, arcs, volcanic);
  - tectonic plates whose boundaries are fault lines crossing the whole planet, of four kinds by the plates' relative
    motion: normal (rifts, horsts and grabens, tilted blocks, mid-ocean ridges), reverse and thrust (fold-and-thrust
    ranges, steep reverse uplifts, trenches and volcanic arcs where an ocean plate dives), strike-slip (linear
    valleys, offset ridges and rivers, pressure ridges, sag ponds) and oblique-slip (transpression ridges, pull-apart
    basins);
  - five climate zones by latitude, altitude, distance from the sea and rain shadow: tropical, dry, temperate,
    continental, polar, driving the biomes (vanilla and Biomes O' Plenty);
  - river networks that drain to the sea or to inland lakes, with types: perennial, intermittent (dry beds), exotic
    (wet source, crossing a desert), straight, meandering (with oxbow lakes), braided, tributaries joining,
    distributaries in deltas; water above sea level following the valley down;
  - abandoned cities: much larger than villages, a street grid, bigger houses, apartment blocks and skyscrapers, decay
    (broken glass, missing floors, vines, rubble, overgrown streets), and roads between cities.
- Far terrain shows the same world (heights computed on the CPU from the one Java model; no GLSL copy of it).
- Old worlds (shapes 1 and 2) still load and generate as before.
- Builds; unit tests for the model (continent count <= 20, fault kinds present, zones by latitude, rivers reach the
  sea or a lake); the in-game autotest runs clean.

## Design

`core/planet/` (plain Java, deterministic from the seed, cached):
- `Plates`: ~40 plates from jittered points over the planet, domain-warped Voronoi. Each plate has a velocity; at a
  column the two nearest plates give the boundary distance, the strike direction and the relative motion, which
  decides the fault kind (angle of the motion to the boundary: < 25° dip-slip, > 65° strike-slip, between oblique;
  converging = reverse/thrust, diverging = normal).
- `Continents`: 14–20 continent shapes (warped radial distance + coast noise), peninsula arms, island fields.
- `Climate`: latitude temperature, Hadley/Ferrel/polar rain belts, continentality, lapse rate, rain shadow -> zone and
  vanilla temperature/humidity parameters.
- `Rivers`: a coarse drainage lattice (1024 blocks) per continent, flow accumulation, water levels falling downstream,
  river type per edge; fine geometry (meanders, braids, deltas) evaluated per column.
- `Cities`: city sites per continent (lowland, not polar, spaced), layouts as pure functions of the site seed, roads
  between neighbouring cities. The terrain model flattens city ground and road beds; buildings are placed per chunk.

## Phases

0. Project remake (done when it builds): `2.0.0/` single NeoForge target from the 1.21.1 preprocessed sources.
1. Planet: plates, continents, peninsulas, islands, climate zones -> shape 3 column, world preset, tests.
2. Faults: the four kinds and their landforms.
3. Rivers.
4. Cities, buildings, skyscrapers, roads.
5. Far terrain on the CPU (toroidal ring textures) for shape 3.
6. Vanilla-source improvements (list below), autotest, release.

## Improvements found in the 1.21.1 source

- **Cities cannot be vanilla structures.** A jigsaw structure's `max_distance_from_center` is capped at 128 blocks and
  structure references only reach 8 chunks, while a city here is up to 2.2 km across. So cities, roads and bridges
  are a pure function of position (`TerrainModel#ruins`) placed chunk by chunk right after the surface is built
  (an inject at the RETURN of `NoiseBasedChunkGenerator#buildSurface`, signature checked with javap against the
  NeoForge 21.1.268 jar). No structure registry, no saved structure starts, and any chunk builds only its own blocks.
- **Biomes come from vanilla's own picker.** Multi-noise biome selection reads temperature, humidity,
  continentalness, erosion and weirdness. Planet worlds feed the five climate zones into temperature and humidity
  in place of free noise, so vanilla and modded biomes (TerraBlender regions included) follow the zones without
  any biome registry changes.
- **Water above sea level reuses the aquifer hook.** Rivers, network lakes and deltas set the column's water level,
  which `TvAquifer` already fills, so no extra fluid pass or post-processing is needed.
- **One NeoForge project.** The 1.x `//#if` preprocessor and the other loader targets are gone; names are Mojang's,
  checked against the deobfuscated source's Yarn names where they differ.
- **Far terrain for planets runs on the CPU.** Plates, river networks and cities have no practical GLSL mirror, so
  planet rings are sampled from the Java model on background threads and uploaded into the same textures the GPU
  path fills; a ring that moved by whole cells only samples its new strip (2 ms for ring 0 against 1.5 s cold).

## Known issues (2.0.0)

- **One slow shutdown in four autotest runs.** After the scenes ended, the integrated server spent over 20 minutes in
  `ChunkMap.processUnloads` before it was killed; heap was not the cause (2.6 to 3.1 GB of 6 GB in the next run).
  Not reproduced in three later runs, including quitting 3 seconds after teleporting into ungenerated terrain
  (`TV_QUIT_AT=60`, saved in 2 s). Watch for it in play.
- ~~Far terrain beyond ring 0 differs from the model in about 0.3 to 4% of cells.~~ Fixed in 2.0.1: lake rims reused a
  column whose city and road marks were never cleared, so a lake could vanish depending on what the thread computed
  before (in world generation too, not only far terrain).

## 2.0.1

- **The planet fills the world.** A new noise-settings field `planet_size` (half the world: 8,380,000 in the vast
  preset, 29,990,000 in the realistic one) puts the poles at the world's edge. Continents, plates, fault belts, climate
  belts, rain-shadow reach and river spacing scale with it (linear factor L = half / 1,414,214; belt widths by sqrt L).
  Still 14 to 20 continents, now 23 to 27% of the planet is land, spread to its edges. Existing 2.0.0 planet worlds
  change: new chunks follow the new planet.
- **Climate zones line up with the planet**: tropical at the equator, polar at the poles, each belt over a million
  blocks wide in the vast preset. The far-terrain sea colour now blends from warm to cool water instead of stepping.
- **/locate structure terravasta:abandoned_city** finds the nearest city (structure type plus a
  `ChunkGenerator#findNearestMapStructure` mixin answering from the city list; no radius limit; the first search
  builds the networks it needs, about 3 s).
- Up to 40 cities per continent (by land area); cities keep clear of river valleys (a valley carved through a city
  sank its ground and no ruins were built). Far trees are no longer drawn over cities and roads.
- River nodes scale with the planet (12,288 blocks in the vast preset), discharge by drained area; the road index is
  sparse. Far rings of 1,024+ block cells skip rivers, lakes, cities and roads (finer than a texel).
- Tests: the whole planet (land share, every quadrant, outer land, zones), the real autotest world's city, /locate
  lookup. Autotest: 8 scenes plus the full run, 52 to 116 fps, /locate checked in game.

## 2.0.2

- **No more water walls.** The river network's lakes were filled to the pass between nodes 12,288 blocks apart, so a
  lake could stand 1,400 blocks above the land on a rim wall (seen as a "river on a wall"). Lakes are now traced from
  real ground: 32 rays from each lake node find the lowest rim (the level) and the shore in each direction; water fills
  only inside it, with a low lip at most 6 blocks high. Rivers get a water level profile sampled along their own
  curve every 768 blocks: a few blocks under the ground, never rising downstream, tributaries ending at the level of
  the river they join, so rivers cut down through high ground instead of riding over low ground. Banks are a low
  levee (2 blocks at most), never a wall. Test: 400 segments, 25,000 water columns, 0.1% leaking, nothing raised over
  4 blocks (was 1,170).
- **Rural areas.** Up to 2,000 farmsteads a continent round every city and along the roads, on level, farmable,
  dry ground clear of river valleys, lakes and cities (`FarmPlan`, built per chunk like the cities): a fenced
  rectangle with a yard (farmhouse, big barn in red or dark timber, stone silo, hay) and strips of fields with dirt
  tracks between them: farmland with a water channel every nine blocks, wheat, carrots, potatoes or beetroot at all
  stages, pastures, fallow fields; weeds over the rows, missing fence posts, holes in the roofs.
- **Cities and farms in the far terrain.** Every standing city building becomes a far box (towers in glass and
  concrete colours, apartments, houses with pitched roofs; ring 0 all, then 6+, 20+ and 40+ blocks tall), and every
  farm its house, barn and silo. Far ground shows grey cities, field colours and bare yards, also in the coarse rings
  once a continent's cities are known; no far trees on fields.

## 2.1.0

The terrain changes, so 2.1.0 needs a new world (old worlds would get seams at the edge of explored land).

- **City shapes.** Seven outlines (rectangle, ribbon, star, twin towns, L, crescent, sprawl), each stretched, turned to
  its own street grid and frayed block by block; boulevards leave through gates where the highways arrive. Test: no
  city's edge is close to a circle.
- **One road network** (`RoadNet`): long highways from coast to coast (one, and one more per ten cities) plus a spanning tree and
  shortcuts, so every city is on a highway (A* over the river network's nodes, going round mountains, lakes and rivers);
  country roads branch off in trees with loops between them; lanes lead to the farms and lone buildings (`Rural`).
  Roads follow the valley floors, are smoothed, graded and banked, bridge only water, and meet at one height.
  Tests: one connected network per continent (6,554 junctions on the vast test continent), 340,000 road blocks with
  2 steps of two blocks, no lane that leads nowhere.
- **Broken roads** (`RoadPlan`): asphalt with worn markings, moss, grass, gravel, stones and potholes, broken guard rails,
  holes in bridge decks. About a quarter of the surface near spawn is moss, gravel or stone.
- **Buildings all over** (`SitePlan`): log cabins, lodges, lookout towers, cottage and chapel ruins, shacks, houses,
  mud-brick huts, service stations, wells; hamlets at junctions; cabins in the woods at the end of a lane, the remotest
  without one. Farms are now placed per 12 km cell all over the country, not only near cities.
- **Fences** round pieces of forest and plain: oak, spruce and mossy cobble, following the ground, about a quarter missing.
- **Dead faults** (`OldFaults`): a second, denser plate pattern of inactive faults aged 40 to 1,400 million years. Their
  mountains wear down and round off with age: median rise over the land around them, by kind of fault, 390 to 2,040
  blocks below 160 million years, 80 to 490 above 700. Near active faults 2.1% of the land, near dead ones 13.3%.
- **Hills**: rolling ground everywhere on the continents. Height range in 500 x 500 blocks: median 52 (tenth percentile 27).
- **Loot**: chests and barrels in city buildings (by floor), farms, cabins, ruins, stations and lookouts, eight loot
  tables under `data/terravasta/loot_table/chests`, seeded by position.
- **Spawn on a road** a few hundred blocks outside a temperate city, looking towards it. `spawnRadius` is set to 0 in new
  planet worlds (if it was the default 10) so every new player stands on the road.
- **Far terrain**: roads are drawn by the share of a cell they cover (`FarSample`, `lod.vsh`), lone buildings as boxes,
  cities as buildings to 16 km and beyond that as a skyline by the share of each cell they cover, so narrow cities are
  not lost between samples. Far ground now matches the brightness of near chunks.
- **Structures** of the game and of other mods (villages, outposts) keep off cities, roads, farms and lone buildings
  (`StructureMixin`, `FarStructures`).

## 2.2.0

The terrain changes, so 2.2.0 needs a new world.

- **Regions** (`core/planet/Regions`): the land is a patchwork of cells some 30 km across on the vast planet, each of one
  kind, blending over about 2.5 km; like kinds gather in belts, so flatlands run on for tens of kilometres:
  - *plains*: flat, open grassland (vanilla's plains and savanna climate; like the middle of North America), mostly inland, in wide belts;
  - *fjords*: high ground cut by deep, steep-sided valleys with flat floors, flooded by the sea near the coast (like
    Norway), mostly on cool coasts;
  - *highlands*: long rounded ridges with broad valleys;
  - *tableland*: stepped plateaus and canyons, mostly in the dry belts;
  - *rolling hills*: the country as it was.

  Rivers keep to the valleys in fjord country (the nodes of their network move to the nearest valley floor), and their
  own valleys widen with their depth in high ground.
- **Roads in the mountains** (`RoadNet`): roads have a steepest grade (11% highways, 15% country roads, 30% lanes). In rough
  land their course is searched on a fine grid, so they follow the valleys and take the lowest passes; what is still in the
  way they pass in **tunnels** (`RoadPlan.tunnel`): a lined tube, mossy and cracked, with fallen rubble
  and here and there a lantern that still hangs.
- **Towns** (`Rural.towns`, `Civ.City.town`): at least ten houses on 3 to 20 street blocks, the cities' houses with wider gardens and narrower
  streets, now and then a low apartment house, never a tower; along main roads at least 2 km from any city's edge, about
  two per 12 km square, each with its own road to the main road.
- **Side roads** (`Rural.sideRoads`): 2 to 5 country roads per 12 km square branch off the main roads into the emptiest
  country; some end in a town, some at a lone building, some join the next road.
- **Farms**: about one per 5 km of main road (was more than one per km), at least 900 blocks apart.
- **Everything is on the road network**: nothing is built that no road or lane can reach (the lone cabins without a lane are
  gone). City and town blocks have a street on all four sides and blocks cut off from the rest are dropped, so every front
  door opens on a street that leads out to the highway.
- **Far trees**: with Dynamic Trees installed every biome got the same two oaks per chunk far off, so plains looked like
  woods; the far terrain now goes by the biome's own trees (`BiomeLook.trees`).
- **Far terrain**: towns are drawn as ground, streets and boxes near by and by their share of a cell farther off; tunnels
  are not drawn on the mountain above them.

## 2.3.0: cities of real size

- **Size**: the diameter of a circle of the same area is drawn from 12 km (Paris) to 57 km (Moscow), small ones the most
  common; a city shrinks where the sea, mountains or another city leave less room. Before, cities were 1 to 2.2 km across.
- **Layout** (`Civ.City.layout`): one byte per street block, worked out when someone first comes near (10 to 650 ms). Land
  more than 80 blocks above or below the city's ground, the sea and river valleys are left as they are.
- **Rivers** run through cities; every 14th or 18th street and the boulevards cross them on bridges (`CityPlan.bridge`).
- **Main roads** run right through cities; no building stands in their way (`Civ.roadOver`).
- **Districts**: downtown 2 to 5 km across, lesser centres with towers, apartment houses round them, houses beyond.
- **Far terrain**: every house and tower is drawn as a box as far as the far trees are (rings 0 to 3, 4 km). Past that a
  city is raised ground: brown suburbs, blue-grey and taller downtown (`FarSample`, cells of 128 blocks and more). Cells of
  1,024 blocks and more go by the outline until the layout is known.
- **Drawing**: far land, trees and buildings are drawn in 16 x 16 tiles, near to far, only what is in view and only the
  sides that face the camera; `depth.glsl` lets the card skip hidden pixels. Coarse clouds are baked every other frame.
  `-Dterravasta.gputime=true` logs the drawing times.
- **Far data**: biomes and city boxes are worked out in parallel on one low-priority pool (`FarCpu.POOL`).
- **Chunks arriving**: vanilla answers a chunk batch before it is unpacked and singleplayer sends all chunks at once, which
  froze the game 3 to 5 s after a teleport. The answer now follows the unpacking (`ChunkBatchAnswerMixin`), tall worlds
  send a few chunks a tick (`PlayerChunkSenderMixin`) and light updates have a time budget (`ClientLightQueueMixin`).
- **Closing**: vanilla could retry the unload of a chunk still being generated for ever ("Saving world" never ended);
  each is now tried once per pass (`ChunkMapMixin.terravasta$unloadOnce`).
- **Speed of loading** after fast flight (scene 14, `TV_AT=1807347,-3476317`, the same 20 mods in both, chunks ready of 529 at
  @1220): 2.2.0 326 to 442, 2.3.0 186 to 401. The one world generation thread is the limit; the mod's own share of it did not
  grow, more of it goes to ModernFix's biome lookup (more mixed biomes there now) and other programs were running. Compare
  versions only with the same `run-autotest/mods`: without them 2.2.0 reached 505.
- **Roads**: every road is grey concrete (avenues were black, lanes dirt, highways had cyan and andesite patches).

## 2.4.0: public places, villages in the ruins, /locate for everything

- **Public places** (`PublicPlan`): malls (3 x 3 street blocks, two storeys, car park), shopping centres, parks, police
  stations, fire stations and hospitals (2 x 2 blocks, seven storeys). They are handed out per 16 x 16 street blocks
  (`PublicPlan.cell`, kept per city); bigger ones swallow the plain streets between their blocks, never an avenue, a
  boulevard or a highway. Each has furniture, wrecks, damage and its own loot table (`city_mall`, `city_shop`, `city_police`,
  `city_fire_station`, `city_hospital`). The far terrain draws `PublicPlan.shells`.
- **Villages** (`VillagePlan`): cities only, 3 x 3 street blocks among the houses, about one square of 16 x 16 blocks in four.
  The houses are the ordinary ruins, built first and then mended with scrap; about four in ten are lived in (beds, a
  workplace, a light, `city_village` loot). A square with a bell, well, fire, stalls, pen and watchtower; fields in the
  asphalt; the ways in are blocked but for a gap.
- **People**: `Mat.VILLAGER` and its like are not blocks: `Ruins.creature` hands them to the chunk, which spawns them once.
  Beds, bells and workplaces are made known to the level as they are placed (vanilla only does that for its own structures),
  so villagers find them.
- **Block forms** (`Mat.form`, `Mat.join`): door and bed halves, slabs at the top, burning fires, standing lanterns; fences and
  panes that join their neighbours when the chunk is done.
- **/locate** (`Landmarks`): 25 names, `terravasta:` and `abandoned_city`, `abandoned_town`, `city_village`, `shopping_mall`,
  `shopping_center`, `city_park`, `police_station`, `fire_station`, `hospital`, `skyscraper`, `apartment_building`, `city_house`,
  `farm`, `log_cabin`, `lodge`, `lookout_tower`, `cottage_ruin`, `chapel_ruin`, `shack`, `country_house`, `mud_brick_hut`,
  `service_station`, `well`, `road_tunnel`, `road_bridge`; and the tags `#terravasta:public_places`, `settlements` and
  `lone_buildings`. Nothing is stored: it looks outwards square by square and gives up on a continent after 12 s.
- **Tests**: `PlacesTest` checks the places in a straight and a turned city (whole beds and doors, no leaks, nobody in a
  wall, no road through them) and every /locate name; `-Dtv.maps=true` draws them to `build/maps/place_*.png`.

### 2.4.0: checks (2026-12-22)
- 37 tests: 35 passed in the full run; `PlacesTest.locate` and `CountryTest.decayAndLoot` were fixed and passed when run again with the
  rest of PlacesTest. Only Landmarks and the tests changed after the full run.
- In game (scenes 01, 22, 23, 27, 62, 70, 71, 72; clean exit): 104 to 115 fps in the new places and villages; all 25 /locate names and 3 tags
  answer; the loot of the mall, shops, hospital, police and fire station is there. The village: 45 beds, one bell, 2 golems, a mix of trades,
  nobody stuck in a wall.
- /locate: distances past 46 km no longer overflow (`LocateCommandMixin`); lodges are looked for in the woods only, so 40,000 cells
  instead of 900 (one was found 2954 km off with a nearer one at 124 km).
- Villages have no loose barrels: each counted as a fisherman's workplace and most people became fishermen.
- Known: the first `/locate` of a city in a session builds the continents round it: 24 s in the test alone, 36 s with other tests running.
  As in 2.3.0.
