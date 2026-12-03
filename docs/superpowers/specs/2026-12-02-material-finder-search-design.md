# Material Finder: manual search mode — design

## Intent
The player wants to find where items are in nearby containers even when they are not in any material
list ("where are my pistons?"). Reuse the Material Finder scan, matcher and markers; only the set of
items to look for changes.

## Decided (user: option C plus a full item grid)
- A hotkey (`openMaterialFinderSearch`, unbound) opens a **search screen**:
  - a text field filtering by display name (case-insensitive substring);
  - a scrollable **grid of every item** (all registered items with their creative sub-items/metadata),
    icons, tooltip on hover; click toggles selection (selected slots highlighted);
  - buttons **Hand** (add the held item, NBT ignored), **Search** (start the scan with the selection,
    close the screen), **Clear** (empty the selection and turn the finder off).
- Manual mode: while the selection is non-empty, the finder looks for the selected items (identity
  without NBT, like the block material list) and the text shows how many of each item a container has.
  With an empty selection it works as today, from the material list HUD.
- The selection is kept until Clear or world change. The `materialFinder` hotkey toggles the scan in
  whichever mode is active.

## Approaches
- A. Search screen only. B. Item in hand only (cannot find items you do not hold).
- **C. Search screen + Hand button (chosen)**, with the full item grid the user asked for.

## Non-goals
Matching by NBT (renamed/enchanted variants) in manual mode, saving selections, searching item tags/groups.

## Left to the builder
Screen layout and sizes, grid paging vs scrolling, how the grid is built (Item.REGISTRY +
getSubItems(CreativeTabs.SEARCH)), lang keys, checks (filtering and the manual missing-set headless).
