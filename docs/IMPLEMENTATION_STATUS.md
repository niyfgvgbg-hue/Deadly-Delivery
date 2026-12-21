# Implementation status

## Current playable foundation

- `/dd spawn_elevator <rarity>` creates a separate surface entrance, a visually distinct descent shaft, and an underground lift hub.
- Inter-zone movement is an instant server-side teleport. The shaft is scenery for the descent impression; it is not a physical elevator ride.
- The lift hub is separate from the surface entrance and the active floor.
- The first floor is generated when the hub's descend control is used.
- Only one floor sector is active at a time. When the team descends again, the previous sector is cleared and regenerated in the same location with a new floor number and a different seeded room/corridor arrangement.
- Floor loot currently uses openable vanilla chests and barrels containing registered Common food items.
- There are no pressure-plate traps or barrel trap triggers.
- The surface entrance, hub, and floor have separate teleport controls. They are controls, not openable doors.
- Shared food storage remains available through `/ddstorage`.

## Important limitations — not a finished release

- The current entrance, hub, and floor are still assembled from vanilla blocks. Their final custom 3D block models, textures, and visual polish are not implemented yet.
- Cabinet-style containers and their dedicated model/block implementation are still pending; current generated loot containers are chests and barrels.
- The monsters, their AI, detection, pursuit, attacks, and multiplayer combat are not implemented yet. Floors are currently empty of enemies.
- Team-wide synchronized floor transitions, quota/economy, evacuation voting, timers, death/revival, and the complete multiplayer expedition state still need implementation.
- Floor layout variation is procedural but currently based on a limited set of wall segments; it is not yet a full handcrafted room library.
- The 12 food items and their resource models still require in-game visual verification.
- CI compilation/resource packaging does not prove in-game behavior. Test in Minecraft 1.21.11 with Fabric before treating this as a playable release.

## Courier terminal — first implementation

- A unique Courier Terminal item is registered and automatically placed in a player's inventory when they join; it is restored after respawn if it was lost on death.
- Using the item displays a terminal report in chat: personal maximum floor, personal money balance, and the food discovery index.
- Personal statistics are persisted in overworld SavedData and keyed by player UUID. They are not shared between players.
- Food discoveries are recorded when a registered food item enters a player's main inventory or offhand. Discovery persists after the item is consumed, dropped, or lost.
- The current food index is generated from the existing food catalogue, so adding catalogue entries expands it automatically.
- Money currently initializes at zero. No earning, spending, or quota economy is implemented yet.
- Best-find scoring is deliberately not calculated yet. The future evaluation must account for both value and weight; current food definitions do not contain a numeric weight.
- The monster index is only a future-facing notice; no monster entries are fabricated.
- This first terminal version is a chat-based report, not yet a graphical tablet interface with item images. A dedicated client screen and synchronized team expedition state remain future work.
