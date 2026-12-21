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
- Runtime verification of the 12 registered Common food items, including their held, dropped, inventory and chest appearance.
- Individual 16x16 pixel-art PNG textures and English display names for all 12 Common items.
- Custom cuboid 3D geometry and 1.21.11 item-definition JSON files for all 12 Common food items. These models are resource-level implementations and still need visual in-game verification.
- Floor chests now receive randomized registered Common food stacks when a floor is generated.
- Rarity-based loot weighting and the working barrel-drop trap are still missing.
- Persistent multiplayer expedition state, shared lift storage, economy/shop, death/ghost/revival, and synchronized evacuation UI.
- Custom elevator visuals, proper door/panel GUI, sound and animations.
- End-to-end game testing and a distributable JAR.

The build workflow is the source of truth for compile status. Do not treat source commits as proof that the mod builds or runs.
