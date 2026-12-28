package fi.dy.masa.litematica.materials;

import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.Vec3i;
import fi.dy.masa.malilib.config.value.HudAlignment;
import fi.dy.masa.malilib.util.data.ItemType;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.schematic.EntityInfo;
import fi.dy.masa.litematica.schematic.ISchematic;
import fi.dy.masa.litematica.schematic.ISchematicRegion;
import fi.dy.masa.litematica.schematic.container.ILitematicaBlockStateContainer;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.schematic.placement.SubRegionPlacement;

/** Run with: build-env/build.sh checkContainerItems */
public class ContainerItemCounterCheck
{
    public static void main(String[] args) throws Exception
    {
        if (ContainerItemCounterCheck.class.desiredAssertionStatus() == false)
        {
            throw new IllegalStateException("Assertions are disabled, run with -ea");
        }

        Bootstrap.register();
        createMinecraftInstance();

        renamedAndNormalStaySeparate();
        nbtVariantsStaySeparate();
        sameVariantMerges();
        nestedBoxesMultiply();
        bannerTagIsKept();
        invalidAndLootOnlyAreSkipped();
        minecartsAreCounted();
        inputTagIsUnchanged();
        inventoryUsesSameKeys();
        schematicBoundsAndRegions();
        entryIdentityKeepsVariants();
        normalEntryKeyIsUnchanged();

        // Run all of these before failing, so that each result is visible
        int failed = 0;
        failed += run("ignoredEntitiesAreNotCounted", ContainerItemCounterCheck::ignoredEntitiesAreNotCounted);
        failed += run("removedPlacementClearsItsList", ContainerItemCounterCheck::removedPlacementClearsItsList);
        failed += run("stackedHudsDoNotOverlap", ContainerItemCounterCheck::stackedHudsDoNotOverlap);
        failed += run("longNamesLeaveSpaceForCounts", ContainerItemCounterCheck::longNamesLeaveSpaceForCounts);
        failed += fi.dy.masa.litematica.render.ContainerGhostCheck.run((name, check) -> run(name, check::run));
        failed += fi.dy.masa.litematica.render.ContainerFillCheck.run((name, check) -> run(name, check::run));
        failed += ContainerDiscountCheck.run((name, check) -> run(name, check::run));
        failed += MaterialCollectCheck.run((name, check) -> run(name, check::run));
        failed += MaterialFinderCheck.run((name, check) -> run(name, check::run));
        failed += fi.dy.masa.litematica.schematic.verifier.ContainerContentsCheck.run((name, check) -> run(name, check::run));

        if (failed > 0)
        {
            throw new AssertionError(failed + " checks failed");
        }

        System.out.println("Container item checks passed");
    }

    private static void renamedAndNormalStaySeparate()
    {
        Object2LongOpenHashMap<ItemType> counts = count(new ItemStack(Items.STICK, 3), named(new ItemStack(Items.STICK, 2), "Filler"));
        assert counts.size() == 2 : counts;
        assertCount(counts, new ItemStack(Items.STICK), 3);
        assertCount(counts, named(new ItemStack(Items.STICK), "Filler"), 2);

        assert count(named(new ItemStack(Items.STICK), "A"), named(new ItemStack(Items.STICK), "B")).size() == 2;

        ItemStack cost1 = named(new ItemStack(Items.STICK), "A");
        ItemStack cost2 = cost1.copy();
        cost1.setRepairCost(1);
        cost2.setRepairCost(3);
        assert count(cost1, cost2).size() == 2;
    }

    private static void nbtVariantsStaySeparate()
    {
        assertNormalVariants(withTag(Items.ENCHANTED_BOOK, "{StoredEnchantments:[{id:70s,lvl:1s}]}"),
                             withTag(Items.ENCHANTED_BOOK, "{StoredEnchantments:[{id:34s,lvl:3s}]}"));
        assertNormalVariants(withTag(Items.POTIONITEM, "{Potion:\"minecraft:swiftness\"}"),
                             withTag(Items.POTIONITEM, "{Potion:\"minecraft:healing\"}"));
        assertNormalVariants(new ItemStack(Items.IRON_SWORD, 1, 1), new ItemStack(Items.IRON_SWORD, 1, 2));
    }

    private static void sameVariantMerges()
    {
        Object2LongOpenHashMap<ItemType> counts = count(new ItemStack(Items.STICK, 2), new ItemStack(Items.STICK, 5));
        assert counts.size() == 1 : counts;
        assertCount(counts, new ItemStack(Items.STICK), 7);
    }

    private static void nestedBoxesMultiply()
    {
        ItemStack outer = nestedBoxes();
        outer.setCount(2);
        Object2LongOpenHashMap<ItemType> counts = count(outer);

        assert counts.size() == 3 : counts;
        assertCount(counts, new ItemStack(Blocks.PURPLE_SHULKER_BOX), 2);
        assertCount(counts, named(new ItemStack(Blocks.WHITE_SHULKER_BOX), "Gems"), 2);
        assertCount(counts, new ItemStack(Items.DIAMOND), 6);
    }

    private static void bannerTagIsKept()
    {
        ItemStack banner = withTag(Items.BANNER, "{BlockEntityTag:{Patterns:[{Pattern:\"cr\",Color:1}]}}");
        assertCount(count(banner), banner, 1);
    }

    private static void invalidAndLootOnlyAreSkipped()
    {
        assert countTag(parse("{Items:[{},{id:\"minecraft:not_an_item\",Count:1b},{id:\"minecraft:stick\",Count:0b}]}")).isEmpty();
        assert countTag(parse("{LootTable:\"minecraft:chests/simple_dungeon\"}")).isEmpty();

        NBTTagCompound tag = container(new ItemStack(Items.STICK));
        tag.setString("LootTable", "minecraft:chests/simple_dungeon");
        assertCount(countTag(tag), new ItemStack(Items.STICK), 1);

        NBTTagCompound jukebox = new NBTTagCompound();
        jukebox.setTag("RecordItem", new ItemStack(Items.RECORD_CAT).writeToNBT(new NBTTagCompound()));
        assertCount(countTag(jukebox), new ItemStack(Items.RECORD_CAT), 1);
    }

    private static void minecartsAreCounted()
    {
        Object2LongOpenHashMap<ItemType> counts = new Object2LongOpenHashMap<>();
        ContainerItemCounter.addEntity(entity("minecraft:chest_minecart", 3), counts);
        ContainerItemCounter.addEntity(entity("minecraft:hopper_minecart", 4), counts);
        ContainerItemCounter.addEntity(entity("minecraft:donkey", 5), counts);
        assertCount(counts, new ItemStack(Items.STICK), 7);

        NBTTagCompound vehicle = new NBTTagCompound();
        vehicle.setString("id", "minecraft:boat");
        NBTTagList passengers = new NBTTagList();
        passengers.appendTag(entity("minecraft:chest_minecart", 2));
        vehicle.setTag("Passengers", passengers);
        ContainerItemCounter.addEntity(vehicle, counts);
        assertCount(counts, new ItemStack(Items.STICK), 9);
    }

    private static void inputTagIsUnchanged()
    {
        NBTTagCompound tag = container(nestedBoxes());
        NBTTagCompound before = tag.copy();
        countTag(tag);
        assert before.equals(tag) : tag;
    }

    private static void inventoryUsesSameKeys()
    {
        InventoryBasic inventory = new InventoryBasic("", false, 9);
        inventory.setInventorySlotContents(4, nestedBoxes());
        ItemStack before = inventory.getStackInSlot(4).copy();

        assert ContainerItemCounter.countInventory(inventory).equals(count(nestedBoxes()));
        assert ItemStack.areItemStacksEqual(before, inventory.getStackInSlot(4));
    }

    private static void schematicBoundsAndRegions()
    {
        Map<BlockPos, NBTTagCompound> map = new HashMap<>();
        map.put(new BlockPos(0, 0, 0), container(new ItemStack(Items.STICK, 3))); // chest
        map.put(new BlockPos(1, 0, 0), container(new ItemStack(Items.STICK, 10))); // stale, on stone
        map.put(new BlockPos(2, 0, 0), container(new ItemStack(Items.STICK, 20))); // out of bounds
        map.put(new BlockPos(-1, 0, 0), container(new ItemStack(Items.STICK, 30))); // out of bounds

        Map<String, ISchematicRegion> regions = new HashMap<>();
        regions.put("a", region(new Vec3i(-2, 1, 1), map, entity("minecraft:chest_minecart", 4)));
        regions.put("b", region(new Vec3i(2, 1, 1), map, entity("minecraft:chest_minecart", 4)));

        ISchematic schematic = proxy(ISchematic.class, (name, args) -> name.equals("getSchematicRegion") ? regions.get(args[0]) : null);

        assertCount(ContainerItemCounter.countSchematic(schematic, ImmutableList.of("a", "missing"), (r) -> true), new ItemStack(Items.STICK), 7);
        assertCount(ContainerItemCounter.countSchematic(schematic, ImmutableList.of("a", "b"), (r) -> true), new ItemStack(Items.STICK), 14);
        assert ContainerItemCounter.countSchematic(schematic, ImmutableList.of(), (r) -> true).isEmpty();
    }

    private static void entryIdentityKeepsVariants()
    {
        MaterialListEntry normal = new MaterialListEntry(new ItemStack(Items.STICK), 3, 0, "same label");
        MaterialListEntry renamed = new MaterialListEntry(named(new ItemStack(Items.STICK), "Filler"), 2, 1, "same label");

        assert normal.equals(renamed) == false;
        assert new HashSet<>(Collections.singleton(renamed)).contains(normal) == false;
        assert renamed.equals(new MaterialListEntry(named(new ItemStack(Items.STICK), "Filler"), 9, 0, "other label"));
        assert renamed.getTotalCount() == 2 && renamed.getMissingCount() == 2;
        assert renamed.getCountMismatched() == 0 && renamed.getAvailableCount() == 1;
        assert renamed.getDisplayName().equals("same label");
    }

    private static void normalEntryKeyIsUnchanged()
    {
        MaterialListEntry normal = new MaterialListEntry(new ItemStack(Items.STICK), 1, 1, 0, 0);
        MaterialListEntry renamed = new MaterialListEntry(named(new ItemStack(Items.STICK), "Filler"), 1, 1, 0, 0);

        assert normal.equals(renamed) && normal.hashCode() == renamed.hashCode();
        assert renamed.getDisplayName().equals("Filler");
    }

    /** The lists only need a client instance without a player, so the game's constructor is not run */
    private static void createMinecraftInstance() throws Exception
    {
        java.lang.reflect.Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        Object minecraft = ((sun.misc.Unsafe) unsafeField.get(null)).allocateInstance(Minecraft.class);

        for (java.lang.reflect.Field field : Minecraft.class.getDeclaredFields())
        {
            if (field.getType() == Minecraft.class && java.lang.reflect.Modifier.isStatic(field.getModifiers()))
            {
                field.setAccessible(true);
                field.set(null, minecraft);
            }
            else if (field.getType() == java.io.File.class && java.lang.reflect.Modifier.isStatic(field.getModifiers()) == false)
            {
                // The game directory, checkContainerItems runs in a temporary directory
                field.setAccessible(true);
                field.set(minecraft, new java.io.File("."));
            }
        }
    }

    private interface Check
    {
        void run() throws Exception;
    }

    private static int run(String name, Check check)
    {
        try
        {
            check.run();
            return 0;
        }
        catch (Throwable t)
        {
            System.out.println("FAILED " + name + ": " + t);
            t.printStackTrace();
            return 1;
        }
    }

    private static void ignoredEntitiesAreNotCounted() throws Exception
    {
        SchematicPlacement placement = placement();
        MaterialListContainers list = new MaterialListContainers(placement);
        assert list.getCountTotal() == 7 : list.getCountTotal();

        toggleIgnoreEntities(SchematicPlacement.class, placement);
        list.reCreateMaterialList();
        assert list.getCountTotal() == 3 : "placement flag: " + list.getCountTotal();

        toggleIgnoreEntities(SchematicPlacement.class, placement);
        toggleIgnoreEntities(SubRegionPlacement.class, placement.getRelativeSubRegionPlacement("a"));
        list.reCreateMaterialList();
        assert list.getCountTotal() == 3 : "sub-region flag: " + list.getCountTotal();

        assert new MaterialListContainers(placement.getSchematic(), ImmutableList.of("a")).getCountTotal() == 7;
    }

    /** The HUD is not enabled here, as InfoHud needs the font textures. The setter disables it when the list changes. */
    private static void removedPlacementClearsItsList() throws Exception
    {
        SchematicPlacement placement = placement();
        MaterialListContainers list = new MaterialListContainers(placement);
        java.lang.reflect.Field field = DataManager.class.getDeclaredField("containerMaterialList");
        field.setAccessible(true);
        DataManager.setContainerMaterialList(list);

        DataManager.onPlacementRemoved(placement());
        assert field.get(DataManager.INSTANCE) == list : "cleared by another placement";

        DataManager.getSchematicPlacementManager().removeSchematicPlacement(placement, false);
        assert field.get(DataManager.INSTANCE) == null : "the list is still stored";
    }

    private static void stackedHudsDoNotOverlap()
    {
        // top: content units; bottom: screen pixels; center: room for the tallest possible next HUD
        assert MaterialListHudRenderer.getNextHudOffset(172, 172, 1.25, HudAlignment.TOP_RIGHT) == 176;
        assert MaterialListHudRenderer.getNextHudOffset(172, 172, 1.25, HudAlignment.BOTTOM_RIGHT) == 220;
        assert MaterialListHudRenderer.getNextHudOffset(28, 172, 1.0, HudAlignment.CENTER) == 104;
    }

    private static void longNamesLeaveSpaceForCounts()
    {
        MaterialListContainers list = new MaterialListContainers(placement());
        assert list.getNameWidth(600, 300) == 300;
        assert list.getNameWidth(100, 300) == 100;
        assert list.getNameWidth(600, -20) == 40;
        assert new MaterialListSchematic(placement().getSchematic(), false).getNameWidth(600, 300) == 600;
    }

    static SchematicPlacement placement()
    {
        Map<BlockPos, NBTTagCompound> map = Collections.singletonMap(BlockPos.ORIGIN, container(new ItemStack(Items.STICK, 3)));
        ISchematicRegion region = region(new Vec3i(2, 1, 1), map, entity("minecraft:chest_minecart", 4));
        ISchematic schematic = proxy(ISchematic.class, (name, args) -> {
            switch (name)
            {
                case "getSubRegionCount": return 1;
                case "getRegionNames": return ImmutableList.of("a");
                case "getRegions": return ImmutableMap.of("a", region);
                case "getSchematicRegion": return region;
                default: return null;
            }
        });

        return SchematicPlacement.createFor(schematic, BlockPos.ORIGIN, "test", true, false);
    }

    /** The toggles are package-private, the placement manager needs a running game */
    private static void toggleIgnoreEntities(Class<?> type, Object placement) throws Exception
    {
        java.lang.reflect.Method method = type.getDeclaredMethod("toggleIgnoreEntities");
        method.setAccessible(true);
        method.invoke(placement);
    }

    private static ISchematicRegion region(Vec3i size, Map<BlockPos, NBTTagCompound> blockEntities, NBTTagCompound entity)
    {
        ILitematicaBlockStateContainer blocks = proxy(ILitematicaBlockStateContainer.class, (name, args) -> {
            if (name.equals("getSize"))
            {
                return new Vec3i(2, 1, 1);
            }

            int x = (Integer) args[0];
            assert x >= 0 && x < 2 : "out of bounds block state access: " + x;
            IBlockState state = x == 0 ? Blocks.CHEST.getDefaultState() : Blocks.STONE.getDefaultState();
            return state;
        });

        return proxy(ISchematicRegion.class, (name, args) -> {
            switch (name)
            {
                case "getPosition": return BlockPos.ORIGIN;
                case "getSize": return size;
                case "getBlockStateContainer": return blocks;
                case "getBlockEntityMap": return blockEntities;
                case "getEntityList": return Collections.singletonList(new EntityInfo(Vec3d.ZERO, entity));
                default: return null;
            }
        });
    }

    private interface Handler
    {
        Object call(String methodName, Object[] args);
    }

    private static <T> T proxy(Class<T> type, Handler handler)
    {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type },
                                                (obj, method, args) -> handler.call(method.getName(), args)));
    }

    /** A purple box, with a white box named "Gems" inside it, with 3 diamonds inside that */
    private static ItemStack nestedBoxes()
    {
        ItemStack inner = named(box(new ItemStack(Blocks.WHITE_SHULKER_BOX), new ItemStack(Items.DIAMOND, 3)), "Gems");
        return box(new ItemStack(Blocks.PURPLE_SHULKER_BOX), inner);
    }

    private static ItemStack box(ItemStack box, ItemStack content)
    {
        box.setTagInfo("BlockEntityTag", container(content));
        return box;
    }

    private static ItemStack named(ItemStack stack, String name)
    {
        return stack.setStackDisplayName(name);
    }

    private static ItemStack withTag(net.minecraft.item.Item item, String tag)
    {
        ItemStack stack = new ItemStack(item);
        stack.setTagCompound(parse(tag));
        return stack;
    }

    private static NBTTagCompound parse(String str)
    {
        try
        {
            return net.minecraft.nbt.JsonToNBT.getTagFromJson(str);
        }
        catch (net.minecraft.nbt.NBTException e)
        {
            throw new IllegalArgumentException(str, e);
        }
    }

    private static NBTTagCompound entity(String id, int sticks)
    {
        NBTTagCompound tag = container(new ItemStack(Items.STICK, sticks));
        tag.setString("id", id);
        return tag;
    }

    static NBTTagCompound container(ItemStack... stacks)
    {
        NBTTagList list = new NBTTagList();

        for (ItemStack stack : stacks)
        {
            list.appendTag(stack.writeToNBT(new NBTTagCompound()));
        }

        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag("Items", list);
        return tag;
    }

    private static Object2LongOpenHashMap<ItemType> count(ItemStack... stacks)
    {
        return countTag(container(stacks));
    }

    private static Object2LongOpenHashMap<ItemType> countTag(NBTTagCompound tag)
    {
        Object2LongOpenHashMap<ItemType> counts = new Object2LongOpenHashMap<>();
        ContainerItemCounter.addBlockEntity(tag, counts);
        return counts;
    }

    private static void assertNormalVariants(ItemStack stack1, ItemStack stack2)
    {
        assert count(stack1, stack2).size() == 2 : stack1 + " / " + stack2;
        assert stack1.hasDisplayName() == false && stack2.hasDisplayName() == false;
    }

    private static void assertCount(Object2LongOpenHashMap<ItemType> counts, ItemStack stack, long expected)
    {
        long count = counts.getLong(new ItemType(stack, false, true));
        assert count == expected : stack + ": expected " + expected + ", got " + count + " in " + counts;
    }
}
