# Terra Vasta 1.5.6 (Minecraft 1.21.1, NeoForge)

Ores and caves now exist all the way down, visible from the start.

- **Ores at every depth, placed when the chunk generates.** In 1.5.5, rock only got its ores when you dug into it, so cave walls, X-ray and spectator mode showed plain stone deep down. Now every block of rock has its ores from the moment the chunk exists. That covers iron, gold, redstone, lapis and diamond (plus coal, copper and emerald above Y 0), and tuff, granite, diorite, andesite, gravel and dirt patches. Diamonds, gold and redstone get more common the deeper you go. In one test column, a 512-block band held about 60 diamond ore near Y 0 and about 170 near bedrock.
- **Caves at every depth.** Normal-sized winding tunnels, with an occasional small chamber, now run through the rock below the surface all the way to bedrock. Before, the deep rock only had the big cavern layers, spaced every 640 blocks.

Cost, measured in the automated test (vanilla client, no other mods):
- Generating a chunk takes about 82 ms on average. The ores and tunnels account for about 32 ms of that, cut down from 47 ms in a first version.
- Fast flight, then a jump 1100 blocks up and back: after 26 seconds, 61 of 529 chunks had loaded, against 200 to 242 in 1.5.5 (and 60 to 104 in 1.5.4). By 61 seconds, all 505 chunks in view had loaded, the same as 1.5.5.
- Memory after that test: about 2.6 GB in use, in the same range as 1.5.5.

**Known issue, not fixed:** the missing chunks (holes into the void, cracks showing far terrain) still happen on some setups. 1.5.5 fixed the cause found in testing, and the automated test with no other mods no longer shows holes. One or more of the other mods in a real setup seems to bring it back. To help track it down, please send `logs/latest.log` from a session where the holes appear, or try a world with Terra Vasta as the only mod.

Existing worlds: unchanged blocks in explored chunks are regenerated with the new underground, and blocks you changed stay as you left them. A new world is the cleanest way to see it.
