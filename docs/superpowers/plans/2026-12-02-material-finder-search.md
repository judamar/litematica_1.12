# Material Finder Search Mode Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let the player pick any items (searchable grid of all items, or the held item) and have the Material Finder mark nearby containers holding them, with a count per item.

**Architecture:** `MaterialFinder` gets a manual selection (`Set<ItemType>`, key `new ItemType(stack, false, false)`). While non-empty, `readHudMissing()` builds `missing` from it (value `Long.MAX_VALUE`, unused) with `checkNbt = false` and skips the HUD; scan, `match`, markers, rendering and re-check are unchanged (`match` already reports found counts). New `MaterialFinderSearchScreen` (malilib `BaseScreen`, like `PlacementGridSettingsScreen`/`BaseSaveSchematicScreen`): `BaseTextFieldWidget`, paged grid of `ItemStackWidget`, buttons Hand/Search/Clear/prev/next. Pure static `filter` in `MaterialFinder` for the headless check.

**Tech Stack:** Java 8, MC 1.12.2, LiteLoader, malilib 0.54 (0.53 sources jar for API lookup), checks via `ContainerItemCounterCheck.main`.

**Spec:** `docs/superpowers/specs/2026-12-02-material-finder-search-design.md`

## Global Constraints
- Java CRLF, `en_us.lang` LF. Build only `build-env/build.sh checkContainerItems build`.
- No NBT matching in manual mode, no saved selections, no new configs except the hotkey.
- Empty selection = exactly today's behaviour; existing checks stay green.
- Read malilib API from `~/.gradle/caches/modules-2/files-2.1/fi.dy.masa.malilib/malilib-liteloader-1.12.2/0.53.0/*/malilib-liteloader-1.12.2-0.53.0-sources.jar` (and check against the 0.54 jar); never guess method names.

## Review Focus
1. Non-empty selection replaces the HUD missing set, NBT ignored — `manualSelectionOverridesHud` (Task 1).
2. Empty selection falls back to the HUD — `clearedSelectionFallsBackToHud` (Task 1).
3. Filter: case-insensitive substring, empty query = all, order kept — `filterIsCaseInsensitiveSubstring` (Task 1).
4. Selection key ignores NBT and count — `selectionKeyIgnoresNbtAndCount` (Task 1).
5. World change clears the selection — `ClientWorldChangeHandler` (Task 2), in-game list.

---

### Task 1: Manual selection and filter in MaterialFinder

**Files:** Modify `src/main/java/fi/dy/masa/litematica/materials/MaterialFinder.java`; test `src/test/java/fi/dy/masa/litematica/materials/MaterialFinderCheck.java`.

**Interfaces (produces):**
```java
public static ItemType selectionKey(ItemStack stack)      // new ItemType(stack, false, false) (copy the stack if ItemType does not)
public boolean toggleSelected(ItemStack stack)            // true if now selected
public boolean isSelected(ItemStack stack)
public void addSelected(ItemStack stack)                  // ignores empty stacks
public void clearSelection()
public boolean hasSelection()
public static List<ItemStack> filter(List<ItemStack> all, String query)
```
`readHudMissing()`, right after the `missingFixed` early return: if the selection is non-empty, `missing` = selection keys -> `Long.MAX_VALUE`, `checkNbt = false`, return true.

- [ ] Failing checks (register in `run()`):
```java
static void manualSelectionOverridesHud() {
    MaterialFinder f = new MaterialFinder();
    ItemStack named = new ItemStack(Blocks.PISTON, 5); named.setStackDisplayName("x");
    f.addSelected(new ItemStack(Blocks.PISTON));
    long p = 11L; f.trackForTest(p);
    f.setFoundContents(p, ContainerItemCounterCheck.container(named, new ItemStack(Blocks.DIRT, 3)));
    List<MaterialFinder.Line> l = f.getMarkers().get(p);
    assert l != null && l.size() == 1 && l.get(0).count == 5 : l;
}
static void clearedSelectionFallsBackToHud() {
    MaterialFinder f = new MaterialFinder();
    f.addSelected(new ItemStack(Blocks.PISTON)); f.clearSelection();
    assert f.hasSelection() == false;
    long p = 12L; f.trackForTest(p);
    f.setFoundContents(p, ContainerItemCounterCheck.container(new ItemStack(Blocks.PISTON, 1)));
    assert f.getMarkers().isEmpty();
}
static void filterIsCaseInsensitiveSubstring() {
    List<ItemStack> all = Arrays.asList(new ItemStack(Blocks.PISTON), new ItemStack(Blocks.STICKY_PISTON), new ItemStack(Items.STICK));
    List<ItemStack> r = MaterialFinder.filter(all, "PIST");
    assert r.size() == 2 && r.get(0).getItem() == Item.getItemFromBlock(Blocks.PISTON) : r;
    assert MaterialFinder.filter(all, "").size() == 3;
    assert MaterialFinder.filter(all, "zzz").isEmpty();
}
static void selectionKeyIgnoresNbtAndCount() {
    MaterialFinder f = new MaterialFinder();
    ItemStack named = new ItemStack(Items.STICK, 37); named.setStackDisplayName("x");
    assert f.toggleSelected(named);
    assert f.isSelected(new ItemStack(Items.STICK));
    assert f.toggleSelected(new ItemStack(Items.STICK)) == false && f.hasSelection() == false;
    f.addSelected(ItemStack.EMPTY);
    assert f.hasSelection() == false;
}
```
(Headless display names may be unlocalized keys; "pist" still matches `tile.pistonBase.name`.)
- [ ] Run — Expected: FAIL (compile).
- [ ] Implement; `filter`: lower-case query with `Locale.ROOT`, empty → copy of all, else keep `getDisplayName().toLowerCase(Locale.ROOT).contains(q)`.
- [ ] Run — Expected: "Container item checks passed", BUILD SUCCESSFUL.
- [ ] Commit "Add the material finder manual selection and item filter" (+ Co-Authored-By line).

### Task 2: Search screen, hotkey, world-change clear

**Files:** Create `gui/MaterialFinderSearchScreen.java`; modify `config/Hotkeys.java` (`OPEN_MATERIAL_FINDER_SEARCH = new HotkeyConfig("openMaterialFinderSearch", "")`, in the hotkey list next to `OPEN_MATERIAL_LIST_SCREEN`), `config/HotkeyCallbacks.java` (`setCallback(hotkeyCallbackOpenGui)`), `config/HotkeyCallbackOpenGui.java` (open the screen), `event/ClientWorldChangeHandler.java` (`MaterialFinder.INSTANCE.clearSelection()`), `en_us.lang` (hotkey name/comment, title, buttons, `litematica.message.material_finder.empty_hand`).

**Interfaces:**
```java
public class MaterialFinderSearchScreen extends BaseScreen {
    static List<ItemStack> buildAllItems();   // Item.REGISTRY, getSubItems(CreativeTabs.SEARCH, list), drop empties; cached once
    // BaseTextFieldWidget (focused, change listener -> refilter, Enter -> search); paged grid 12x6 of ItemStackWidget at
    // x+10+col*18, y+46+row*18; click toggles MaterialFinder.INSTANCE.toggleSelected; selected slots highlighted; tooltips.
    // Hand: addSelected(held main-hand item), empty -> warning. Search: MATERIAL_FINDER off (if on) then on, close screen.
    // Clear: clearSelection(); MATERIAL_FINDER off. Layout 240x200, centered, background 0xC0000000, border.
}
```
Use real malilib API (click listener / background on `ItemStackWidget` if present; otherwise screen mouse-click override + custom highlight draw).

- [ ] Failing check:
```java
static void allItemsListContainsSubItems() {
    List<ItemStack> all = fi.dy.masa.litematica.gui.MaterialFinderSearchScreen.buildAllItems();
    assert all.stream().anyMatch(s -> s.getItem() == Item.getItemFromBlock(Blocks.WOOL) && s.getMetadata() == 14) : "red wool";
    assert all.stream().noneMatch(ItemStack::isEmpty);
}
```
(If loading the screen class headless crashes, move `buildAllItems` to `MaterialFinder`.)
- [ ] Run — Expected: FAIL (compile).
- [ ] Implement.
- [ ] Run — Expected: passed, BUILD SUCCESSFUL.
- [ ] Commit "Add the material finder search screen and hotkey".
- [ ] In-game checklist:
  - [ ] Bound `openMaterialFinderSearch` opens the screen.
  - [ ] "pist" leaves Piston and Sticky Piston; paging works on an empty query.
  - [ ] Hover shows tooltip; click toggles highlight; wool colours are separate slots.
  - [ ] Hand with a renamed stack selects the plain item; empty hand warns.
  - [ ] Search closes the screen; containers with pistons (incl. inside shulkers) get "Piston xN".
  - [ ] `materialFinder` hotkey toggles the scan and keeps the selection; Clear removes markers, then the HUD mode works again.
  - [ ] Reopening shows the selection highlighted; world/server change empties it.
