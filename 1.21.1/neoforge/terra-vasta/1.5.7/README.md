# Terra Vasta 1.5.7 (Minecraft 1.21.1, NeoForge)

Fixes the holes in the ground (missing chunks) when playing with Lithium, and makes chunk generation much faster with ModernFix.

- **Missing chunks with Lithium fixed.** Lithium checks the blocks around the player every tick by asking for the nearby chunks with "don't load them". Minecraft still waits when such a chunk is in the middle of generating. A tall Terra Vasta chunk takes a while to generate, so the whole server froze, chunks stopped being sent, and holes or cracks showed up until you rejoined. Now in Terra Vasta worlds that request returns at once: the finished chunk, or nothing.
- **Faster with ModernFix.** ModernFix copies every block of a column before the surface (grass, sand, dirt) is placed. In a 32768-block-tall column that was 8 million block reads per chunk, which made generation several times slower. Terra Vasta now only copies the part the surface step looks at: the top of the ground, down to about 130 blocks below the surface.

Tested with the full mod list it was reported with (Alternate Current, Cloth Config, Clumps, Entity Culling, FastFurnace, FastWorkbench, FerriteCore, ImmediatelyFast, Lithium, ModernFix, More Culling, Placebo, ScalableLux, Sodium) on NeoForge 21.1.268. Fast flight, then a jump 1100 blocks up and back:

| | before (1.5.6) | 1.5.7 |
|---|---|---|
| server freezes | 23 | 0 |
| chunks in view loaded after 26 s | 0 of 529 | 101 of 529 |
| chunks in view loaded after 61 s | 54 of 529 | all 505 |
| chunk generation, average | 55 ms | 44 ms |

Without ModernFix nothing changes; without Lithium the freeze never happened.

Everything from 1.5.6 still holds: ores and caves all the way down to bedrock, visible from the start.
