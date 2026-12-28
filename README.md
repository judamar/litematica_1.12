[![Curseforge](http://cf.way2muchnoise.eu/full_litematica_downloads.svg)](https://minecraft.curseforge.com/projects/litematica) [![Curseforge](http://cf.way2muchnoise.eu/versions/For%20MC_litematica_all.svg)](https://minecraft.curseforge.com/projects/litematica)

## Litematica
Litematica is a client-side schematic mod for Minecraft, with also lots of extra functionality
especially for creative mode (such as schematic pasting, area cloning, moving, filling, deletion).

It's primarily developed on MC 1.12.2 for LiteLoader. It has also been ported to Rift on MC 1.13.2,
and for Fabric on MC 1.14 and later. There are also Forge versions for 1.12.2, and Forge ports for 1.14.4+
are also planned, but Forge will need to start shipping the Mixin library before those can happen.

Litematica was started as an alternative for [Schematica](https://minecraft.curseforge.com/projects/schematica),
for players who don't want to have Forge installed on their client, and that's why it was developed for Liteloader.

For compiled builds (= downloads), see:
* CurseForge: http://minecraft.curseforge.com/projects/litematica
* For more up-to-date development builds: https://masa.dy.fi/mcmods/client_mods/
* **Note:** Litematica also requires the malilib library mod! But on the other hand Fabric API is not needed.

## This fork: container tools (judamar)
This 0.31.4 LiteLoader build adds server-side NBT support and tools for the contents of containers.
On a server they need the Carpet Aquarium Addition fork with `modLitematicaServerSave` enabled;
in single player they read the world directly.

* **Container Items** (material list screen, own button and HUD): counts the items inside the
  schematic's containers, including shulker boxes inside chests and chest/hopper minecarts, with
  `[Normal]`/`[Renamed]` labels. Items already placed in the world containers are not counted as
  missing. The screen and HUD show pending reads, or "Contents unavailable on this server".
* **Verifier, Wrong Contents:** with *Contents: ON* the Schematic Verifier also compares what is inside
  each container (chest, trapped chest, hopper, dispenser, dropper, shulker box) where the block is
  correct. *Compare: Counts* compares item totals, *Compare: Slots* compares slot by slot. Hover an
  entry to see what is missing or extra. Closing a container re-checks it.
* **Ghost items:** opening a schematic container (or chest/hopper minecart) shows the expected item in
  each slot: yellow = missing, blue = partially filled, red = wrong. Hover a ghost for its tooltip.
  The **Ghosts: ON/OFF** button above the GUI (config `containerGhostItems`) toggles them, and **Fill**
  moves the needed items from your inventory into the missing and partial slots (never the red ones),
  two clicks per tick.
* **Material Finder:** hotkey/config `materialFinder` (Info Overlays, unbound by default). Scans the
  containers within `materialFinderRadius` (default 32, max 48) once, and marks with a green box and
  floating text the ones that hold items the material list HUD still shows as missing
  (`(in shulker)` when they are inside a shulker box). Closing a container updates its marker.
  It is turned off on every world change.
* **Material Finder search:** hotkey `openMaterialFinderSearch` (unbound by default) opens a screen
  with every item. Type to filter, click items to select them (or **Hand** for the held item), then
  **Search** marks the containers holding them, with a count per item. While something is selected it
  replaces the HUD missing list; **Clear** goes back to the HUD. Opened containers highlight the
  matching slots in green. The selection is cleared on every world change.
* **Material Collect:** hotkey/config `materialAutoCollect` (Generic, unbound by default). While on, every
  chest or shulker box you open gives you exactly what the open material list still misses, minus what you
  carry; the **Collect** button above the container does the same once. With *Range: Render Layers* only the
  rendered layers count. Renamed items and filled shulker boxes are left alone. The list counts again by
  itself while its chunks are loaded; far from the build the last count is used, and after a layer change you
  have to go near the build once. Works on any server. It is turned off on every world change.

## Compiling
* Clone the repository
* Open a command prompt/terminal to the repository directory
* On 1.12.x you will first need to run `gradlew setupDecompWorkspace`
  (unless you have already done it once for another project on the same 1.12.x MC version
  and mappings and the same mod loader, Forge or LiteLoader)
* Run `gradlew build` to build the mod
* The built jar file will be inside `build/libs/`

## YourKit
![](https://www.yourkit.com/images/yklogo.png)

We appreciate YourKit for providing the project developers licenses of its profiler to help us improve performance! 

YourKit supports open source projects with innovative and intelligent tools
for monitoring and profiling Java and .NET applications.
YourKit is the creator of [YourKit Java Profiler](https://www.yourkit.com/java/profiler/),
[YourKit .NET Profiler](https://www.yourkit.com/.net/profiler/) and
[YourKit YouMonitor](https://www.yourkit.com/youmonitor), tools for profiling Java and .NET applications.