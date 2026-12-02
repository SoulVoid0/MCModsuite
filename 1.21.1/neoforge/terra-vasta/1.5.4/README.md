# Terra Vasta 1.5.4 (Minecraft 1.21.1, NeoForge)

Deep underground rework. Needs a new world, or new chunks, to see it.

- **Caverns:** they were up to 840 blocks tall, with tilted, slab-like walls. They could also break through to the surface, which made shafts thousands of blocks deep (the fall to Y -3249). Now caverns sit in layers every 640 blocks from bedrock up to a few hundred blocks under the surface. Each layer exists only in some regions, is at most about 220 blocks tall, and has pillars and tunnel networks around it. Every cavern stays sealed under at least 120 blocks of rock.
- **Content at depth:** ores, granite, diorite, andesite, dirt and gravel pockets, dungeons, geodes and other underground features are now placed around every deep cavern layer, all the way down. Near the surface the vanilla layering still repeats 4 times.
- **Speed:**
  - Half-generated chunks are no longer saved when you move away. Saving them took half of the server's time while exploring; they are regenerated identically if needed.
  - Sculk patches, the costliest feature, are placed in one layer only.

Test at Y -3256, 3,100 blocks under a coast:
- The cave is sealed (sky light 0).
- Around it there are about 4,600 ore blocks, including about 300 deepslate diamond ore, plus granite, diorite and andesite.

Fast-flight test: all 49 nearby chunks are generated, lit and drawn within about 8 seconds of stopping.
