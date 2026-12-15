# Terra Vasta 1.5.0 (NeoForge 1.21.1)

## Fixed / new in 1.5.0
- **Rift around mountain tops fixed.** Vanilla only draws chunk sections up to your render distance above and below you; on 10 000-block mountains the far terrain left the rest of those chunks empty, which looked like a ring-shaped rift down to the bottom of the world. The far terrain now fills everything below where vanilla stops drawing.
- **Ores at every depth.** Ores (and other underground features: geodes, dungeons, dripstone, lava lakes) were placed at vanilla's fixed heights (Y -64 to 320), far below Terra Vasta surfaces. Their heights now count down from the local surface, and vanilla's whole ore layering repeats every 384 blocks to the bottom of the world.
- **Inside clouds.** Cloud blocks within ~110 blocks of the camera render as thin mist instead of a solid white wall; you see ~150 blocks inside a cloud.
- **Less memory churn.** Chunks stored as deltas no longer encode all their sections on save (that was ~60 % of all allocation, several GB/s on tall worlds). Surface rules run on fewer blocks.
- **New world type "Terra Vasta Wide":** 4064 blocks tall (mountains up to ~2000), border at +-30 000 000 like vanilla. "Terra Vasta Tall" (32 768 tall) keeps its +-8.38 million border. The block position layout is picked per world when it loads (vanilla and Wide worlds use Minecraft's own; multiplayer clients follow the server).

## Install
Put `terra-vasta-1.5.0-neoforge-1.21.1.jar` in `mods/`. Choose "Terra Vasta Tall" or "Terra Vasta Wide" as the world type.
