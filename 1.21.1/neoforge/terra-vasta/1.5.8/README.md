# Terra Vasta 1.5.8 (Minecraft 1.21.1, NeoForge)

Fixes the holes in the ground that went all the way down to bedrock, with a rebuilt chunk storage, and removes the server freezes after a teleport.

## The holes

Minecraft saves each 16-block section of a chunk with its height stored in one byte, which only counts 256 sections. A Terra Vasta world has 2048. When a chunk was saved in full (a chunk still generating, or one with many changes), the heights wrapped around: on loading, the sections overwrote each other and most of the column came back as air. That was the hole: a whole chunk column missing, with ore-covered walls on its sides.

## The new chunk storage

Everything that comes from the seed is rebuilt from the seed; only what the player changed is stored.

- **Each section is saved with its real height**, so nothing can wrap around any more.
- **Deep rock is not saved at all while untouched.** The thousands of rock and ore sections under the surface are rebuilt from the seed when the chunk loads. A section is saved once something in it changes (you dig, place, or a block updates).
- **Light is not saved**; it is recalculated on load. That makes saves smaller and avoids stale light.
- **Loading is done off the server thread**: the saved chunk is read and its deep rock rebuilt on a worker thread before the server ever sees it.
- **Chunks are never generated a second time on load**, so trees and structures can no longer grow back into a neighbour you already changed.

Saves are smaller: about 10.5 KB per chunk instead of about 13 KB.

**Old worlds keep working.** Chunks saved by older versions load and are written in the new format the next time they save. A chunk that an older version already saved scrambled (all air) is generated again from the seed, so the hole fills itself in. Tested on a world saved by 1.5.6: every chunk loaded, none were empty, and a reloaded chunk matched block for block (18,432 sections compared, 0 different).

## No more freezes after a teleport

When you teleport (or fly fast) into land that is still generating, the server used to stop and wait for that chunk, for several seconds in a tall world. A few vanilla checks on the player (the block under your feet, "am I in a wall", "is my head under water", the fall check) each did this. Now your player simply waits until the chunks around it are ready, the same way vanilla already handles spectators.

Tested with the full mod list it was reported with (Alternate Current, Cloth Config, Clumps, Entity Culling, FastFurnace, FastWorkbench, FerriteCore, ImmediatelyFast, Lithium, ModernFix, More Culling, Placebo, ScalableLux, Sodium) on NeoForge 21.1.268:

| | before | 1.5.8 |
|---|---|---|
| server freezes: open an old world, then 3 far teleports | 4 (longest over 7 s) | 0 |
| server freezes: new world, dig + 6000-block teleport, fly + jump, teleport + walk | 1 (over 5 s) | 0 |
| empty (hole) chunks | after any full save | 0 in every test |
| chunks in view ready 60 s after a teleport, 1.5.7 vs 1.5.8 back to back | 84 of 529 | 132 of 529 |

Everything from 1.5.7 still holds: no freezes with Lithium, fast surface generation with ModernFix, ores and caves down to bedrock.

## Other Minecraft versions

The section-height fix is also in the source for Minecraft 1.21.2 and newer: sections that do not fit in a byte also save their real height, and a chunk saved scrambled before the fix gets its heights back from the section order when it loads. Those versions still use the older delta storage otherwise, and are not released here.
