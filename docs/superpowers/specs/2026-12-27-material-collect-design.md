# Material collect: take the missing materials out of opened containers — design

Status: approved by the user on 2026-12-27. **[user]** = decided by the user, **[proposal]** = the author's call.

## Intent
**[user]** While building layer by layer, the player opens chests and placed shulker boxes themselves and
wants the materials still missing for the rendered layers to move to their inventory, instead of comparing
the list with every chest by hand. For the 1.12.2 fork only.

## Goals
- **[user]** Automatic mode: a hotkeyed toggle. While on, every opened container gives what is missing.
- **[user]** A `Collect` button above the container, next to `Fill` and `Ghosts`, that does the same once.
- Missing = what the open material list says, so `Range: Render Layers` limits it to the rendered layers
  and `Range: All` takes the materials of the whole placement.
- The exact missing amount, minus what the player carries (shulker boxes in the inventory included, as the
  list already counts them).
- The list counts again by itself, so a changed layer or placed blocks are taken into account.

## Non-goals
- Opening containers for the player, taking from closed ones, any server change.
- The Container Items list and the Material Finder search selection.
- Knowing what was left in a staging chest (see Limits).

## Anti-goals
- Taking materials of a layer that is no longer the rendered one.
- Emptying the player's own things: shulker boxes with contents, renamed items, hopper filters.
- A burst of clicks that a server kicks for.

## Approaches
- A. Automatic mode only: fewest clicks, but it also takes from a chest opened to store things.
- B. Button only: nothing moves without a click, one more click per chest.
- **C. Both (chosen by the user).** They share the same collecting code.

## Behaviour
**Collecting [proposal]**
- Only chests (single, double, trapped, ender, chest minecarts) and shulker boxes. Hoppers, dispensers and
  droppers are left alone.
- Only stacks identical to the ones the list counts as available: no renamed items, no filled shulker boxes.
- A stack that is needed whole is shift-clicked; otherwise the exact amount is placed and the rest goes back.
- Clicks are spread over ticks, like `Fill`. Closing the container stops it. It does not start with an item
  on the cursor.
- At the end one message: `Collected: 64 Stone, 12 Glass` (three items, then `+N more`), or
  `Inventory full, still missing: ...`. Nothing to take in automatic mode: no message.
- The container stays open.

**Automatic mode [proposal]**
- `materialAutoCollect`, off by default, hotkey unbound. It turns itself off on every world change.
- With no material list open it takes nothing and says to open the list first (`M, L`).

**Button [proposal]**
- Shown when a material list is open, in any of the containers above, also when `Fill` and `Ghosts` are not.

**Counting again [proposal]**
- Only when all the chunks the list needs are loaded, silently.
- When: a container is opened to collect from, the rendered layers changed (after 0.5 s without another
  change), and every 10 s in `Render Layers`, so the last count is recent when the player walks away.
- With `Hide Available` on, only when the layers changed: that option drops an item once it was fully
  gathered, and a new count would bring it back.
- If the layers changed and could not be counted, nothing is taken and a message says to go near the build.

## Limits
- Far from the build the last count is used.
- Changing dimension closes the material list (as today), so a storage in another dimension does not work.
- Materials left in a chest count as missing again, unless `Hide Available` is on and that item had been
  gathered completely.
- `Range: All` with a very large schematic can cause a short freeze when a container is opened near the build.

## Checks
- A headless check in `src/test/java`, like `ContainerFillCheck`, for what is taken from each slot: exact
  amounts, several stacks, full inventory, filled shulker boxes, renamed items.
- In game by the user: single player and the Carpet Aquarium server, near and far from the build.

## Left to the builder
Names, class layout, click pacing, exact position of the button, message colours. README entry included.
