# Terra Vasta 1.5.1 (NeoForge 1.21.1)

- Fixed: massive caverns were cut off at chunk edges. The fast terrain fill only ran the full terrain noise near the surface and filled deeper sections with solid rock, so caverns ended in straight vertical walls along chunk borders (rifts, hollow pockets). The fill now runs the full noise wherever a cavern can be.
- Fixed: ore / underground feature heights are taken from the terrain model instead of the heightmap, so a chunk regenerated for delta saves gets the same ores, dungeons and geodes again.
- Safety: if a chunk can't be saved as a delta after all, it is saved in full.
- Existing chunks are regenerated with the fixed caverns when they load (only player changes are stored).
