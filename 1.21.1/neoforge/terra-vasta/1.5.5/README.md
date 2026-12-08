# Terra Vasta 1.5.5 (Minecraft 1.21.1, NeoForge)

Fixes missing chunks and makes underground generation faster. Adds ores and rock patches all the way down to bedrock.

- **Missing chunks fixed.** Chunks sometimes never showed up until you rejoined. You saw holes into the void, or cracks showing the far terrain, and they could spread as you kept flying. The cause: the player's own water checks made the server wait for chunks that were still generating. A tall chunk takes seconds to generate, so the whole server stopped, and the chunks already on their way never got sent. Now, while a chunk is still generating, the server reads it as air instead of waiting. A chunk counts as loaded only once it's finished.
- **Ores all the way down.** Ores and rock patches now fill the rock at every depth, not only near caves. That covers iron, gold, redstone, lapis and diamond (plus coal, copper and emerald above Y 0), and tuff, granite, diorite, andesite, gravel and dirt. Diamonds, gold and redstone get more common the deeper you go.
- **Caves:** the deep cavern layers (every 640 blocks) now exist in far more regions, with tunnels and smaller pockets where there's no big cavern.
- **Speed:**
  - The game checked a band of rock about 60 blocks wider than caves can actually reach. It now checks only where caves can be. The caves come out exactly the same.
  - The full set of vanilla ore features is no longer repeated through thousands of blocks of rock.

How deep rock works: solid rock gets its ores the moment you dig into it or next to it. That keeps memory use and chunk sending as cheap as before. You won't notice it while mining, but X-ray views or spectator mode show plain rock there until then.

Existing worlds: unchanged blocks in explored chunks are regenerated with the new underground, and blocks you changed stay as you left them. A new world is the cleanest way to see it.

Tests (in-game, automated):
- Teleport-up-and-back repro: the server never froze (it used to freeze 10 to 11 times per run), and every chunk in view arrived.
- Fast flight, then a jump 1100 blocks up and back:
  - After 26 seconds, 200 to 242 of 529 chunks had loaded, against 60 to 104 in 1.5.4.
  - All 505 chunks in view had loaded by 41 seconds; 1.5.4 had 258 to 330 by then.
- Digging into plain rock: diamond ore per 16×16×16 block cube was about 3 at Y −1000 and about 6 near bedrock. The client got exactly the ores the server placed.
- Dig, leave until the chunk unloads, come back: the same ores in the same places on both server and client.
