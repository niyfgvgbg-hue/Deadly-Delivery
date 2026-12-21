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
- Unique food item registrations for all 12 confirmed Common items, base prices and HEAVY metadata; item model JSON and English display names are present. Dedicated PNG textures and final 3D geometry are still missing.
- Rarity-based loot tables and actual chest population.
- Working barrel-drop trap and chest loot population.
- Persistent multiplayer expedition state, shared lift storage, economy/shop, death/ghost/revival, and synchronized evacuation UI.
- Custom elevator visuals, proper door/panel GUI, sound and animations.
- End-to-end game testing and a distributable JAR.

The build workflow is the source of truth for compile status. Do not treat source commits as proof that the mod builds or runs.
