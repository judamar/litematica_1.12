package fi.dy.masa.litematica.materials;

import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import com.google.common.collect.ImmutableList;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.block.state.IBlockState;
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
import fi.dy.masa.malilib.util.data.ItemType;
import fi.dy.masa.litematica.schematic.EntityInfo;
import fi.dy.masa.litematica.schematic.ISchematic;
import fi.dy.masa.litematica.schematic.ISchematicRegion;
import fi.dy.masa.litematica.schematic.container.ILitematicaBlockStateContainer;

/** Run with: build-env/build.sh checkContainerItems */
public class ContainerItemCounterCheck
{
    public static void main(String[] args)
    {
        if (ContainerItemCounterCheck.class.desiredAssertionStatus() == false)
        {
            throw new IllegalStateException("Assertions are disabled, run with -ea");
        }

        Bootstrap.register();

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

        assertCount(ContainerItemCounter.countSchematic(schematic, ImmutableList.of("a", "missing")), new ItemStack(Items.STICK), 7);
        assertCount(ContainerItemCounter.countSchematic(schematic, ImmutableList.of("a", "b")), new ItemStack(Items.STICK), 14);
        assert ContainerItemCounter.countSchematic(schematic, ImmutableList.of()).isEmpty();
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

    private static NBTTagCompound container(ItemStack... stacks)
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
