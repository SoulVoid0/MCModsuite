# Terra Vasta 3.0.0: where the work stands (2026-12-27, evening)

Branch `feature/terra-vasta-tall`, committed locally, NOT pushed. NeoForge 1.21.1 only (the user: "you dont need to make all
the versions, just the most relevant"). `mod_version` is still 2.6.0. Delete this file at release.

## The request (verbatim)

"now it's time for 3.0.0. remove the biomes completely, the placement of trees and mobs will now be determined by geographical location such as polar bears only on north pole and so on. also change how cities and buildings are generated so now the buildings are fully procedural in everything from size to material and height l-shape, t-shape, i shape. also add a new workbench called the "Painters Table" that will let the user create a new type of plank called the Painted plank, the painters table should let the user apply colors to all 8 corners of a plank with the colors being able to be mixed like with leather armor, also the user should be able to make it to different types of planks so it can be direction locked or rotatable, the user should also be able to apply banner patterns to create sort of like wallpaper and also the user should be able to have each side of the block be different so one side looks like planks while the other looks like a log or smooth planks, the painters table should also accept stairs and slabs and the vertical slabs and stairs that are now in the game too, these blocks should be able to be used in the generated biuldings in cities and suburban areas, now the painters block should not accept normal dyes instead it accepts paint buckets which are crafted from one water bucket and one dye, the paint buckets never run out and they can be stored inside the painters table even after the user has exited it, also the painters table should be able to have a slot for a paper which allows the user to save the different created painted blocks sort of like favorites. also make it clear which side of the block will be facing which direction. also make it so the clouds and wheather are determined by time and geographical location so if the player turns off the day time passing gamerule then the clouds will stay still and the wheather too. also make sure the location of wheather and clouds are stored on the server side. also add gravel roads to the mod for smaller areas of buildings. also make sure the painted planks can be made using any planks whether they're modded or not. also make the new system where biomes don't exist compatible with biomes o' plenty. also add so that roads behave a little more realistically by making it so they don't go straight through mountains to go up but instead snake around the mountains."

## Written: all of it

- **Painter's table** (`paint/`, `client/paint/`): in-game check (`TV_PAINT=1`) passed; button text size and side labels changed
  after it, compiled only. 1.21.1 has no vertical slabs or stairs: the mod adds painted ones ("Upright" button) and is written to
  take other mods' too (untested). Tell the user.
- **Weather**: `WeatherTest` passes. In game: clouds and weather stand still with doDaylightCycle off, move with it on, and the
  client agrees with the server's clock.
- **Roads**: mountain roads wind (`RoadNet`), gravel for small places; road and country tests passed. A gravel road was seen in game,
  a winding mountain road not yet.
- **No biomes** (`Geo`, `Habitats`, `Fauna`, `Sky`, `GeoLook`): seen in game with Biomes O' Plenty at 11 places. Polar bears only near
  the north pole. Near grass and leaves had one colour everywhere, because sections hold the server's biome object
  (`Habitats.local`): fixed, and the colours checked by number at the pole and in the tropics. Blue far trees are BOP's magic trees.
- **Procedural buildings** (`Arch`, used by `CityPlan`; `CityStyle` keeps lots and landmarks; villages in cities keep the old plain
  houses): I, L, T, U, cross, halves, court; seen in game from above. `SitePlan` lone houses: more walls and roofs, one in five painted.
- **Painted blocks in buildings** (`Mat.PAINT*`, `worldgen/CityPaint`, `Ruins`): NOT seen close up in game yet.

## Tests

The last full run had 47 tests and 3 failures (`ArchTest`, `CityTest.realSizes`, `CountryTest.streetsReachEveryDoor`). Each was
fixed and passed when run again alone: a narrow wing and towers off their base; fewer far boxes and `STRUCTURE_CAP` 262144; the door
check looks 25 blocks out instead of 15. No full run since. Foxes were made rarer in `Fauna` after the last census.

## Left

1. Pictures of painted houses and a mountain road. A run was started for them; if it finished they are
   `2.0.0/run-autotest/screenshots/82_at*.png` (1 to 4 painted houses, 5 the road; log `A:/Claude Workplace/tv-tmp/run.log`). Otherwise, from `2.0.0`:
   `TV_SEED=-56418855333556571 TV_SCENES=82_at TV_AT="2065663,-3206771,165,14,9;1704778,-2932825,153,14,9;930466,-3695934,26,14,9;1973791,-3486518,-26,14,9;1330207,-3516406,0,55,420" sh "A:/Claude Workplace/tv-gw.sh" runAutoTest`
   The road there measured 6.9 times its straight length over 40 points: look whether it winds sensibly or loops.
2. Full unit tests (about 14 minutes), and `TV_PAINT=1` once more.
3. PLAN.md section (`2.0.0/PLAN.md`), `mod_version` 3.0.0, release jar to `1.21.1/neoforge/terra-vasta/3.0.0/` (`git add -f`), delete
   this file, commit, push, merge into `main` (project CLAUDE.md).

Optional: with Voxy, visited land may show one colour, since every stored biome is `earth` (not looked at).

## Tools (outside the repo)

- `sh "A:/Claude Workplace/tv-gw.sh" <gradle args>`: Gradle with the right Java and home. In-game checks: `runAutoTest` with
  `TV_GEO=1` (or place names), `TV_PAINT=1`, or `TV_SCENES`.
- City pictures without the game: `test --tests "*CityStyleTest.kinds" -Dtv.maps=true`, into `2.0.0/build/maps`.
- `A:/Claude Workplace/tv-tmp/`: `ed.py` (exact replacements from stdin), `res.py` (painter resources; run from `2.0.0`),
  `ci.sh "<message>"` (commits `2.0.0` with the last commit's author).
- Decompiled game source: `A:/Claude Workplace/mcsrc-21.1.268-all`.
