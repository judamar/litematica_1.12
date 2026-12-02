# Material finder: mark nearby containers that hold missing materials — design

## Intent
While gathering materials for a build, the player wants to know which nearby containers (loose chests
around the base, placed shulker boxes, shulker boxes inside chests) hold the items the material list
HUD still says are missing, without opening every chest.

## Goals
- A hotkey that toggles the finder (plus the same toggle as a config, so it can be set from the menu).
- When turned on, scan once all containers within a radius of the player (config, default 32 blocks).
- Each container holding at least one missing item gets a coloured box in the world and floating text
  above it: up to 3 lines `Item xN` (sorted by count, `(in shulker)` when the items are inside a nested
  shulker), then `+N more` when there are more.
- Missing items = the entries of the material list shown in the HUD (block material list or Container
  Items), identity as in that list (`ItemType`, `[Normal]`/`[Renamed]` for the container list).
- Shulker boxes inside chests are counted by reading their NBT (reuse `ContainerItemCounter`).
- When the player closes a container, only that container is read again and its marker updated
  (gone when emptied of missing items).
- Works in single player (read the integrated server) and on the Carpet Aquarium server (`litematica:save`).

## Non-goals
- Continuous rescanning while the finder is on (approach B). Pathfinding / guiding to the chest.
- Minecarts, ender chests, player inventory. Items lying on the ground.

## Anti-goals
- Server lag or a kick from the scan: requests per chunk, throttled like the container contents fetcher.
- Marking a container whose contents were not read (unloaded chunk) as holding or not holding items.

## Approaches
- **A. One scan when turned on (chosen by the user).** Cheap; containers in a base do not move.
- B. Continuous rescan: always current, but constant server requests. Rejected.
- C. Only containers the player has opened: no server traffic, but cannot find unopened chests. Rejected.

## Decided
- Reuse `ContainerContentsFetcher` / `ContainerContentsTarget` for reading (per-chunk batches, throttle,
  failure limit, close re-check). The finder is a new target.
- Which containers: any tile entity with an `Items` list (chest, trapped chest, shulker box, hopper,
  dispenser, dropper, furnace excluded).
- Radius config default 32, cap so a scan is at most a few dozen chunk requests.
- Rendering: like the verifier overlay boxes; text with the existing in-world text rendering if one exists.
- If the server does not answer: a chat/status message "contents unavailable on this server".

## Left to the builder
Exact hotkey default (unbound or e.g. none), colours, text scale, where the overlay hooks in, how the
missing set is read from the active material list, data structures, checks (matching missing items
against container NBT incl. nested shulkers headless).
