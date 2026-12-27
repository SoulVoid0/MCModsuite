# Terra Vasta 3.0.0: where the work stands (2026-12-27)

Work in progress on branch `feature/terra-vasta-tall`, committed locally, not pushed. NeoForge 1.21.1 only (the user:
"you dont need to make all the versions, just the most relevant"). `mod_version` is still 2.6.0. Delete this file at release.

## The request (verbatim)

"now it's time for 3.0.0. remove the biomes completely, the placement of trees and mobs will now be determined by geographical location such as polar bears only on north pole and so on. also change how cities and buildings are generated so now the buildings are fully procedural in everything from size to material and height l-shape, t-shape, i shape. also add a new workbench called the "Painters Table" that will let the user create a new type of plank called the Painted plank, the painters table should let the user apply colors to all 8 corners of a plank with the colors being able to be mixed like with leather armor, also the user should be able to make it to different types of planks so it can be direction locked or rotatable, the user should also be able to apply banner patterns to create sort of like wallpaper and also the user should be able to have each side of the block be different so one side looks like planks while the other looks like a log or smooth planks, the painters table should also accept stairs and slabs and the vertical slabs and stairs that are now in the game too, these blocks should be able to be used in the generated biuldings in cities and suburban areas, now the painters block should not accept normal dyes instead it accepts paint buckets which are crafted from one water bucket and one dye, the paint buckets never run out and they can be stored inside the painters table even after the user has exited it, also the painters table should be able to have a slot for a paper which allows the user to save the different created painted blocks sort of like favorites. also make it clear which side of the block will be facing which direction. also make it so the clouds and wheather are determined by time and geographical location so if the player turns off the day time passing gamerule then the clouds will stay still and the wheather too. also make sure the location of wheather and clouds are stored on the server side. also add gravel roads to the mod for smaller areas of buildings. also make sure the painted planks can be made using any planks whether they're modded or not. also make the new system where biomes don't exist compatible with biomes o' plenty. also add so that roads behave a little more realistically by making it so they don't go straight through mountains to go up but instead snake around the mountains."

## Done

- **Painter's table** (`paint/`, `client/paint/`): blocks, buckets, menu, screen, rendering, data. The in-game check
  (`TV_PAINT=1`, `PaintCheck.java`) passed and its pictures looked right. Button text size and side labels were changed
  after that run: compiled, not seen in game. Vertical slabs and stairs are not in 1.21.1, so the mod adds painted ones
  (the "Upright" button) and also takes other mods' by tag or name: tell the user.
- **Weather** (`core/weather/WeatherField`, `weather/WeatherClock`, `weather/LocalWeather`, `net/WeatherPayload`,
  `ServerWeatherMixin`, `WeatherCheckMixin`, `weather.glsl`): saved server clock that runs with the time of day, rain by
  climate. `WeatherTest` passes. NOT run in game yet (new mixins, shader change, frozen time).

## In progress: roads round mountains (`core/terrain/RoadNet.java`, not changed yet)

`RoadsTest` is new and measures steep roads (length against the straight line, share in tunnels); its 5% limit is a goal.
The run for the "before" numbers had not finished. Causes found by reading the code:
- `wind()` charges 9 per block of climb beyond the slope; winding costs more, so tunnels win. Plan: about 40 for country
  roads, 26 or more for highways.
- `wind()` keeps every other point, which cuts off hairpins. Plan: drop a point only where the way is nearly straight.
- `course()` calls `wind()` only when `over >= 70`. Plan: about 25. `STRAY` 0.26, plan about 0.34 (`near()` uses it too).

## Left

- **Gravel roads**: lanes, side roads, hamlets and small towns (`RoadPlan.surface()`; lanes are gray concrete now).
- **No biomes**: one stored biome `terravasta:earth` on planets; a habitat lookup by position (existing biome source with
  jitter, longitude and hemisphere rules) behind `BiomeManager.getBiome` on the server, `applyBiomeDecoration` and spawns;
  mob rules (polar bears only at the north pole, ...); client colours, precipitation, `FarBiomes` and `Ambience` from
  climate; must work with Biomes O' Plenty / TerraBlender.
- **Procedural buildings**: I, L, T (and U) footprints, random size, height, roof, materials; far boxes follow the wings;
  also towns and houses (`Rural`, `SitePlan`); painted blocks in city and suburban buildings (Mat ids from 163, design in
  bits 14-25, paint written by `Ruins.contents`).
- Full unit tests, in-game run with BOP, PLAN.md section, version 3.0.0, release jar, commit, push, merge (project CLAUDE.md).

## Tools (outside the repo)

- `sh "A:/Claude Workplace/tv-gw.sh" <gradle args>`: Gradle with the right Java and home.
- `A:/Claude Workplace/tv-tmp/`: `ed.py` (exact replacements from stdin), `res.py` (regenerates painter resources; run from
  `2.0.0`), `ci.sh "<message>"` (commits `2.0.0` with the last commit's author).
- Decompiled game source: `A:/Claude Workplace/mcsrc-21.1.268-all`.
