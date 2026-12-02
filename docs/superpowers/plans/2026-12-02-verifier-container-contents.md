# Verifier Container Contents Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The Schematic Verifier reports containers whose items differ from the schematic, in a Counts or Slots mode, with server-fetched contents in multiplayer.

**Architecture:** A pure comparator turns two tile entity compounds into EQUAL / DIFFERENT (+ diff lines) / NOT_CHECKED. The verifier task records correct-block containers per chunk; a fetcher gets the world compounds (integrated server world in single player, `litematica:save` requests in multiplayer) and feeds results back. A mismatch is stored as a `ContainerContentsPair` (a `BlockStatePair` subclass keyed by position) inside the existing per-chunk results, so lists, selection, ignore, highlight and info HUD work unchanged.

**Tech Stack:** Java 8, LiteLoader MC 1.12.2, malilib 0.53, ForgeGradle 2.3 via `build-env/build.sh`.

**Spec:** `docs/superpowers/specs/2026-12-02-verifier-container-contents-design.md`

## Global Constraints

- Build/check only with `build-env/build.sh checkContainerItems build`; never `CLEAN=1` or `clean`.
- Checks are assert-based `main` code run by the `checkContainerItems` JavaExec task (`-ea`); no JUnit.
- Java files are CRLF in the working tree; keep each touched file's line endings.
- Contents switch off ⇒ verifier behaves exactly as today (no requests, no new results, same counts).
- Unknown/not yet fetched ⇒ pending, never wrong. Unloaded server chunks come back without tile entities ⇒ pending.
- Checked containers: tile entity ids `minecraft:chest` (incl. trapped), `minecraft:hopper`, `minecraft:dispenser`, `minecraft:dropper`, `minecraft:shulker_box`. Nothing else.
- Schematic tile entity missing, or without an `Items` tag ⇒ NOT_CHECKED. Present empty `Items` ⇒ expected empty.
- Both sides have no items and at least one has `LootTable` ⇒ EQUAL.
- Item identity = malilib `new ItemType(stack, false, true)`; labels = `MaterialListContainers.getItemDisplayName(stack)`.
- Only compared where the block result is `CORRECT_STATE`.
- Server repo is not changed by this plan. If Task 3's in-game check shows server lag, that is a follow-up in `/mnt/General/CARPET/judamar_carpet/final development/Carpet-Aquarium-Addition` on a new branch.
- Commit trailer: `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Review Focus

1. Chest in an unloaded server chunk: must stay pending, not reported wrong (Task 3 check `unloadedChunkIsPending`).
2. Auto Refresh re-check of a chunk replaces its results map: contents results for that chunk must be re-requested, not silently dropped forever (Task 2 check `recheckClearsAndRequeues`).
3. Double chest: both halves are separate tile entities with 27 slots each; each compared on its own (Task 1 check `slotsModeComparesBySlotIndex` covers slot indexes; nothing merges halves).
4. Server without the rule: after 3 failures the category shows unavailable and no more requests are sent (Task 3 check `failuresStopRequests`).
5. Status line totals: `WRONG_CONTENTS` pairs must not be counted in total/correct block numbers (Task 2 check `statusTotalsIgnoreContents`).

---

### Task 1: Contents comparator

**Files:**
- Create: `src/main/java/fi/dy/masa/litematica/schematic/verifier/ContainerContentsComparator.java`
- Create: `src/test/java/fi/dy/masa/litematica/schematic/verifier/ContainerContentsCheck.java`
- Modify: `src/test/java/fi/dy/masa/litematica/materials/ContainerItemCounterCheck.java` (call `ContainerContentsCheck.run()` after the existing checks, before the failure tally, sharing its failure count)

**Interfaces:**
- Produces:
  - `enum ContainerContentsComparator.Outcome { NOT_CHECKED, EQUAL, DIFFERENT }`
  - `final class ContainerContentsComparator.Result { public final Outcome outcome; public final List<String> lines; }` (`lines` empty unless DIFFERENT)
  - `static boolean isCheckedContainer(@Nullable NBTTagCompound tileEntityTag)` — by `id`
  - `static Result compare(@Nullable NBTTagCompound expected, @Nullable NBTTagCompound found, boolean slotMode)`
  - Line formats (exact, lang keys added in Task 4 use the same text): Counts mode `"Missing <n> <label>"` and `"Extra <n> <label>"`, missing lines first, each group sorted by label; Slots mode `"Slot <i>: <expectedLabel> x<n> ≠ <foundLabel> x<m>"`, empty side written as `empty`, sorted by slot.

- [ ] **Step 1: Write the failing checks** in `ContainerContentsCheck.run()` (build tags with helper `chest(Object... slotItemCount)`; renamed stick = stick with `display.Name`):
  - `countsModeIgnoresSlots`: expected slot0 stick x5, found slot7 stick x5 ⇒ EQUAL.
  - `countsModeReportsMissingAndExtra`: expected stick x5 + renamed "Filler" stick x3; found stick x6 ⇒ DIFFERENT, lines == `["Missing 3 [Renamed] Filler (Stick)", "Extra 1 [Normal] Stick"]`.
  - `slotsModeComparesBySlotIndex`: same items as `countsModeIgnoresSlots` in Slots mode ⇒ DIFFERENT, lines == `["Slot 0: [Normal] Stick x5 ≠ empty", "Slot 7: empty ≠ [Normal] Stick x5"]`.
  - `nestedShulkerMustMatch`: shulker item with different inside items on each side ⇒ DIFFERENT in both modes.
  - `missingItemsTagIsNotChecked`: expected tag without `Items` ⇒ NOT_CHECKED; expected `null` ⇒ NOT_CHECKED.
  - `emptyItemsMeansEmpty`: expected `Items` = [], found stick x1 ⇒ DIFFERENT.
  - `lootTableBothEmptyIsEqual`: expected `LootTable` and no items, found no items ⇒ EQUAL.
  - `onlyPlainInventories`: `isCheckedContainer` true for the five ids, false for `minecraft:furnace`, `minecraft:brewing_stand`, `minecraft:jukebox`, null.
- [ ] **Step 2: Run** `build-env/build.sh checkContainerItems` — Expected: compile FAIL (`ContainerContentsComparator` not found).
- [ ] **Step 3: Implement** `ContainerContentsComparator`. Read stacks with `new ItemStack(slotTag)`; Counts mode = two `Object2LongOpenHashMap<ItemType>` diffed; Slots mode = per slot index 0..max compare `ItemType` and count. Copy tags before parsing (as `ContainerItemCounter` does).
- [ ] **Step 4: Run** `build-env/build.sh checkContainerItems` — Expected: `Container item checks passed`.
- [ ] **Step 5: Commit** `Add the container contents comparator for the verifier`.

### Task 2: Verifier results model

**Files:**
- Modify: `src/main/java/fi/dy/masa/litematica/schematic/verifier/VerifierResultType.java` (add `WRONG_CONTENTS("litematica.name.schematic_verifier.wrong_contents", Configs.Colors.VERIFIER_WRONG_CONTENTS)`; add to `INCORRECT_TYPES` and `SELECTABLE_CATEGORIES` after `WRONG_STATE`)
- Modify: `src/main/java/fi/dy/masa/litematica/config/Configs.java` (`VERIFIER_WRONG_CONTENTS = new DualColorConfig("verifierWrongContents", "#4CFFFF00", "#FFFFFF55")`, added to the list and to `setVerifierColorTooltips`)
- Create: `src/main/java/fi/dy/masa/litematica/schematic/verifier/ContainerContentsPair.java`
- Modify: `src/main/java/fi/dy/masa/litematica/schematic/verifier/SchematicVerifier.java`
- Modify: `src/main/java/fi/dy/masa/litematica/task/SchematicVerifierTask.java`
- Test: `ContainerContentsCheck.java`

**Interfaces:**
- Consumes: Task 1 `Result`, `Outcome`, `isCheckedContainer`.
- Produces:
  - `class ContainerContentsPair extends BlockStatePair { public final long posLong; public final List<String> lines; ContainerContentsPair(IBlockState state, long posLong, List<String> lines) }` — type `WRONG_CONTENTS`, expected = found = state; `equals`/`hashCode` = class + posLong.
  - `SchematicVerifier`:
    - `boolean isContentsCheckEnabled()`, `void toggleContentsCheck()` (default off; toggling resets data like `reset()` so the next start is consistent)
    - `boolean isSlotMode()`, `void toggleSlotMode()` (default false = Counts; toggling re-compares already fetched tags, no new requests)
    - `void addExpectedContainers(ChunkPos chunk, Long2ObjectOpenHashMap<NBTTagCompound> expectedByPos)` — called by the task after `addBlockResultsFromWorld` for the same chunk; stores expected tags, marks all as pending, hands positions to the fetcher (Task 3; until then a no-op `Consumer<Collection<BlockPos>> contentsRequester` field set by Task 3).
    - `void setFoundContents(long posLong, @Nullable NBTTagCompound found)` — `null` ⇒ stays pending; else compare, put/remove the `ContainerContentsPair` in that chunk's results map, clear pending, set dirty flags, fire `statusChangeListener`.
    - `int getPendingContentsCount()`, `boolean isContentsUnavailable()`, `void setContentsUnavailable(boolean)`
  - `getCurrentStatus()` skips pairs of type `WRONG_CONTENTS` in its totals.
- Task change: in `checkBlock`, when type is `CORRECT_STATE`, the verifier's contents check is on, and the schematic tile entity (`schematicChunk.getTileEntity(pos, Chunk.EnumCreateEntityType.CHECK)`) written to NBT passes `isCheckedContainer` and has `Items`, add it to the chunk's expected map. Passed via `addExpectedContainers`.

- [ ] **Step 1: Write the failing checks** (use `new SchematicVerifier()`; positions in chunk 0,0; seed a chunk with `addBlockResultsFromWorld` of one CORRECT_STATE chest pair first):
  - `wrongContentsAreCounted`: `addExpectedContainers` with chest(stick x5) at (1,64,1); `setFoundContents` with empty chest ⇒ `getTotalPositionCountFor(WRONG_CONTENTS) == 1`, `getPendingContentsCount() == 0`.
  - `fixedContainerIsCleared`: then `setFoundContents` with matching chest ⇒ count 0.
  - `nullFoundStaysPending`: `setFoundContents(pos, null)` ⇒ pending 1, wrong 0.
  - `statusTotalsIgnoreContents`: with one wrong-contents result, `getCurrentStatus().totalBlocks` equals the count without it.
  - `slotModeToggleRecompares`: found = same items in other slot; Counts ⇒ 0 wrong; `toggleSlotMode()` ⇒ 1 wrong.
  - `recheckClearsAndRequeues`: after a result, calling `addBlockResultsFromWorld` for the chunk again then `addExpectedContainers` again ⇒ wrong 0, pending 1, and the requester received the position again.
  - `contentsOffChangesNothing`: with the check off, `addExpectedContainers` is ignored ⇒ pending 0, requester not called.
- [ ] **Step 2: Run** `build-env/build.sh checkContainerItems` — Expected: compile FAIL on the new methods.
- [ ] **Step 3: Implement** the type, color, pair and verifier methods above; the task hook last.
- [ ] **Step 4: Run** `build-env/build.sh checkContainerItems` — Expected: passed.
- [ ] **Step 5: Commit** `Track container contents results in the schematic verifier`.

### Task 3: Fetching world contents

**Files:**
- Create: `src/main/java/fi/dy/masa/litematica/network/ContainerContentsFetcher.java`
- Modify: `src/main/java/fi/dy/masa/litematica/network/SchematicSavePacketHandler.java` (route responses: `ContainerContentsFetcher.INSTANCE.onResponse(id, tag)` before `ServerContainerSync`)
- Modify: `src/main/java/fi/dy/masa/litematica/scheduler/ClientTickHandler.java` (call `ContainerContentsFetcher.INSTANCE.onTick(mc)`)
- Modify: `src/main/java/fi/dy/masa/litematica/event/ClientWorldChangeHandler.java` (call `reset()`)
- Modify: `SchematicVerifier` constructor to set its requester to the fetcher.
- Test: `ContainerContentsCheck.java`

**Interfaces:**
- Consumes: Task 2 `setFoundContents`, `setContentsUnavailable`, `getExpected...` as needed.
- Produces (`ContainerContentsFetcher`, singleton `INSTANCE`):
  - `void queue(SchematicVerifier verifier, Collection<BlockPos> positions)`
  - `void onTick(Minecraft mc)` — sends queued work; detects container GUI close (below).
  - `boolean onResponse(UUID id, NBTTagCompound tag)` — false if not ours.
  - `void reset()`
  - `static int[] boundsOf(Collection<BlockPos> positions)` — `{minX,minY,minZ,maxX,maxY,maxZ}` inclusive.
  - `static Long2ObjectOpenHashMap<NBTTagCompound> parseResponse(int[] bounds, NBTTagCompound response)` — region name `"contents"`, relative x/y/z → absolute posLong; entries outside bounds dropped.
- Behaviour:
  - Single player (`GameUtils.isSinglePlayer()`): read `WorldUtils.getBestWorld(mc).getTileEntity(pos)` → `writeToNBT`, on the client thread, at most 64 positions per tick.
  - Multiplayer: one request per queued chunk batch, same packet format as `ServerContainerSync.sendRequest` but region `"contents"` = `boundsOf(batch)`, `BlockEntities=true`, everything else false. Max 4 in flight, 250 ms min between sends, 5000 ms timeout; a timeout counts a failure, any answer resets failures; at 3 failures call `setContentsUnavailable(true)` on queued verifiers and drop the queue.
  - Requested positions absent from the answer ⇒ `setFoundContents(pos, null)` (pending).
  - Close hook: when `mc.currentScreen` changes from a `GuiContainer` to anything else, and the block pos recorded from `mc.objectMouseOver` when it opened is a tracked expected container of the selected verifier, `queue` that one position.

- [ ] **Step 1: Write the failing checks**:
  - `boundsCoverAllPositions`: (1,64,1),(5,70,3) ⇒ `[1,64,1,5,70,3]`.
  - `parseResponseMapsRelativePositions`: a response with a chest at relative (4,6,2) for bounds starting (1,64,1) ⇒ key `BlockPos(5,70,3).toLong()`; an entry at relative (9,0,0) is dropped.
  - `unloadedChunkIsPending`: a response with no entries for a queued position ⇒ verifier pending stays 1, wrong 0 (drive via `onResponse` with a request id taken from a package-private `sendForTest` hook or by making the pending-map entry directly; builder's choice, no network).
  - `failuresStopRequests`: three expired requests ⇒ `isContentsUnavailable()` true and the queue is empty.
- [ ] **Step 2: Run** `build-env/build.sh checkContainerItems` — Expected: compile FAIL.
- [ ] **Step 3: Implement** the fetcher and the four hooks.
- [ ] **Step 4: Run** `build-env/build.sh checkContainerItems build` — Expected: passed, `BUILD SUCCESSFUL`.
- [ ] **Step 5: Commit** `Fetch container contents for the verifier from the world or server`.

### Task 4: Verifier screen, list rows and texts

**Files:**
- Modify: `src/main/java/fi/dy/masa/litematica/gui/SchematicVerifierScreen.java` (two `OnOffButton`s on the second row after the categories dropdown: `litematica.button.schematic_verifier.toggle_contents` → `isContentsCheckEnabled/toggleContentsCheck`; mode button label `Contents: Counts` / `Contents: Slots` → `toggleSlotMode`, enabled only when contents check is on; status label adds wrong-contents count, `pending <n>` and the unavailable text)
- Modify: `src/main/java/fi/dy/masa/litematica/gui/widget/list/entry/SchematicVerifierResultEntryWidget.java` (for a `ContainerContentsPair`: found column text = `x y z` of `posLong`; hover = `getHoverInfoFactory().addStrings(lines)` instead of the block info widget)
- Modify: `src/main/java/fi/dy/masa/litematica/schematic/verifier/SchematicVerifier.java` `updateInfoHudLines` (contents entries show `<block> x y z (contents)`)
- Modify: `src/main/resources/assets/litematica/lang/en_us.lang` (keys: `litematica.name.schematic_verifier.wrong_contents=Wrong contents`, its `.widget` key as the other categories, the two button keys + hovers, `litematica.label.schematic_verifier.contents_pending=Pending contents: %s`, `litematica.label.schematic_verifier.contents_unavailable=Contents unavailable on this server`)
- Modify: `docs/superpowers/plans/2026-12-02-verifier-container-contents.md` only to tick boxes.

**Interfaces:** Consumes Task 2/3 only.

- [ ] **Step 1: Implement** the screen, row, HUD and lang changes (GUI cannot run headless; no failing check first — the checks of Tasks 1–3 stay green).
- [ ] **Step 2: Run** `build-env/build.sh checkContainerItems build` — Expected: passed, `BUILD SUCCESSFUL`.
- [ ] **Step 3: Commit** `Add the container contents controls to the verifier screen`.
- [ ] **Step 4: In-game checklist** (user, multiplayer on Carpet Aquarium Addition with `modLitematicaServerSave` true, and single player):
  1. Contents off: verifier results identical to before.
  2. Chest with stick x5 in the schematic, world chest empty ⇒ one Wrong contents row; hover shows `Missing 5 [Normal] Stick`.
  3. Fill it, close the chest ⇒ row disappears within a second.
  4. Same items in other slots ⇒ correct in Counts, wrong in Slots.
  5. Renamed vs normal and a shulker with wrong inside ⇒ reported.
  6. Placement partly in unloaded chunks ⇒ shown as pending, not wrong.
  7. Server with the rule off ⇒ "Contents unavailable on this server", rest works.
  8. Large placement (≥ 200 containers): no kick, no noticeable server lag.
