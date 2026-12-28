# Material Collect Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A toggle (`materialAutoCollect`) and a `Collect` button that move the exact missing amount of the open material list, limited to the rendered layers if the list is, from an opened chest or shulker box into the player's inventory.

**Architecture:** `MaterialCollectPlanner` (pure) plans the clicks for one container stack at a time. `MaterialCollector` (singleton, ticked) re-reads the real inventory and need after every stack, so a rejected click corrects itself. It sends clicks through the existing 2-per-tick queue of `ContainerGhostItemRenderer`. `MaterialListPlacement` gets a silent recount that runs **synchronously** (build the task, check its chunks, execute, stop). There is therefore no HUD line, no message, no second scheduled task and nothing to wait for. A normal scheduled count also processes all loaded chunks in one tick, so the cost is the same.

**Tech Stack:** Java 8, MC 1.12.2, LiteLoader, malilib 0.53/0.54; headless checks through `build-env/build.sh checkContainerItems`.

**Spec:** `docs/superpowers/specs/2026-12-27-material-collect-design.md`

## Global Constraints
- Repo root: `/mnt/General/Minecraft/CARPET/Litematica`, branch `material-collect`. Paths below are relative to it; `L/` = `src/main/java/fi/dy/masa/litematica/`, `T/` = `src/test/java/fi/dy/masa/litematica/`.
- Java files CRLF (new ones too), `en_us.lang` and `README.md` LF, 4-space Allman style, `== false` instead of `!`.
- No new dependency, no new mixin class, no option other than `materialAutoCollect`.
- Only `GuiChest` and `GuiShulkerBox`.
- Item identity is always `new ItemType(stack, false, true)`, the key of `MaterialListUtils.updateAvailableCounts`.
- Comments only for the why. Deliberate limits: `// shortcut: <limit>, <when to upgrade>`.
- Commits end with `Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>`. No push, nothing installed in the launcher.

Check command, used in every task:
```
cd /mnt/General/Minecraft/CARPET/Litematica && set -o pipefail && build-env/build.sh checkContainerItems 2>&1 | grep -v 'Invalid cookie header'
```
Pass = `Container item checks passed` and `BUILD SUCCESSFUL`. A failed check prints `FAILED <name>: ...`, then `<n> checks failed`.

## Review Focus
Likely inputs the spec does not mention:
1. **Room for only part of the needed amount**: the rest must return to the container, never stay on the cursor. Check `fullInventoryTakesWhatFits` (Task 1).
2. **Layer changed between building a count and finishing it** (a scheduled count still waiting for chunks): its boxes are clamped to the old layer and counted with the new one, giving an empty list that looks like "nothing missing". It must not be marked as counted (Task 2, `createTask`).
3. **Client chunk loaded, schematic chunk not placed yet** (walking back to the build): schematic blocks read as air and are undercounted. With Hide Available on this would stay wrong until the next layer change (Task 2, `countNow`).
4. **Automatic mode and an empty chest**: waiting without limit for the first item would take back what the player just put in. The wait ends after 10 ticks (Task 3, `waitTicks`).
5. **Contents change or the server rejects a click mid-run** (hoppers, lag, spectator): the run is bounded and stops if something is left on the cursor (Task 3, `step`).

---

### Task 1: Pure click planner

**Files:**
- Create: `L/materials/MaterialCollectPlanner.java`
- Create: `T/materials/MaterialCollectCheck.java`
- Modify: `T/render/ContainerFillCheck.java:19,31-66` (share the simulator)
- Modify: `T/materials/ContainerItemCounterCheck.java:68` (register)

**Interfaces:**
- Consumes: `ItemType(ItemStack, boolean copy, boolean checkNbt)`; `ContainerFillCheck.Sim`; `ContainerItemCounterCheck.container(ItemStack...)`.
- Produces, all in `public class MaterialCollectPlanner`:
  - `public static final int SHIFT_CLICK = 2;`
  - `public static List<int[]> planNext(Map<ItemType, Long> need, Map<Integer, ItemStack> container, Map<Integer, ItemStack> player)`: `{slotNumber, button}` clicks for **one** container stack, button 0, 1 or `SHIFT_CLICK`; empty when nothing can be taken. Slots are used in map order; `need` values <= 0 are ignored.
  - `public static Map<ItemType, Long> leftIn(Map<ItemType, Long> need, Collection<ItemStack> container)`: entries of `need` > 0 whose item is in the container.

- [ ] **Share the simulator.** In `ContainerFillCheck` make `CONTAINER_SIZE`, `Sim`, its constructor, `slots`, `cursor` and `click` public. At the top of `Sim.click` handle `button == MaterialCollectPlanner.SHIFT_CLICK` like `Container#mergeItemStack` with `reverseDirection`: over the player slots from last to first, fill partial stacks of the same item, then empty slots; set the source to `ItemStack.EMPTY` when used up; return.
- [ ] **Write the failing checks** in `MaterialCollectCheck` (`Check`/`Runner`/`run` like `ContainerDiscountCheck`). Register after line 68: `failed += MaterialCollectCheck.run((name, check) -> run(name, check::run));`

Helpers:
  - `type(stack)` = `new ItemType(stack, false, true)`.
  - `counts(ItemStack...)` = `Map<ItemType, Long>` summed by type, empty stacks skipped.
  - `collect(missing, slots...)` runs `planNext` against a `Sim` (slots 0..2 container, the rest player) until it returns no clicks. Before each call, need = `missing` minus what the player slots hold. It asserts an empty cursor after each call and throws `AssertionError` after 20 calls.

`E` = `ItemStack.EMPTY`, `stone(n)` = `new ItemStack(Blocks.STONE, n)`:

| Check | Setup | Assert |
|---|---|---|
| `takesTheExactAmount` | missing stone 10; `stone(64),E,E` / `E,E` | slot 0 = 54, slot 3 = 10, slot 4 empty |
| `wholeStackIsOneShiftClick` | need stone 64; container `{0: stone(64)}`, player `{3: E}` | one click, `{0, SHIFT_CLICK}` |
| `splitMovesTheSmallerPart` | same, need 1..63 | always <= 34 clicks; need 63 gives exactly 3 |
| `needSpreadsOverStacks` | missing 100; `stone(30),stone(40),stone(50)` / `E,E` | slots 0 and 1 empty, slot 2 = 20, player total 100 |
| `partialPlayerStacksAreFilledFirst` | missing 75; `stone(64),E,E` / `stone(60),E`; again with missing 110 | slot 0 = 49, 3 = 64, 4 = 11; second: slot 0 = 14, 3 = 64, 4 = 46 |
| `fullInventoryTakesWhatFits` | missing 74; `stone(64),E,E` / `stone(60),dirt(64)` | slot 0 = 60, 3 = 64, dirt untouched; `leftIn(counts(stone(10)), container)` equals `counts(stone(10))` |
| `filledShulkerBoxStays` | missing 2 purple boxes; a box with `BlockEntityTag`, an empty box, `E` / `E,E` | slot 0 still has its tag, slot 1 empty, player has 1 box, `leftIn` with need 1 is empty |
| `renamedItemStays` | missing stone 64; renamed `stone(64)`, `stone(5)`, `E` / `E,E` | slot 0 = 64 and still named, player total 5 |
| `severalTypesInOneRun` | missing stone 10, stick 5, glass 64; `stone(64)`, 5 sticks, 64 glass / four `E` | `counts(player stacks)` equals `missing` |
| `smallStackSizesAreRespected` | missing 20 `Items.SIGN` (stacks to 16); `16,16,E` / `E,E` | slot 0 empty, slot 1 = 12, no player stack above 16 |

- [ ] **Run the check command.** Expected: FAIL, compile error `cannot find symbol ... MaterialCollectPlanner`.
- [ ] **Implement.** A private helper returns the targets for a stack as `{slot, amount}`: first pass over player stacks of the same type with room, second pass over empty slots, `amount = min(left, stack.getMaxStackSize() - count)`, until `min(need, stack count)` is covered. `take` = sum of the amounts; skip the stack when it is 0. Then:
```java
if (take == count)
{
    clicks.add(new int[] { slot, SHIFT_CLICK });
    return clicks;
}

int back = count - take;
clicks.add(new int[] { slot, 0 });

// Only the smaller part goes one by one
// shortcut: up to 34 clicks for a split, pick up halves first if that is too slow
if (back <= take)
{
    for (int i = 0; i < back; ++i) { clicks.add(new int[] { slot, 1 }); }
    for (int[] target : targets) { clicks.add(new int[] { target[0], 0 }); }
}
else
{
    for (int[] target : targets)
    {
        for (int i = 0; i < target[1]; ++i) { clicks.add(new int[] { target[0], 1 }); }
    }

    clicks.add(new int[] { slot, 0 });
}
```
  Filled boxes and renamed items need no special case: their `ItemType` differs from the plain one in `need`.
- [ ] **Run the check command.** Expected: pass.
- [ ] **Commit** `Add the material collect click planner`.

### Task 2: Silent recount for the rendered layers

**Files:**
- Modify: `L/scheduler/tasks/TaskCountBlocksPlacement.java:46-50` (add `countNow`)
- Modify: `L/materials/MaterialListPlacement.java:12,50-56`
- Create: `L/materials/MaterialCollector.java` (count timing only)
- Modify: `L/scheduler/ClientTickHandler.java:25`
- Test: `T/materials/MaterialCollectCheck.java`

**Interfaces:**
- Consumes: `TaskProcessChunkBase.requiredChunks/execute()/stop()`, `TaskCountBlocksBase.canProcessChunk(ChunkPos)`, `TaskBase.setCompletionListener(TaskCompletionListener)`, `SchematicPlacementManager.hasPendingRebuildFor(ChunkPos)`, `DataManager.getRenderLayerRange()`.
- Produces:
  - `public boolean TaskCountBlocksPlacement.countNow()`
  - `public boolean MaterialListPlacement.recount()`, `public boolean isCountedForCurrentLayers()`, `public List<Object> getLayers()`
  - `public class MaterialCollector`: `public static final MaterialCollector INSTANCE`, package-private constructor, `public void onTick(Minecraft mc)`, `boolean isCountDue(List<Object> layers, boolean counted, boolean hideAvailable)`, `static boolean mayCollect(boolean counted, boolean hideAvailable, BooleanSupplier recount)`

- [ ] **Write the failing checks** (helper `ticksUntilDue` calls `isCountDue` up to 1000 times, returns the number of the first call that gave true, or -1):
```java
static void changedLayersAreCountedOnceSettled()
{
    MaterialCollector c = new MaterialCollector();
    List<Object> layer5 = Arrays.asList("y", 5);
    List<Object> layer6 = Arrays.asList("y", 6);
    assert ticksUntilDue(c, layer5, false, true) == 10;

    for (int i = 0; i < 5; ++i)
    {
        assert c.isCountDue(layer6, false, true) == false;
    }

    assert ticksUntilDue(c, layer5, false, true) == 10 : "another change restarts the delay";
    assert ticksUntilDue(c, layer5, false, true) == 20 : "unloaded chunks are tried again every second";
}

static void currentCountsRepeatOnlyPerLayer()
{
    List<Object> layer5 = Arrays.asList("y", 5);
    MaterialCollector c = new MaterialCollector();
    assert ticksUntilDue(c, layer5, true, false) == 10;
    assert ticksUntilDue(c, layer5, true, false) == 200;
    assert ticksUntilDue(new MaterialCollector(), layer5, true, true) == -1 : "Hide Available";
    assert ticksUntilDue(new MaterialCollector(), Collections.emptyList(), true, false) == -1 : "Range: All";
}

static void uncountedLayersBlockCollecting()
{
    int[] calls = { 0 };
    BooleanSupplier unloaded = () -> { ++calls[0]; return false; };
    assert MaterialCollector.mayCollect(true, false, unloaded) && calls[0] == 1 : "the last count is used far from the build";
    assert MaterialCollector.mayCollect(false, false, unloaded) == false;
    assert MaterialCollector.mayCollect(false, true, unloaded) == false && calls[0] == 3;
    assert MaterialCollector.mayCollect(true, true, unloaded) && calls[0] == 3 : "Hide Available must not count again";
    assert MaterialCollector.mayCollect(false, true, () -> true);
    assert new MaterialListPlacement(ContainerItemCounterCheck.placement(), false).isCountedForCurrentLayers() == false;
}
```
- [ ] **Run the check command.** Expected: FAIL, compile error `cannot find symbol ... MaterialCollector`.
- [ ] **Implement `countNow()`:** ready = `canExecute()` and, for every `requiredChunks` entry, `canProcessChunk(pos)` and not `DataManager.getSchematicPlacementManager().hasPendingRebuildFor(pos)` (why-comment: the schematic blocks would still read as air). If ready, `execute()`. Always `stop()`, which also removes the HUD renderer the constructor added; an unfinished task leaves the list unchanged. Return `this.finished`. On the client thread `stop()` finishes immediately in single player too, because `Minecraft.addScheduledTask` runs inline there.
- [ ] **Implement in `MaterialListPlacement`:**
  - `getLayers()`: `Collections.emptyList()` when the type is `BlockInfoListType.ALL` or the range's mode is `LayerMode.ALL` (both count the whole placement); otherwise `Arrays.asList(range.getLayerMode(), range.getAxis(), range.getMinLayerBoundary(), range.getMaxLayerBoundary())`.
  - `private TaskCountBlocksPlacement createTask()`: takes `layers = getLayers()`, creates the task, sets the completion listener to `() -> this.countedLayers = layers.equals(this.getLayers()) ? layers : null` (why-comment: the boxes were clamped to the old layers).
  - `reCreateMaterialList()` schedules `createTask()` and keeps its message, so Refresh and `M, L` counts are tracked too. `recount()` = `return this.createTask().countNow();`. `isCountedForCurrentLayers()` = `getLayers().equals(countedLayers)`, with `countedLayers` null at first.
- [ ] **Implement in `MaterialCollector`:**
```java
boolean isCountDue(List<Object> layers, boolean counted, boolean hideAvailable)
{
    if (layers.equals(this.lastLayers) == false)
    {
        this.lastLayers = layers;
        this.countDelay = 10;
    }

    if (--this.countDelay > 0)
    {
        return false;
    }

    this.countDelay = counted ? 200 : 20;
    // Hide Available drops gathered items from the list, a new count would bring them back
    return counted == false || (hideAvailable == false && layers.isEmpty() == false);
}
```
  - `mayCollect`: `counted && hideAvailable` returns true without counting; otherwise `recount.getAsBoolean() || counted`.
  - `onTick`: return if `mc.player == null`. If `mc.currentScreen == null` and `DataManager.getMaterialList()` is a `MaterialListPlacement`, then when `isCountDue(...)` and `list.recount()`, set `countDelay = 200`. Mark it `// shortcut: counts in one tick, spread it over ticks if All Below on a huge schematic stutters`.
  - Other list types have no layers and are never recounted.
  - `ClientTickHandler`: `MaterialCollector.INSTANCE.onTick(mc);` after line 25.
- [ ] **Run** the check command, then `build-env/build.sh build`. Expected: pass, `BUILD SUCCESSFUL`.
- [ ] **Commit** `Count the material list again silently when the rendered layers change`.

### Task 3: Automatic mode, Collect button and config

**Files:**
- Modify: `L/materials/MaterialCollector.java`, `L/materials/MaterialCollectPlanner.java`
- Modify: `L/render/ContainerGhostItemRenderer.java:44-51` (fields), `194-209` (`onMouseClicked`), `223-265` (`startFill`), `268-286` (`onClientTick`)
- Modify: `L/mixin/MixinGuiContainer.java:24`
- Modify: `L/config/Configs.java:37` (field), `:91` (`OPTIONS`), `:115` (`HOTKEYS`)
- Modify: `L/event/ClientWorldChangeHandler.java:39`
- Modify: `src/main/resources/assets/litematica/lang/en_us.lang` (append at the end)
- Test: `T/materials/MaterialCollectCheck.java`

**Interfaces:**
- Consumes: Tasks 1 and 2; `MaterialListHudRenderer.refreshList(long)` (protected, same package); `MaterialListBase.getMissingMaterials(boolean)`, `getMultipliedMissingCount(MaterialListEntry)`; `MessageDispatcher.generic()/warning().translate(key, args)`.
- Produces:
  - `public static Map<ItemType, Long> MaterialCollectPlanner.difference(Map<ItemType, Long> before, Map<ItemType, Long> after)`: only values > 0, a missing key counts as 0
  - `public static String MaterialCollectPlanner.summary(Map<ItemType, Long> counts)`
  - `public static boolean MaterialCollector.isSupported(GuiScreen gui)`, `public void start(boolean automatic)`, `public boolean isCollecting()`
  - `public static void ContainerGhostItemRenderer.renderCollectButton(GuiContainer gui)`, `queueClicks(GuiContainer gui, List<int[]> clicks)`, `public static boolean isClicking()`
  - `Configs.Generic.MATERIAL_AUTO_COLLECT = new HotkeyedBooleanConfig("materialAutoCollect", false, "")`

- [ ] **Write the failing checks** (`name(stack)` = `stack.getDisplayName()`):
```java
static void summaryNamesThreeItems()
{
    ItemStack stone = new ItemStack(Blocks.STONE, 64);
    ItemStack glass = new ItemStack(Blocks.GLASS, 12);
    assert MaterialCollectPlanner.summary(counts(glass, stone)).equals("64 " + name(stone) + ", 12 " + name(glass));

    String s = MaterialCollectPlanner.summary(counts(stone, glass, new ItemStack(Items.STICK, 5), new ItemStack(Blocks.DIRT, 3), new ItemStack(Items.SIGN, 1)));
    assert s.endsWith("5 " + name(new ItemStack(Items.STICK)) + " " + StringUtils.translate("litematica.label.material_finder.more", 2)) : s;
}

static void differenceIsWhatWasCollected()
{
    Map<ItemType, Long> before = counts(new ItemStack(Blocks.STONE, 64), new ItemStack(Blocks.GLASS, 12), new ItemStack(Items.STICK, 5));
    Map<ItemType, Long> after = counts(new ItemStack(Blocks.GLASS, 12), new ItemStack(Items.STICK, 2));
    assert MaterialCollectPlanner.difference(before, after).equals(counts(new ItemStack(Blocks.STONE, 64), new ItemStack(Items.STICK, 3)));
}
```
- [ ] **Run the check command.** Expected: FAIL, compile error `cannot find symbol ... summary`.
- [ ] **Implement the two helpers.** `summary`: highest count first, `"<count> <name>"` joined with `", "`, at most three, then a space and the existing `litematica.label.material_finder.more`.
- [ ] **Implement `MaterialCollector`:**
  - Fields: `GuiContainer gui`, `MaterialListBase active` (null = not collecting), `boolean automatic`, `int waitTicks`, `int stacksLeft`, `Map<ItemType, Long> startNeed`.
  - `onTick`, after the count: `current` = the screen if `isSupported`, else null. If it is not `this.gui`: store it, `active = null`, `waitTicks` = 10 if it is non-null and the toggle is on, else 0. With `active` set, call `step`. Otherwise, while `waitTicks > 0`, decrement it and call `start(true)` once a non-player slot has an item. Why-comment: the server sends the contents right after the open packet, so an item that appears later was put there by the player.
  - `start(automatic)`: sets `waitTicks = 0`. Returns if `gui == null`, already collecting, `mc.player.isSpectator()`, `isClicking()`, or an item is on the cursor. No list: warning `no_list` with `Hotkeys.OPEN_MATERIAL_LIST_SCREEN.getKeyBind().getKeysDisplayString()`. For a `MaterialListPlacement`, if `mayCollect(list.isCountedForCurrentLayers(), list.getHideAvailable(), list::recount)` is false: warning `not_counted`. Otherwise set `startNeed = readNeed(list)`, `stacksLeft = 2 * container slots`, `active = list`.
  - `readNeed(list)`: `list.getHudRenderer().refreshList(-1L)` (updates the available counts, filters, prunes and keeps the HUD sorted), then for each entry of `getMissingMaterials(false)` put `new ItemType(e.getStack(), false, true)` -> `getMultipliedMissingCount(e) - e.getAvailableCount()`.
  - `step`: return while `isClicking()`. Read need, container slots and player slots (`slot.inventory instanceof InventoryPlayer`) into maps by `slotNumber`. `canClick` = empty cursor and `stacksLeft-- > 0`. If `canClick` and `planNext` returns clicks, `queueClicks` and return. Otherwise `active = null` and send one message: `inventory_full` (warning) with `summary(leftIn(need, container))` if `canClick` and that is not empty; else `collected` with `summary(difference(startNeed, need))` if not empty; else `nothing`, only when not automatic.
- [ ] **Implement in `ContainerGhostItemRenderer`:**
  - `queueClicks` sets `fillWindowId` and adds to `clickQueue`; `startFill` uses it for its last two lines, and its guard also returns while `MaterialCollector.INSTANCE.isCollecting()`.
  - `onClientTick`: button `SHIFT_CLICK` is sent as `windowClick(id, slot, 0, ClickType.QUICK_MOVE, player)`, the others stay `PICKUP`.
  - `renderCollectButton`: visible when `isSupported(gui)` and `DataManager.getMaterialList() != null`. Same look as `Fill`; right edge at `fillX - 2` if `buttonVisible`, else at the GUI's right edge; sets `buttonY` itself, because `render` returns early without a schematic container; resets the GL colour.
  - `onMouseClicked`: a click on it calls `MaterialCollector.INSTANCE.start(false)` and returns true.
  - `MixinGuiContainer.hilightSlots`: call `renderCollectButton` after `render`.
- [ ] **Config, world change and lang:** add the option to `OPTIONS` (before `MATERIAL_LIST_IGNORE_BLOCK_STATE`) and `HOTKEYS` (after `EASY_PLACE_MODE`). `ClientWorldChangeHandler`: `Configs.Generic.MATERIAL_AUTO_COLLECT.setBooleanValue(false);`. Lang:
```
litematica.config.name.materialautocollect=Material Auto Collect
litematica.config.comment.materialautocollect=Moves the items the open §fMaterial List§r still misses from every chest or shulker box you open into your inventory.\nWith §fRange: Render Layers§r only the rendered layers count. It is turned off on every world change.
litematica.message.material_collect.collected=Collected: %s
litematica.message.material_collect.inventory_full=Inventory full, still missing: %s
litematica.message.material_collect.nothing=Nothing in this container is missing
litematica.message.material_collect.no_list=Material Auto Collect: open the material list first (%s)
litematica.message.material_collect.not_counted=These layers are not counted yet, go near the build first
```
- [ ] **Run** the check command, then `build-env/build.sh build`. Expected: pass, `BUILD SUCCESSFUL`.
- [ ] **Commit** `Add the material auto collect toggle and Collect button`.

### Task 4: README and in-game check

**Files:**
- Modify: `README.md:46` (after the Material Finder search entry)

**Interfaces:** Consumes the finished feature; produces no code.

- [ ] **Add the entry:**
```
* **Material Collect:** hotkey/config `materialAutoCollect` (Generic, unbound by default). While on, every
  chest or shulker box you open gives you exactly what the open material list still misses, minus what you
  carry; the **Collect** button above the container does the same once. With *Range: Render Layers* only the
  rendered layers count. Renamed items and filled shulker boxes are left alone. The list counts again by
  itself while its chunks are loaded; far from the build the last count is used, and after a layer change you
  have to go near the build once. Works on any server. It is turned off on every world change.
```
- [ ] **Run** `CLEAN=1 build-env/build.sh checkContainerItems build`. Expected: pass, and `build/libs/litematica-liteloader-1.12.2-0.31.4.litemod` exists. Do not install it.
- [ ] **Commit** `Document the material collect tools in the README`.
- [ ] **In-game checklist for the user** (single player and the Carpet Aquarium server):
  - [ ] Messages are visible while the container is open.
  - [ ] Button: right edge in a normal chest, left of `Fill` in a schematic container, absent without a list and in hoppers and dispensers.
  - [ ] Exact amounts from a single, double, trapped and ender chest, a chest minecart and a placed shulker box.
  - [ ] Items inside a shulker box in the inventory are subtracted.
  - [ ] Near the build: change the layer, wait 1 s, open a chest: only the new layer's items. No "Missing chunks" line or "Scheduled task added" message appears.
  - [ ] Far away: the last count is used. Change the layer there: nothing taken, `not_counted` message.
  - [ ] Hide Available on: a fully gathered item put into a staging chest is not asked for again until the layer changes.
  - [ ] Nearly full inventory: takes what fits, then the `Inventory full` message; nothing on the cursor.
  - [ ] Automatic mode, empty chest: items put in after a second stay there.
  - [ ] Close the chest during a split: no error (what is on the cursor drops, as in vanilla).
  - [ ] The toggle is off after a dimension change and after relogging.
  - [ ] All Below on a large schematic: watch for a stutter every 10 s.
