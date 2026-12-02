# Verifier: container contents check — design

## Intent
After building from a schematic, the player wants to know whether every container in the world holds
what the schematic says, not only whether the right block is there. This builds on the container
material list (`ContainerItemCounter`, `MaterialListContainers`), which already says *what* is needed;
this says *whether it is in place*. Some builds (encoders, comparator signal chests, the `stx` tooling)
depend on the exact slot, others only on the totals, so both are needed.

## Goals
- The Schematic Verifier gets a new result category, **Wrong contents**, next to Wrong blocks / Wrong state /
  Missing / Extra, with its own overlay colour, list entries, selection and info-HUD line, like the others.
- A switch on the verifier screen chooses the comparison mode (user decision: both, with a switch):
  - **Counts** — per container, the multiset of items must match: same item, metadata and full NBT
    (so `[Renamed] X` ≠ `[Normal] X`), same totals; slot ignored.
  - **Slots** — every slot index must hold the same item, metadata, NBT and count; empty must be empty.
- A second switch turns the contents check on/off (off = today's verifier exactly).
- Shulker boxes inside containers compare by full NBT, so their inside must match too (falls out of NBT equality).
- Each wrong-contents entry tells what is wrong: in Counts mode the missing and extra items with amounts
  (labels as in the container list: `[Normal]`/`[Renamed] …`); in Slots mode the slot numbers that differ
  and expected vs found.
- Works in multiplayer on the Carpet Aquarium Addition server and in single player.

## Non-goals
- Minecart (entity) contents — they move, so matching them to a schematic position is ambiguous. Later.
- Fixing contents automatically, ghost items in the open chest GUI (ideas 3/4 of the list), discounting
  the container material list (idea 2). They can reuse this later.
- Loot-table containers that were never opened: compared as they are (a `LootTable` tag with no items
  on either side counts as equal; otherwise compare items as found).

## Anti-goals (a failure even if it works)
- Lagging the server or getting the player kicked for packet size when verifying a big placement.
- Changing what the verifier reports for blocks when the contents switch is off.
- Reporting a container as wrong only because the world copy has not been synced from the server yet:
  unknown must show as unknown/pending, never as wrong.

## Constraints
- Litematica fork 0.31.4 for MC 1.12.2, Java 8, malilib 0.53/0.54, build only via `build-env/build.sh`;
  checks are the assert-based `checkContainerItems` style (no JUnit).
- The client world does not have container contents in multiplayer. Server source of truth:
  - Single player: read the integrated server's world tile entities directly.
  - Multiplayer: the existing `litematica:save` request (`SchematicSavePacketHandler`, server
    `carpet/network/LitematicaSaveHandler`, rule `modLitematicaServerSave`) with `BlockEntities=true`,
    `Blocks=false`, `Entities=false`. It returns tile entity NBT for boxes up to 4,000,000 blocks total,
    only from loaded chunks, and any player may ask.
- Server changes, if needed, go in `/mnt/General/CARPET/judamar_carpet/final development/Carpet-Aquarium-Addition`
  on a new branch, without committing that repo's existing line-ending churn; `//AqCM` markers, SRG names
  in patches (see its CLAUDE.md).

## Approaches considered
1. **Inside the verifier (chosen by the user).** New `VerifierResultType`, contents compared per chunk as
   the verifier processes chunks; one place to look; costs touching the verifier's delicate code.
2. Separate "Verify contents" screen like `Container Items` — safer, but duplicates the verifier's
   highlighting/listing and means two places to check. Rejected by the user.
3. (Server-side compare: send the schematic's expected NBT to the server and get back a diff.) Less
   traffic, but every schematic would go over the network and the logic would live in two repos.
   Not chosen: the read path already exists.

## How it works (decided)
- Contents are only compared where the block itself is correct (CORRECT_STATE). A container that is
  missing or the wrong block keeps its block result; no double reporting.
- Expected contents come from the schematic tile entity NBT (`Items`, `RecordItem` handled as by
  `ContainerItemCounter`); found contents from the server/world NBT. Item identity = malilib
  `ItemType(stack, false, true)` as in the container list.
- Multiplayer fetching: when the verifier finishes a chunk that holds expected containers, it queues a
  request for the bounding box of those containers in that chunk (small, BlockEntities only). Requests are
  throttled (a few in flight, a minimum interval) like `ServerContainerSync`. Results that have not
  arrived are shown as a **Pending contents** count in the category header, not as wrong. Unloaded
  chunks on the server come back empty and are treated as pending/unknown, not wrong.
- Auto Refresh: a container re-check is triggered when the chunk is re-checked (existing chunk recheck
  path); no polling of unchanged chunks.
- If the server does not answer (rule off, vanilla server): after the existing failure limit, the
  category shows "contents unavailable on this server" and the rest of the verifier works as before.
- Re-check after the player fixes a container (user decision: on close): when the player closes a
  container GUI whose position the active verifier tracks, that one container is re-requested from the
  server (single player: re-read directly) and its result updated. Changes made by hoppers or other
  players are not picked up until the next chunk re-check or verify; accepted.
- Pending retry (my call): containers whose answer came back empty because the server chunk was unloaded
  stay pending and are re-requested when the verifier re-checks their chunk or a re-fetch is triggered;
  at most one request per container per few seconds, no endless loop.
- Schematic block without tile entity NBT, or a container tile entity with no `Items` tag (my call):
  **not checked** (counted as "contents unknown in schematic"), never as "expected empty". An `Items`
  tag that exists and is empty means expected empty.
- Which blocks (my call): plain inventories only — chest, trapped chest, hopper, dispenser, dropper,
  shulker boxes. Furnaces, brewing stands and jukeboxes are skipped: their slots change on their own
  and would give false "wrong" results.
- List entries (my call): one entry per container position (`Chest @ x y z` + the diff); no grouping of
  equal diffs. Selection/highlight per entry as for block results.
- The two switches are verifier settings saved with the verifier like its other toggles.

## Left to the builder
- Where exactly in `SchematicVerifier`/its task the per-chunk hook sits, data structures, colour value
  for the new category (a config `DualColorConfig` like the others), lang keys, exact HUD wording.
- Whether the server needs any change at all. Expected: no. If the 4M-block whole-column scan per
  request is too slow for per-chunk boxes, adding a tile-entity-only fast path in `LitematicaSaveHandler`
  (iterate the chunk's tile entity map instead of every block) is acceptable.
- Tests: comparison logic (Counts/Slots, renamed vs normal, nested shulker, empty, loot table) as
  headless checks; GUI and network checked in game.
