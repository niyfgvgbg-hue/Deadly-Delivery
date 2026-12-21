# Implementation status

## Added in this development pass
- Operator-only `/dd spawn_elevator <rarity>`, `/dd remove_elevators`, `/dd info`, and `/dd reload`.
- A first in-world elevator shell with industrial/deepslate materials and a working interaction panel.
- A 51-floor route represented as horizontal sectors. Minecraft's Overworld vertical build limit makes stacking 51 full-sized floors vertically impossible, so sectors are placed horizontally and players are teleported between them.
- Procedurally varied corridor partitions and dim lantern lighting.
- Chest and barrel props, plus the barrel/pressure-plate room arrangement.
- A final-floor marker.

## Not yet complete
This is not a finished playable release. The following systems still require implementation and testing:
- Unique food item registrations for all 12 confirmed Common items, with base prices, descriptions and HEAVY metadata.
- Individual 16x16 pixel-art PNG textures, item model JSON files and English display names for all 12 Common items. The current item models use the generated-item display transform; custom 3D geometry is still missing.
- Floor chests now receive randomized registered Common food stacks when a floor is generated.
- Rarity-based loot weighting and the working barrel-drop trap are still missing.
- Persistent multiplayer expedition state, shared lift storage, economy/shop, death/ghost/revival, and synchronized evacuation UI.
- Custom elevator visuals, proper door/panel GUI, sound and animations.
- End-to-end game testing and a distributable JAR.

The build workflow is the source of truth for compile status. Do not treat source commits as proof that the mod builds or runs.
