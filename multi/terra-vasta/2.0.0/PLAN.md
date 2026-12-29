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

## 2.5.0: water that lies flat, living lakes, one light near and far

- **Water walls** (`LakeNet`): a big lake's shore used to be a ring of 32 points round its middle; between them the water could
  end in the open, up to 240 blocks above the ground beside it, and roads then bridged it. A lake is now flooded over the real ground
  from its hollow until it would run over. Rivers enter and leave at the lake's level, smaller rivers come down into the
  valleys of bigger ones, and small ponds keep off lakes and rivers. `WaterTest` counts the walls: 4545 in 24 lakes before, 6 now
  (each 3 blocks, one river beside one pond).
- **Villages and other surface structures** keep off lakes and rivers above sea level (`Ruins.overWater`): vanilla takes a lake's
  surface for ground.
- **Lake life** (`LakeLife`): seagrass meadows, stands of kelp and lily pads as the chunk is made (vanilla goes by biome and sea
  level, so nothing grew); schools of salmon, cod or tropical fish and a few squid gather round players once a second, at most 36
  fish, only with doMobSpawning.
- **Light** (`FarLight`, `tv_shade` in common.glsl): the far terrain is lit by vanilla's own lightmap entry for open ground, with
  vanilla's shade per face and the same mountain shadows as the chunks near by. Water is the biome's colour times the texture's
  mean; reflections and relief only come in with distance. No far trees or buildings stand in lakes.
- **Chunks ahead first** (`Heading`, `Course`, `ChunkTaskQueueMixin`): the queue that starts chunks takes them by
  distance times 1 + w (1 - cos angle to the way the player goes), w from 0 (walking) to 3 (35 blocks a second), measured from a point
  the player reaches in 4 s: a chunk nearer than that is behind them before it is made. `TV_NO_HEADING=1` turns it off to
  compare.
- **Voxy SeedGen** (`VoxyMask`): in the 128-block tiles SeedGen has laid out, as far as Voxy draws, the far trees and buildings
  are left out and the far ground is drawn a few blocks lower, so that a gap in Voxy's land shows ground and not the sky. Past them
  the far terrain takes over. Read by reflection; nothing changes without both mods.
- **Voxy in tall worlds** (`mixin/compat`): Voxy keeps 8 bits of height, blocks -4096 to 4095, and stopped the game above and below
  that; it is now only given what fits. SeedGen starts 6 blocks under the lowest ground round a chunk instead of at the bottom of the
  world (81 to 26 ms of CPU a chunk), stops at once when the world closes (leaving used to hang), and gets the cities, roads and
  farms, which it does not know of (`SeedGenHelp.build`).
- **Voxy's memory in tall worlds** (`VoxyIngestMixin`): Voxy stored every section of every chunk, 145 to 250 of them underground, and
  the save queue filled 6 GB in a city. Sections well below the ground are no longer handed to it: the same place fits in 4.5 GB.
- **SeedGen's speed in tall worlds**: it filled the air up to the top of the world (`SeedGenLadderMixin`: 14 to 280-470 chunks a second),
  and its survey of the seed held the server for 50 s (`SeedGenSurveyMixin`: about 1 s, bare land only).
- **Far work stays in the background**: rivers and cities asked for by the far terrain are laid out by its own low-priority threads;
  on every core they took the time from the chunks round the player.
- **World start**: a new world could stand at 0% for minutes. The search for a temperate start laid out the rivers and cities
  of every continent it looked at (now bare land and climate only); strongholds made the first chunk wait for the whole origin
  continent on one thread (`StrongholdBiomeMixin`, `PlanetTerrain.everyCore`); lakes are flooded on every third point first
  (`LakeNet.flood`). Twelve seeds take 1 to 36 s (`StartTest`); one of them never finished before. Models of closed worlds are
  let go of (`TerrainModel.forget`).
- **Faster chunks**: nether fossil starts are no longer searched for in the overworld (27 % of the one worldgen thread: it looked
  down through 32768 blocks), and ModernFix's biome lookup only prepares the band round the surface (22 %,
  `ModernFixBiomeLookupMixin`, worlds of 1024 blocks and taller).
- **Far colours after a long jump**: the far terrain laid out every continent whose circle came near, land in view or not, before it
  showed the biomes round the player: bright green land without trees for minutes. Only continents with land in view count now
  (`PlanetTerrain.landIn`), and biomes are shown before trees and buildings are placed (`FarBiomes.grow`).
- **No pits while land loads** (`ChunkMask.connected`): Sodium draws only chunks that hang together with the camera's, so the far terrain
  is left out under those only.
- **Loading screen**: says what is being worked out while the bar stands at 0% (`Progress`).
- **Known**: chunks that were already made keep their old water; new land in an old world meets them with an edge.

### 2.5.0: checks (2026-12-23)

- 41 tests, among them `WaterTest`, `StartTest` (twelve seeds) and `CourseTest`.
- In game, NeoForge 1.21.1, a new tall world from the Create World screen on a random seed: playable about 25 s after the search
  for a start began; 876 village pieces near lakes, none over water; far land and chunks alike in colour, trees and houses; 550-720 fps.
- In game with Voxy and SeedGen, 4.5 to 5 GB: 220-480 fps, no more running out of memory, their land joins the far terrain.
- Open: once in about nine starts with Voxy the graphics driver hung in the first shader of the sky, which 2.5.0 did not change; not seen again.
  The text on the loading screen has not been caught in a picture (loading was too quick).


## 2.6.0: cities of five kinds, tunnels under them, Voxy and SeedGen put right

- **City styles** (`CityStyle`): each city is American, European, Mediterranean, Eastern or Asian, by its climate and chance
  (`Civ.City.style`). European: half-timbered gabled houses round a church, mansard flats. Mediterranean: sandstone and flat roofs round a
  domed hall. Eastern: stone fronts and panel slabs round a stepped high-rise. Asian: thin glass towers, signs, a pagoda. The
  landmark stands in the middle. The street plan, public places and villages are shared; American cities are as in 2.5.0.
- **Tunnels** (`CityTunnels`): two-track metro 23 blocks under every avenue and boulevard, a station between every two crossings, stairs
  from the pavement, trains that never left; sewers under every third plain street with manholes. A pure function of city and
  position; walled off under rivers and wherever the ground above is not the city's.
- **Biome** `terravasta:city_tunnels`: no spawners, no features. Biomes are stored in cells of 4 blocks and blurred, so its
  rows take a margin and stop below the surface (`BiomeBand.tunnel`).
- **/locate**: `city_church`, `domed_hall`, `stone_high_rise`, `pagoda`, `metro_station`. The continent one stands on is searched
  first; before, the 12 s could run out over its neighbours.
- **Voxy, visited land** (`VoxyLand`, `VoxyDepth`, `voxy.glsl`): Voxy's own coarsest level is asked which chunks it has, from any
  session; there the far trees and buildings are left out. Voxy's cut-off sides at the end of its land, seen from outside as dark walls,
  are hidden behind the far ground.
- **Deep sea**: where a part of a sea was loaded, Voxy's water stood in walls down to its floor; the test above now knows our water's
  surface as well (`TvRenderer`, `copyGround`). And far water over a deep bed is painted as one with it: the bed is 4 km down, so at
  a flat angle it was seen tens of kilometres off, pale with haze or past the last ring, as light and dark stripes in the sea.
- **SeedGen's speed** (`SeedGenChunk`, `SeedGenPaint`): Dynamic Trees asked SeedGen's stand-in world for a new 2048-section
  chunk per question, and each primed a height map and logged an error under one lock: 5 chunks a second. One reusable empty chunk:
  about 250.
- **SeedGen where the player is** (`SeedGenNearestMixin`): it worked through a list of 3,333 tiles round the place where the player joined
  before it looked where they are now. The lists are short, and one is dropped once the player is more than 16 chunks away.
- **SeedGen's trees with Dynamic Trees** (`SeedGenTreesMixin`): Dynamic Trees takes the trees out of the biomes, so SeedGen's land was
  bare (12 of 114 biomes with trees, now 90). It is shown the biomes as they were before that.
- **Stairs to the metro under highways**: closed over where a highway runs across the pavement, full of rubble where the ground is not
  the city's; both were open to the rock at first.
- **Manholes**: none where a public place or a village lies on either side of the street; one came up through a park's pond.
- **Room for the far buildings** (`FarBiomes`): a European city has up to 166,361 of them within 4 km, more than twice an American one's
  70,303, and only 98,304 fitted, so a part of the city would have been missing from afar. Now 196,608.
- **Known**: in cities that were partly explored before, new chunks can differ from old ones where the city got a new style.
- **Open**: with Voxy, right after arriving 90 blocks or more above a city, a strip near the player can stand empty: Voxy has data for
  those chunks, so the far buildings are left out, but neither Voxy nor the game drew them yet (seen 40 s after a teleport). Whether it
  fills in by itself has not been looked at.

### 2.6.0: checks (2026-12-24)

- All unit tests, among them `CityStyleTest`: tunnels of five cities without a hole to the rock, water or a spot outside their biome.
- In game, NeoForge 1.21.1, with Voxy, SeedGen and a long list of other mods: an American and a European city, their stations and
  platforms; 0 monsters in the tunnels, 70 elsewhere near the player; 360-560 fps. Sea and lake without walls or stripes.
- Not looked at in game: Mediterranean, Eastern and Asian cities (pictures from the unit test only), `/locate` of the new places.

## 3.0.0: no biomes, buildings made up from scratch, the Painter's Table

- **No biomes on planets** (`Geo`, `Habitats`, `Fauna`, `Sky`, `GeoLook`): trees, plants, animals and colours follow from latitude,
  side of the planet, climate and height. Polar bears live only by the north pole. The biomes of the
  installed mods (tried with Biomes O' Plenty) serve only as habitats: what grows there is taken over where the climate suits it.
  Swamps and the like, which dig pools, are kept out of towns: they had flooded streets and lots.
- **Procedural buildings** (`Arch`): every city building is made up from its seed: ground plan (I, L, T, U, cross, two halves,
  court), size, height, materials, windows, roof, trim, balconies and awnings. Landmarks and the villages in the ruins stay as they were.
  Far away they are at most three boxes for a flat, so that a city still fits (`FarBiomes.STRUCTURE_CAP` 262,144).
- **Painter's Table** (`paint/`, `client/paint/`): planks of any mod, stairs, slabs and upright slabs and stairs become painted ones.
  Each side has its own look (planks, log, smooth), eight corner colours that mix like leather dye, and banner patterns; the block
  is locked in its direction or turns with the player; each side is labelled with where it will face. Paint buckets (water bucket and
  dye) never run out and stay in the table; a paper keeps favourite designs. Minecraft 1.21.1 has no upright slabs and stairs, so the
  mod brings painted ones.
- **Painted blocks in ruins** (`Mat.PAINT*`, `CityPaint`): in city buildings and one lone house in five.
- **Weather by place and time**: clouds, rain and storms follow from the planet's climate and a clock saved on the server. With
  `doDaylightCycle` off, clouds and weather stand still.
- **Roads**: in mountains they climb in hairpins, go round peaks, and tunnel only where nothing else will do. A road never crosses
  itself: the search refuses it, and loops from rounding corners are cut out. Small places have gravel roads.
- **Known**: worlds explored with an older version change at the edge of the old land.

### 3.0.0: checks (2026-12-28)

- All unit tests, among them `ArchTest` (buildings stand, have doors, no gaps) and `RoadsTest` (5.0 % of mountain roads on Earth-sized
  planets in tunnels, none crosses itself).
- In game, NeoForge 1.21.1 with Biomes O' Plenty: 11 places from pole to pole, weather standing still and moving again, cities from
  above and near, painted houses, a gravel road, and the Painter's Table from bucket to finished stairs.
- Not looked at in game: upright slabs and stairs of other mods in the table, visited land with Voxy, a hairpin road from close up
  (only drawn as a map from the real course).

## 3.0.1: more paint, clouds, colours and deep water with Voxy

- **Paint in ruins** (`Arch.paint`, `SitePlan.homeWall`): it was there, but only 6 % of the houses had painted walls, and half-timbered ones among
  those never showed it, nor flat-roofed ones with painted gables. Now three of four wooden houses, 40 % of the half-timbered, 30 % of
  the others and every other lone house are painted. Chunks explored before keep what they have.
- **Clouds behind Voxy's land** (`VoxyDepth`, `tv_voxyDist`): Voxy gives all its land beyond the game's far plane the depth of that
  plane, so land 3 km below hid clouds. Its last step now writes the true distance into a texture of ours; clouds, haze and mountain
  shadows use that. The haze of the ground is also no longer laid over clouds in front of it (pale squares).
- **One colour for each biome in Voxy's land** (`VoxyTint`, `VoxyColourMixin`): Voxy asks once for each biome, and SeedGen's land has the
  habitats' biomes. It gets a marker instead, and its shaders look the marker up in a map of the climate's colours. Blocks that change the
  colour they get keep Voxy's own way. If Voxy's shaders are not the known ones, nothing is changed (a warning in the log).
- **Deep water** (`water.fsh`, `VoxyTint`): the floor fades with the way the eye looks through the water, for the game's water and Voxy's,
  as the far terrain's did. Not under water, not with shader packs. The sides of Voxy's water where its land ends are left out.
- **Known**: for some seconds after arriving, a strip between the game's chunks and Voxy's shows the far terrain's sea, a little patchy.
  Quitting while SeedGen still lays out land can hang in Voxy's shutdown ("Tried executing on a dead service"); 3.0.0 does the same.

### 3.0.1: checks (2026-12-28)

- All unit tests, among them the share of painted houses (`ArchTest.paint`).
- In game, NeoForge 1.21.1 with Voxy, Roxy, SeedGen, Sodium and Biomes O' Plenty, the same places with 3.0.0 and 3.0.1: sea, lake, land,
  over the clouds. New scenes `85_*`. In a new part of a city 22,157 painted blocks round three places, all with their paint.
- Not looked at in game: shader packs, Fabulous graphics, waterfalls in Voxy's land, lone houses from close up, the game without Sodium. Without Voxy (with Sodium) sea, lake and clouds were looked at.

## 3.0.2: hard paint corners, painted houses with Voxy, water, quitting

- **Painted corners are exactly an eighth of the block** (`PaintedModel`): hard edges, no gradient; a bare corner keeps the real wood.
- **Paint in Voxy's land** (`PaintedBlocks.COLOUR`): Voxy keeps block states only, not block entities, so painted houses were bare wood
  there. The state now carries the nearest dye; blocks from before get it when they load.
- **Black slits in Voxy's water** (`VoxyTint`): came from 3.0.1 leaving out the side faces; they are drawn again.
- **Deep water with Fabulous graphics** (`TvRenderer.waterLayer`, `water.fsh`, `post.fsh`): the game keeps water in a layer of its own
  there, so the floor stayed in sight. It is now faded in that layer, and shadows and haze take the water's depth, not the floor's.
- **Streams through small round lakes** (`TerrainModel.lake`, `RiverNet.near`): such lakes are left out. In a world explored before, one
  can end at the edge of new land.
- **Freeze on quitting with SeedGen** (`VoxySavingMixin`): sections handed in after Voxy's save service stopped are saved at once.
- **Known**: thin dark lines in the sea where Voxy's detail levels meet (thicker in 3.0.0). Quitting while SeedGen lays out land can take
  about 30 s, until it has finished what it had begun. With shader packs the deep water look does not apply.

### 3.0.2: checks (2026-12-29)

- All unit tests, among them the new `WaterTest.noStreamsThroughSmallLakes` (fails with the old code). They ran before the Fabulous
  water change, which touches drawing only.
- In game, NeoForge 1.21.1: Painter's Table from bucket to upright stairs; painted houses and a city, near and in Voxy's land; sea and
  clouds without Sodium, with Fabulous graphics with and without Voxy, and with Photon and Complementary.
- Quitting early at three new places: two closed cleanly, one of them with 6,476 late sections, the case that froze before. The third
  run ended in an error of the test code before it could quit.
- Not looked at in game: waterfalls in Voxy's land, deep lakes from under water with Fabulous graphics.
