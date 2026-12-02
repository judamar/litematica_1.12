# Material Finder Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A toggle (config + hotkey) that scans containers within a radius once, reads their contents through `ContainerContentsFetcher`, and marks every container holding items the material list HUD still shows as missing, with a box and floating text (top 3 `Item xN`, `(in shulker)`, `+N more`); closing a container re-reads only it.

**Architecture:** A pure matcher (`MaterialFinder.match`) turns the missing set and a container tag into lines, using `ContainerItemCounter` plus one new nested-contents helper. `MaterialFinder` is a singleton `ContainerContentsTarget`: builds the missing set from the HUD-active list, finds client tile entities in the radius, queues them per chunk, keeps markers/pending, and hooks into the fetcher's close re-check. `OverlayRenderer` draws markers from the existing post-world render path with `RenderUtils.renderBlockOutline` and vanilla `EntityRenderer.drawNameplate`.

**Tech Stack:** Java 8, MC 1.12.2, LiteLoader, malilib 0.54, fastutil; headless checks via `build-env/build.sh checkContainerItems build`.

**Spec:** `docs/superpowers/specs/2026-12-02-material-finder-design.md`

## Global Constraints
- Java files CRLF; `en_us.lang` LF; 4-space Allman style.
- No new dependencies, no new mixins.
- Build only with `build-env/build.sh checkContainerItems build`.
- New checks in `src/test/java`, registered in `ContainerItemCounterCheck.main` (`failed += X.run(...)`).
- An unread container never gets a marker and never loses one because of an unread (null) result.
- Requests only through `ContainerContentsFetcher.INSTANCE.queue` (per chunk).
- Radius config: default 32, range 1..48 (at most 7x7 = 49 chunk batches).

## Review Focus
1. Item identity: counter keys are `ItemType(stack,false,true)`, the block material list uses `ItemType(stack,false,false)`; named/enchanted stacks must still match the block list. Test `matchIgnoresNbtForBlockList` (Task 1).
2. A null read (unloaded chunk) must not erase or create a marker. Test `nullContentsKeepPendingAndNoMarker` (Task 2).
3. Close re-check must drop the marker once no missing items remain. Test `foundContentsMakeAndRemoveMarker` (Task 2).
4. Server never answers: one message, pending cleared. Test `unavailableClearsPendingOnce` (Task 2).
5. Nested shulker counts multiplied by box count and flagged `(in shulker)`; loose + nested of one item = one line. Test `nestedShulkerItemsAreFlagged` (Task 1).

---

### Task 1: Pure matcher with nested-shulker origin

**Files:**
- Modify: `src/main/java/fi/dy/masa/litematica/materials/ContainerItemCounter.java`
- Create: `src/main/java/fi/dy/masa/litematica/materials/MaterialFinder.java` (only `Line` and static `match`)
- Test: `src/test/java/fi/dy/masa/litematica/materials/MaterialFinderCheck.java`; register in `ContainerItemCounterCheck.java`

**Interfaces:**
- Consumes: `ContainerItemCounter.addBlockEntity(NBTTagCompound, Object2LongOpenHashMap<ItemType>)`, `addItems(...)`, `ContainerItemCounterCheck.container(ItemStack...)`
- Produces: `static void ContainerItemCounter.addNestedContents(NBTTagCompound tag, Object2LongOpenHashMap<ItemType> counts)`; `public static class MaterialFinder.Line { public final ItemType type; public final long count; public final boolean inShulker; }`; `public static List<MaterialFinder.Line> MaterialFinder.match(Map<ItemType, Long> missing, boolean checkNbt, NBTTagCompound container)`

- [ ] **Write failing checks** (pattern of `ContainerDiscountCheck`; register `failed += MaterialFinderCheck.run((name, check) -> run(name, check::run));`):
```java
static void matchListsOnlyMissingSortedByCount() {
    Map<ItemType, Long> missing = new HashMap<>();
    missing.put(new ItemType(new ItemStack(Blocks.GLASS), false, true), 100L);
    missing.put(new ItemType(new ItemStack(Items.STICK), false, true), 5L);
    NBTTagCompound c = ContainerItemCounterCheck.container(new ItemStack(Items.STICK, 3), new ItemStack(Blocks.GLASS, 64), new ItemStack(Blocks.DIRT, 9));
    List<MaterialFinder.Line> lines = MaterialFinder.match(missing, true, c);
    assert lines.size() == 2 : lines;
    assert lines.get(0).count == 64 && lines.get(0).type.getStack().getItem() == Item.getItemFromBlock(Blocks.GLASS);
    assert lines.get(1).count == 3 && !lines.get(1).inShulker;
    assert MaterialFinder.match(missing, true, ContainerItemCounterCheck.container(new ItemStack(Blocks.DIRT, 1))).isEmpty();
}
static void nestedShulkerItemsAreFlagged() {
    ItemStack box = new ItemStack(Blocks.PURPLE_SHULKER_BOX, 2);
    box.setTagInfo("BlockEntityTag", ContainerItemCounterCheck.container(new ItemStack(Items.DIAMOND, 3)));
    Map<ItemType, Long> missing = Collections.singletonMap(new ItemType(new ItemStack(Items.DIAMOND), false, true), 50L);
    List<MaterialFinder.Line> lines = MaterialFinder.match(missing, true, ContainerItemCounterCheck.container(box, new ItemStack(Items.DIAMOND, 1)));
    assert lines.size() == 1 && lines.get(0).count == 7 && lines.get(0).inShulker : lines;
}
static void matchIgnoresNbtForBlockList() {
    ItemStack named = new ItemStack(Blocks.GLASS, 4); named.setStackDisplayName("x");
    Map<ItemType, Long> missing = Collections.singletonMap(new ItemType(new ItemStack(Blocks.GLASS), false, false), 10L);
    assert MaterialFinder.match(missing, false, ContainerItemCounterCheck.container(named)).get(0).count == 4;
    Map<ItemType, Long> missingNbt = Collections.singletonMap(new ItemType(new ItemStack(Blocks.GLASS), false, true), 10L);
    assert MaterialFinder.match(missingNbt, true, ContainerItemCounterCheck.container(named)).isEmpty();
}
```
- [ ] **Run** `build-env/build.sh checkContainerItems build` — Expected: FAIL (compile error, `MaterialFinder` missing).
- [ ] **Implement:** `addNestedContents`: for each top-level `Items` compound, if its stack tag has `BlockEntityTag` with `Items`, `addItems(thatList, stack.getCount(), counts)` (no `addStack` for the box). `match`: `total` via `addBlockEntity`, `nested` via `addNestedContents`; for each key of `total`, `k = checkNbt ? key : new ItemType(key.getStack(), false, false)`; if `missing.containsKey(k)` accumulate under `k` and `inShulker |= nested.getLong(key) > 0`; sort by count descending; count shown = found count.
- [ ] **Run** — Expected: "Container item checks passed", BUILD SUCCESSFUL.
- [ ] **Commit** "Add the material finder matcher with nested shulker origin" (+ Co-Authored-By line).

### Task 2: MaterialFinder target, scan, close re-check, config, message

**Files:**
- Modify: `materials/MaterialFinder.java`, `network/ContainerContentsFetcher.java` (`checkContainerClosed`), `config/Configs.java` (InfoOverlays), `config/HotkeyCallbacks.java`, `event/ClientWorldChangeHandler.java`, `src/main/resources/assets/litematica/lang/en_us.lang`
- Test: `MaterialFinderCheck.java`

**Interfaces:**
- Consumes: `ContainerContentsFetcher.INSTANCE.queue(ContainerContentsTarget, Collection<BlockPos>)`, `positionsToRecheck(target, pos)`, `ContainerContentsComparator.isCheckedContainer`, `DataManager.getMaterialList()`, `DataManager.getContainerMaterialList()`, `getHudRenderer().getShouldRenderCustom()`, `getMissingMaterials(false)`, `getMultipliedMissingCount(entry)`, `entry.getAvailableCount()`, malilib message dispatch.
- Produces: `MaterialFinder implements ContainerContentsTarget` with `public static final MaterialFinder INSTANCE`, package-private constructor, `public void scan(World world, double x, double y, double z, int radius)`, `public void clear()`, `public Long2ObjectOpenHashMap<List<Line>> getMarkers()`, `public int getPendingCount()`, `public boolean isContentsUnavailable()`, `void setMissingForTest(Map<ItemType, Long>, boolean checkNbt)`, `void trackForTest(long)`; `Configs.InfoOverlays.MATERIAL_FINDER = new HotkeyedBooleanConfig("materialFinder", false, "")`, `Configs.InfoOverlays.MATERIAL_FINDER_RADIUS = new IntegerConfig("materialFinderRadius", 32, 1, 48)`.

- [ ] **Write failing checks:**
```java
static void foundContentsMakeAndRemoveMarker() {
    MaterialFinder f = new MaterialFinder();
    f.setMissingForTest(Collections.singletonMap(new ItemType(new ItemStack(Items.STICK), false, true), 5L), true);
    long p = new BlockPos(1, 2, 3).toLong(); f.trackForTest(p);
    assert f.isExpectedContainer(p) && f.getPendingCount() == 1;
    f.setFoundContents(p, ContainerItemCounterCheck.container(new ItemStack(Items.STICK, 2)));
    assert f.getMarkers().get(p).get(0).count == 2 && f.getPendingCount() == 0;
    f.setFoundContents(p, ContainerItemCounterCheck.container(new ItemStack(Blocks.DIRT, 1)));
    assert f.getMarkers().containsKey(p) == false;
}
static void nullContentsKeepPendingAndNoMarker() {
    MaterialFinder f = new MaterialFinder();
    f.setMissingForTest(Collections.singletonMap(new ItemType(new ItemStack(Items.STICK), false, true), 5L), true);
    long p = 7L; f.trackForTest(p);
    f.setFoundContents(p, null);
    assert f.getMarkers().isEmpty() && f.getPendingCount() == 1;
    f.setFoundContents(p, ContainerItemCounterCheck.container(new ItemStack(Items.STICK, 1)));
    f.setFoundContents(p, null);
    assert f.getMarkers().containsKey(p);
}
static void unavailableClearsPendingOnce() {
    MaterialFinder f = new MaterialFinder(); f.trackForTest(9L);
    f.setContentsUnavailable(true);
    assert f.getPendingCount() == 0 && f.isContentsUnavailable();
}
static void untrackedPositionIsIgnored() {
    MaterialFinder f = new MaterialFinder();
    f.setFoundContents(42L, ContainerItemCounterCheck.container(new ItemStack(Items.STICK, 1)));
    assert f.getMarkers().isEmpty() && f.isExpectedContainer(42L) == false;
}
```
(Message sending guarded so it is skipped headless.)
- [ ] **Run** — Expected: FAIL (compile error).
- [ ] **Implement:**
  - Fields: `LongOpenHashSet tracked, pending`, `Long2ObjectOpenHashMap<List<Line>> markers`, `Map<ItemType, Long> missing`, `boolean checkNbt, contentsUnavailable`.
  - `readHudMissing()`: container list if non-null and its HUD shown (`checkNbt = true`), else block material list if its HUD shown (`checkNbt = false`); per entry `n = getMultipliedMissingCount(e) - e.getAvailableCount()`, keep `n > 0`. Called in `scan` and before each match (skipped when set by `setMissingForTest`).
  - `scan`: `clear()`; over a copy of `world.loadedTileEntityList`, keep TEs with `getDistanceSq <= r*r` and `isCheckedContainer(te.writeToNBT(new NBTTagCompound()))`; add to `tracked`/`pending`; group per chunk and `queue` once per chunk. Empty missing set → hotbar message `litematica.message.material_finder.nothing_missing`, no scan.
  - `setFoundContents`: ignore untracked; null → back to `pending`, keep marker; else remove from `pending`, `lines = match(...)`, remove marker if empty else put.
  - `setContentsUnavailable(true)`: flag, clear `pending`, warning `litematica.message.material_finder.unavailable` once per scan.
  - `checkContainerClosed`: `if (pos != null && Configs.InfoOverlays.MATERIAL_FINDER.getBooleanValue()) this.queue(MaterialFinder.INSTANCE, positionsToRecheck(MaterialFinder.INSTANCE, pos));`
  - Configs: both options in `InfoOverlays.OPTIONS`, `MATERIAL_FINDER` in `InfoOverlays.HOTKEYS` (like `VERIFIER_OVERLAY_RENDERING`, unbound).
  - `HotkeyCallbacks.init`: value-change callback on `MATERIAL_FINDER`: on → `scan(mc.world, player pos, radius)`, off → `clear()`.
  - `ClientWorldChangeHandler`: `MaterialFinder.INSTANCE.clear();`
  - Lang (LF): config names/comments for `materialFinder`, `materialFinderRadius`; `litematica.message.material_finder.unavailable=Material Finder: contents unavailable on this server`; `litematica.message.material_finder.nothing_missing=Material Finder: no material list HUD with missing items`; `litematica.label.material_finder.in_shulker=(in shulker)`; `litematica.label.material_finder.more=+%d more`.
- [ ] **Run** — Expected: passed, BUILD SUCCESSFUL.
- [ ] **Commit** "Add the material finder scan, close re-check and config toggle".

### Task 3: In-world boxes and floating text

**Files:**
- Modify: `render/OverlayRenderer.java`, `event/RenderHandler.java`, `materials/MaterialFinder.java`
- Test: `MaterialFinderCheck.java`

**Interfaces:**
- Consumes: `MaterialFinder.INSTANCE.getMarkers()`, `RenderUtils.renderBlockOutline(BlockPos, float, float, Color4f, Entity, float)`, vanilla `EntityRenderer.drawNameplate(...)`, render manager viewer pos / view angles.
- Produces: `public static List<String> MaterialFinder.textLines(List<Line> lines)`; `public void OverlayRenderer.renderMaterialFinder(float partialTicks)`.

- [ ] **Write failing check:**
```java
static void textLinesCapAtThreeWithMore() {
    List<MaterialFinder.Line> l = new ArrayList<>();
    for (int i = 0; i < 5; ++i) l.add(new MaterialFinder.Line(new ItemType(new ItemStack(Items.STICK), false, true), 10 - i, i == 0));
    List<String> t = MaterialFinder.textLines(l);
    assert t.size() == 4 && t.get(0).endsWith("x10 (in shulker)") && t.get(3).equals("+2 more") : t;
    assert MaterialFinder.textLines(l.subList(0, 2)).size() == 2;
}
```
(Headless returns raw translation keys; adapt the assertion to compute expected text with the same helper if needed.)
- [ ] **Run** — Expected: FAIL (compile error).
- [ ] **Implement:** `textLines` as above. `renderMaterialFinder`: skip if empty; depth off, `renderBlockOutline(pos, 0.002f, 2f, Color4f.fromColor(0xFF30FF30), camera, partialTicks)`; then for each marker `drawNameplate` per line above the block (top line highest), through walls; skip markers > 64 blocks from the camera. `RenderHandler.onPostWorldRender`, inside `MAIN_RENDERING_TOGGLE`: call it when `MATERIAL_FINDER` is on.
- [ ] **Run** — Expected: passed, BUILD SUCCESSFUL.
- [ ] **Commit** "Render the material finder markers and item text".
- [ ] **In-game checklist** (single player and Carpet Aquarium server):
  - [ ] No material list HUD: toggling on shows the "no material list HUD" message, no markers.
  - [ ] Block material list HUD: chest with missing blocks gets a green box and `Glass x64`, visible through walls; others none.
  - [ ] Container Items HUD: renamed item matches only `[Renamed]`.
  - [ ] Shulker inside a chest shows `(in shulker)`; placed shulker marked.
  - [ ] More than 3 items shows `+N more`.
  - [ ] Empty the chest and close it: marker disappears (both halves of a double chest).
  - [ ] Beyond radius / unloaded: no marker. Radius 48: no kick or lag.
  - [ ] Server without `litematica:save`: "contents unavailable" once after ~15 s.
  - [ ] Toggle off removes markers; dimension/world change clears them.
  - [ ] Hotkey and config button both toggle.

## Open points for the implementer (verify in code)
- `HotkeyedBooleanConfig` value-change callback API in malilib 0.54 and that it fires on hotkey toggles.
- `ContainerContentsComparator.CHECKED_IDS` covers chest, trapped chest, shulker, hopper, dispenser, dropper (no furnace); client-side `writeToNBT` on MP TEs includes `id`.
- Saved `true` config at startup: force off on world load or rescan.
- Warning message API name in malilib 0.54.
- Shown count = found count (not min(found, missing)) — implementer's call, ruling: found count.
