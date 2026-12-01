# Container Material List Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a separate button and material list for items stored in schematic containers, marking each item as renamed or normal.

**Architecture:** A GUI-independent counter reads block entity NBT. One `MaterialListBase` subclass serves schematics and placements, reusing the existing screen, HUD, sorting and export. Its state and NBT-sensitive entry keys are separate from the block list.

**Tech Stack:** Java 8, Minecraft 1.12.2 (MCP stable_39), LiteLoader, malilib 0.53.0, ForgeGradle.

**Spec:** No separate document. The user's request is quoted here:

> "añade una opcion para que guarde nbt de contenedores en la material list, que sea un boton independiente y demás, y que tenga su material list independiente"
>
> "y que diga si renombrados o normal"

## Decisions (2 and 3 chosen by the user; the rest are defaults)

1. "Guarde" means reading the NBT into the list, with the existing Export to File. The list does not persist between sessions, and raw NBT is not exported.
2. A filled shulker inside a container counts as one box (without its contents, keeping its name) plus its contents. Player inventory uses the same rule.
3. Block containers, jukeboxes and container minecarts (chest, hopper; including as passengers) count. Other entities do not. The minecart itself is not an entry.
4. Placed container blocks are not entries. Their `CustomName` does not rename their contents.
5. Buttons go in Placement Settings and the schematic browser. There is no hotkey. Each click creates a new list, as with the normal placement button.
6. Missing means required total. `Available` checks only the player inventory. Placed containers, layers and slot highlights are not supported.

## Global Constraints

- Work on a branch, not `main`. Add no dependency. Run Gradle only through `build-env/build.sh`.
- Do not use `CLEAN=1` or Gradle `clean`: `build/` may contain files to keep.
- Normal-list keys, counts, names, hotkeys, highlights and placement JSON must not change.
- Key: `new ItemType(stack, false, true)`. In malilib 0.53.0 it compares item, metadata/damage and full NBT, but not count. Keep `RepairCost`, lore, enchantments and potions.
- Renamed means `stack.hasDisplayName()`. Do not compare visible text.
- Never mutate schematic NBT or player stacks. Use `long` for counts.
- Do not use `InventoryUtils.getInventoryItemCounts` for the new list: its box keys keep their contents.
- End each commit message with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
- `B` below means `src/main/java/fi/dy/masa/litematica`; `LANG` means `src/main/resources/assets/litematica/lang/en_us.lang`.

## Review Focus

1. Variants that differ only in NBT: separate rows; Ignore affects only one (`entryIdentityKeepsVariants`, Task 2).
2. Nested or stacked boxes: multiply contents once, with the same rules for available items (`nestedBoxesMultiply`, `inventoryUsesSameKeys`, Task 1).
3. Counting leaves source NBT unchanged (`inputTagIsUnchanged`, Task 1).
4. Stale or out-of-bounds block entities and unselected regions: skip without crashing (`schematicBoundsAndRegions`, Task 1).
5. Opening a container list first or using both HUDs: M+L stays on the block list, and each HUD toggles alone (manual checks, Task 3).

---

### Task 1: Container item counter

**Files:**
- Create: `B/materials/ContainerItemCounter.java`
- Create: `src/test/java/fi/dy/masa/litematica/materials/ContainerItemCounterCheck.java`
- Modify: `build-env/init-0.31.x.gradle`, `build-env/README.md`

**Interfaces:**
- Consumes: `ISchematic.getSchematicRegion(String)`, `ISchematicRegion.getBlockEntityMap()`, `ItemWrap.fromTag(NBTTagCompound)`, `NbtWrap`.
- Produces:
```java
public static Object2LongOpenHashMap<ItemType> countSchematic(ISchematic schematic, Collection<String> regions)
public static Object2LongOpenHashMap<ItemType> countInventory(IInventory inventory)
static void addEntity(NBTTagCompound tag, Object2LongOpenHashMap<ItemType> counts)
static void addBlockEntity(NBTTagCompound tag, Object2LongOpenHashMap<ItemType> counts)
static void addStack(ItemStack stack, long multiplier, Object2LongOpenHashMap<ItemType> counts)
```

- [ ] **Step 1: Run the baseline.** Run `build-env/build.sh compileJava`. Expected: `BUILD SUCCESSFUL`. Otherwise stop and report it.
- [ ] **Step 2: Add the check task.** In `afterEvaluate`, add the `JavaExec` task `checkContainerItems`: depend on `testClasses`, use `sourceSets.test.runtimeClasspath`, run `fi.dy.masa.litematica.materials.ContainerItemCounterCheck`, and pass `-ea`. Document `build-env/build.sh checkContainerItems` in the README.
- [ ] **Step 3: Write the failing check.** There is no JUnit. Use `main`: fail if assertions are off, call `Bootstrap.register()`, run these methods, then print `Container item checks passed`. Look up totals with `new ItemType(expected, false, true)`.

| Method | Input -> assertions |
|---|---|
| `renamedAndNormalStaySeparate` | 3 normal sticks, 2 named "Filler" -> size 2, totals 3 and 2; another name adds a key; different `RepairCost` values give different keys |
| `nbtVariantsStaySeparate` | Mending/Unbreaking books, two potion types, swords with two damage values -> 2 keys per pair; `hasDisplayName()` is false for all |
| `sameVariantMerges` | Equal stacks of 2 and 5 -> size 1, total 7 |
| `nestedBoxesMultiply` | Stack of 2 boxes, each holding 1 named box with 3 diamonds -> 2 outer boxes, 2 named boxes, 6 diamonds; no box key has `BlockEntityTag` |
| `bannerTagIsKept` | Banner with `BlockEntityTag.Patterns` -> key still has it |
| `invalidAndLootOnlyAreSkipped` | Empty compound, unknown id, count 0, only `LootTable` -> empty map; valid `Items` plus `LootTable` -> counted; `RecordItem` disc -> total 1 |
| `minecartsAreCounted` | `minecraft:chest_minecart`/`minecraft:hopper_minecart` with `Items`, also as a passenger -> counted; another entity with `Items` -> not counted |
| `inputTagIsUnchanged` | Nested box NBT -> `before.equals(tag)`, where `before` is a copy made before counting |
| `inventoryUsesSameKeys` | Same filled box in `InventoryBasic` and block entity NBT -> equal maps |
| `schematicBoundsAndRegions` | Minimal interface test doubles with two regions, one selected -> only its valid chest counts; its out-of-bounds tag, its tag on stone and the other region's chest do not. A negative region size with positive container coordinates -> chest counts |

- [ ] **Step 4: Confirm it fails.** Run `build-env/build.sh checkContainerItems`. Expected: `compileTestJava` fails because `ContainerItemCounter` does not exist.
- [ ] **Step 5: Implement the counter.**
  - `countSchematic`: skip null regions and containers. Check each position against the container size **before** `getBlockState`, which can otherwise read the wrong index. Skip positions whose block fails `hasTileEntity()`. Include overlapping regions in the sum.
  - `addEntity`: read `Items` only for chest and hopper minecart ids, then recurse into `Passengers`. `countSchematic` calls it for each entity in the selected regions.
  - `addBlockEntity`: read compound list `Items` and compound `RecordItem`, parsing a copy of each item tag. Ignore `LootTable`.
  - `addStack`:
    1. Return if the stack is empty. Set `amount = multiplier * count`, then copy the stack and set the copy's count to 1.
    2. If the item is an `ItemShulkerBox`, or its `BlockEntityTag` has `Items`, save the nested list and remove the whole `BlockEntityTag` from the copy. If the root tag is now empty, set it to null. Leave other `BlockEntityTag`s alone.
    3. Add `amount` to the copy's key. Parse a copy of each nested tag and recurse with `amount`.
- [ ] **Step 6: Confirm it passes.** Run `build-env/build.sh checkContainerItems`. Expected: `Container item checks passed`, then `BUILD SUCCESSFUL`. If Minecraft cannot start standalone, report that; compiling is not a substitute.
- [ ] **Step 7: Commit** the four files: `Add NBT-aware counting of items inside schematic containers`.

### Task 2: List, entry identity and labels

**Files:**
- Create: `B/materials/MaterialListContainers.java`
- Modify: `B/materials/{MaterialListEntry,MaterialListBase,MaterialListHudRenderer,MaterialListSorter}.java`
- Modify: `B/gui/MaterialListScreen.java`, `B/gui/widget/list/entry/MaterialListEntryWidget.java`, `B/gui/widget/MaterialListEntryHoverInfoWidget.java`, `LANG`
- Test: `ContainerItemCounterCheck.java`

**Interfaces:**
- Consumes: `countSchematic` and `countInventory` from Task 1; `SchematicPlacement.getEnabledRelativeSubRegionPlacements()`.
- Produces:
```java
// MaterialListEntry: keep the existing constructor unchanged
public MaterialListEntry(ItemStack stack, long countTotal, long countAvailable, String displayName)
public String getDisplayName()
// MaterialListBase
public void updateAvailableCounts(EntityPlayer player)
public String getHudTitle()
// MaterialListContainers extends MaterialListBase
public MaterialListContainers(ISchematic schematic, Collection<String> regions)
public MaterialListContainers(SchematicPlacement placement)
public static String getItemDisplayName(ItemStack stack)
// MaterialListEntryHoverInfoWidget
public MaterialListEntryHoverInfoWidget(ItemStack stack, String displayName, long totalCount, long missingCount)
```

- [ ] **Step 1: Write the failing checks.**
  - `entryIdentityKeepsVariants`: with the new constructor, normal and renamed entries differ, and entries with equal NBT are equal. A `HashSet` holding the renamed entry does not contain the normal one.
  - `normalEntryKeyIsUnchanged`: with the old constructor, entries for the same item under different names are equal.
- [ ] **Step 2: Confirm they fail.** Run `build-env/build.sh checkContainerItems`. Expected: compilation fails because the new constructor does not exist.
- [ ] **Step 3: Update entries and every use of their names.**
  - The new constructor uses the NBT-sensitive key, `missing = total` and `mismatched = 0`. Old entries return `getStack().getDisplayName()`.
  - Use `entry.getDisplayName()` in the row, hover widget, column width, item column comparator, search, HUD, `MaterialListSorter` and export.
  - Show names in the row and hover widget with `StyledTextLine.raw`, so malilib does not parse custom names as markup.
- [ ] **Step 4: Implement the list.**
  - The schematic constructor copies `regions`. The placement constructor keeps a supplier that reads the enabled subregions again on each Refresh.
  - After setting their fields, both constructors call `reCreateMaterialList()`. It counts synchronously, creates entries, fills the available counts and calls `setMaterialListEntries(list)`, which Refresh needs to update the screen.
  - The base `updateAvailableCounts` calls the existing utility. The override calls `countInventory(player.inventory)` once, then looks up each entry's `getItemType()`. The screen and HUD use this method.
  - `isForPlacement()` is true only for placement lists; `supportsRenderLayers()` is false. The base `getHudTitle()` uses the current key. Override it and the name/title methods.
  - Labels use `hasDisplayName()` and take the original name from `stack.getItem().getItemStackDisplayName(stack)`. If `EnchantmentHelper.getEnchantments` is not empty, append ` {Name I, Name II}`, using `getTranslatedName(level)`. Labels are never keys.
- [ ] **Step 5: Add these texts to `LANG`.**
```properties
litematica.label.container_material_list.normal=[Normal] %s
litematica.label.container_material_list.renamed=[Renamed] %s (%s)
litematica.title.hud.container_material_list=§lContainer Items
litematica.title.screen.container_material_list=Container Items for §e%s
```
  `renamed` takes the custom name, then the original name. Other NBT differences still make separate rows, but their text may be the same.
- [ ] **Step 6: Confirm it passes.** Run `build-env/build.sh checkContainerItems compileJava`. Expected: `Container item checks passed` and `BUILD SUCCESSFUL`.
- [ ] **Step 7: Commit** this task's files: `Add a container material list with renamed item labels`.

### Task 3: Buttons and independent state

**Files:**
- Modify: `B/data/DataManager.java`, `B/schematic/placement/SchematicPlacementManager.java` (selection change)
- Modify: `B/gui/{MaterialListScreen,SchematicPlacementSettingsScreen,SchematicBrowserScreen}.java`
- Modify: `B/materials/MaterialListUtils.java`, `LANG`

**Interfaces:**
- Consumes: both `MaterialListContainers` constructors from Task 2.
- Produces:
```java
// DataManager: separate from the existing materialList field
public static void setContainerMaterialList(@Nullable MaterialListContainers materialList)
// MaterialListUtils
public static void openContainerMaterialListScreenFor(ISchematic schematic)
public static void createContainerMaterialListOfRegions(ISchematic schematic, Collection<String> regions)
// SchematicPlacementSettingsScreen
protected void openContainerMaterialList()
// SchematicBrowserScreen
protected void createContainerMaterialList()
```

- [ ] **Step 1: Separate the state.**
  - Both `DataManager` setters use one private HUD cleanup helper when their own list changes.
  - Clear both lists on logout and when the selected placement changes. On dimension change, check each list's own `isForPlacement()` separately.
  - `MaterialListScreen` must not assign a `MaterialListContainers` to `DataManager.materialList`, even when that field is null.
  - In `toggleHud`, remove only this list's renderer with `removeInfoHudRenderer(renderer, true)`, not every renderer of its class.
- [ ] **Step 2: Adapt the screen.** For container lists only, disable the Range button (`scopeButton.setEnabled(false)`) and use the export prefix `container_material_list`. Export keeps its current formats, filters and columns; the Item column shows the status.
- [ ] **Step 3: Add the buttons.**
  - Each action creates a list, passes it to `setContainerMaterialList`, then opens `MaterialListScreen`.
  - In the browser, Shift opens region selection. Share it with the normal list through a private helper that takes a `Consumer<Collection<String>>`. A normal click uses all regions.
  - Put each button beside Material List. In Placement Settings, move Verifier after it. If the bottom-row buttons overlap at 320 scaled pixels, move the new button up a row and reserve that row below the list in `super(...)`. Keep the browser checkbox clear of it.
  - Both buttons get the general hover text. Only the browser button also gets the Shift text.
```properties
litematica.button.misc.container_material_list=Container Items
litematica.hover.button.container_material_list=Lists the items stored inside containers in the schematic.\nRenamed and normal items are listed separately.\nChest and hopper minecarts are included.\nMissing is the required total; placed containers are not checked.
litematica.hover.button.container_material_list.browser=Hold shift to select which sub-regions are used. By default all regions are included.
```
- [ ] **Step 4: Build and inspect.**
```bash
build-env/build.sh checkContainerItems build
unzip -l build/libs/litematica-liteloader-1.12.2-0.31.4.litemod | grep -E 'MaterialListContainers|ContainerItemCounter|refmap'
git diff --check
git status --short
```
  Expected: `Container item checks passed` and `BUILD SUCCESSFUL`. The litemod has both new main classes and the refmap, but not `ContainerItemCounterCheck`. `git diff --check` prints nothing, and `git status` shows only this task's files.
- [ ] **Step 5: Check in game.** Record each result. If the game is unavailable, list these checks as not run.
  1. Chest with 3 normal sticks, 2 named "Filler", two enchanted books, two potion types, and a named shulker with 3 diamonds -> separate rows, including `[Normal] Stick` 3, `[Renamed] Filler (Stick)` 2, box 1 and diamonds 3. Names with `§` or `<...>` do not break the screen.
  2. Carry matching items, some in a shulker -> Available uses the same rules. Ignore hides only the chosen variant; Clear Ignored restores it. Multiplier, hide available, search by either name, sorting, and TXT and CSV export work.
  3. Disable a subregion, then Refresh -> its items disappear without reopening the screen. Rotation and mirroring do not change totals. Shift selection in the browser counts only the chosen regions.
  4. Open the container list before any normal list, then press M+L -> the container list does not open. Repeat after opening a normal list -> M+L opens the normal list. Its counts and slot highlights are unchanged.
  5. Enable both HUDs, including with bottom alignment -> no overlap. Turn each off first in turn -> the other stays. Changing placement, dimension or world leaves no stale HUD; a browser list survives a dimension change but not logout.
  6. Litematic, Schematica, Sponge and vanilla schematics with the same preserved NBT -> equal totals. Empty, loot-only, and invalid-id cases -> no crash and no extra items; a chest minecart's items are counted.
  7. Both screens at 320 scaled pixels and at normal size -> no overlapping buttons. A saved and reloaded placement has no new JSON key. A large schematic does not visibly freeze the game; if it does, report it before release.
- [ ] **Step 6: Commit** this task's files: `Add independent container item list buttons`.

## Known limits

- Schematics saved without container NBT cannot list its contents. Ungenerated loot and old numeric item ids are not counted, so totals can be too low.
- Counting is synchronous. Scroll position is shared with the normal list.
