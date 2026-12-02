package fi.dy.masa.litematica.materials;

import java.util.Collection;
import java.util.Map;
import java.util.function.Predicate;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemShulkerBox;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3i;
import fi.dy.masa.malilib.util.data.ItemType;
import fi.dy.masa.malilib.util.game.wrap.ItemWrap;
import fi.dy.masa.malilib.util.game.wrap.NbtWrap;
import fi.dy.masa.litematica.schematic.EntityInfo;
import fi.dy.masa.litematica.schematic.ISchematic;
import fi.dy.masa.litematica.schematic.ISchematicRegion;
import fi.dy.masa.litematica.schematic.container.ILitematicaBlockStateContainer;

/**
 * Counts the items stored inside containers, keeping items with different NBT separate.
 * Storage items such as Shulker Boxes are counted as an empty box plus their contents.
 */
public class ContainerItemCounter
{
    public static Object2LongOpenHashMap<ItemType> countSchematic(ISchematic schematic, Collection<String> regions,
                                                                  Predicate<String> includeEntities)
    {
        Object2LongOpenHashMap<ItemType> counts = new Object2LongOpenHashMap<>();

        for (String regionName : regions)
        {
            ISchematicRegion region = schematic.getSchematicRegion(regionName);

            if (region == null)
            {
                continue;
            }

            ILitematicaBlockStateContainer container = region.getBlockStateContainer();

            if (container != null)
            {
                for (Map.Entry<BlockPos, NBTTagCompound> entry : region.getBlockEntityMap().entrySet())
                {
                    if (hasBlockEntityAt(container, entry.getKey()))
                    {
                        addBlockEntity(entry.getValue(), counts);
                    }
                }
            }

            if (includeEntities.test(regionName))
            {
                for (EntityInfo info : region.getEntityList())
                {
                    addEntity(info.nbt, counts);
                }
            }
        }

        return counts;
    }

    /** The items of the expected container tag that the found container tag already has, per item type */
    public static Object2LongOpenHashMap<ItemType> placedItems(NBTTagCompound expected, NBTTagCompound found)
    {
        Object2LongOpenHashMap<ItemType> expectedCounts = new Object2LongOpenHashMap<>();
        Object2LongOpenHashMap<ItemType> foundCounts = new Object2LongOpenHashMap<>();
        Object2LongOpenHashMap<ItemType> placed = new Object2LongOpenHashMap<>();
        addBlockEntity(expected, expectedCounts);
        addBlockEntity(found, foundCounts);

        for (ItemType type : expectedCounts.keySet())
        {
            long count = Math.min(expectedCounts.getLong(type), foundCounts.getLong(type));

            if (count > 0L)
            {
                placed.put(type, count);
            }
        }

        return placed;
    }

    public static Object2LongOpenHashMap<ItemType> countInventory(IInventory inventory)
    {
        Object2LongOpenHashMap<ItemType> counts = new Object2LongOpenHashMap<>();

        for (int slot = 0; slot < inventory.getSizeInventory(); ++slot)
        {
            addStack(inventory.getStackInSlot(slot), 1L, counts);
        }

        return counts;
    }

    private static boolean hasBlockEntityAt(ILitematicaBlockStateContainer container, BlockPos pos)
    {
        Vec3i size = container.getSize();
        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();

        // The containers don't check the bounds themselves
        return x >= 0 && y >= 0 && z >= 0 &&
               x < size.getX() && y < size.getY() && z < size.getZ() &&
               container.getBlockState(x, y, z).getBlock().hasTileEntity();
    }

    static void addEntity(NBTTagCompound tag, Object2LongOpenHashMap<ItemType> counts)
    {
        String id = new ResourceLocation(NbtWrap.getString(tag, "id")).toString();

        if (id.equals("minecraft:chest_minecart") || id.equals("minecraft:hopper_minecart"))
        {
            addItems(NbtWrap.getListOfCompounds(tag, "Items"), 1L, counts);
        }

        NBTTagList passengers = NbtWrap.getListOfCompounds(tag, "Passengers");

        for (int i = 0; i < NbtWrap.getListSize(passengers); ++i)
        {
            addEntity(NbtWrap.getCompoundAt(passengers, i), counts);
        }
    }

    static void addBlockEntity(NBTTagCompound tag, Object2LongOpenHashMap<ItemType> counts)
    {
        addItems(NbtWrap.getListOfCompounds(tag, "Items"), 1L, counts);

        if (NbtWrap.containsCompound(tag, "RecordItem"))
        {
            addStack(ItemWrap.fromTag(NbtWrap.getCompound(tag, "RecordItem").copy()), 1L, counts);
        }
    }

    static void addItems(NBTTagList items, long multiplier, Object2LongOpenHashMap<ItemType> counts)
    {
        for (int i = 0; i < NbtWrap.getListSize(items); ++i)
        {
            // The created stack can share its tag with the source data, thus the copy
            addStack(ItemWrap.fromTag(NbtWrap.getCompoundAt(items, i).copy()), multiplier, counts);
        }
    }

    /** Counts only the items inside the storage items (shulker boxes) of the container, not the storage items themselves */
    static void addNestedContents(NBTTagCompound tag, Object2LongOpenHashMap<ItemType> counts)
    {
        NBTTagList items = NbtWrap.getListOfCompounds(tag, "Items");

        for (int i = 0; i < NbtWrap.getListSize(items); ++i)
        {
            ItemStack stack = ItemWrap.fromTag(NbtWrap.getCompoundAt(items, i).copy());
            NBTTagCompound stackTag = ItemWrap.isEmpty(stack) ? null : ItemWrap.getTag(stack);

            if (stackTag != null && NbtWrap.containsCompound(stackTag, "BlockEntityTag"))
            {
                NBTTagCompound blockEntityTag = NbtWrap.getCompound(stackTag, "BlockEntityTag");

                if (NbtWrap.containsList(blockEntityTag, "Items"))
                {
                    addItems(NbtWrap.getListOfCompounds(blockEntityTag, "Items"), stack.getCount(), counts);
                }
            }
        }
    }

    static void addStack(ItemStack stack, long multiplier, Object2LongOpenHashMap<ItemType> counts)
    {
        if (ItemWrap.isEmpty(stack))
        {
            return;
        }

        long amount = multiplier * stack.getCount();
        ItemStack key = stack.copy();
        key.setCount(1);

        NBTTagCompound tag = ItemWrap.getTag(key);
        NBTTagList contents = null;

        if (tag != null && NbtWrap.containsCompound(tag, "BlockEntityTag"))
        {
            NBTTagCompound blockEntityTag = NbtWrap.getCompound(tag, "BlockEntityTag");

            if (NbtWrap.containsList(blockEntityTag, "Items") || key.getItem() instanceof ItemShulkerBox)
            {
                contents = NbtWrap.getListOfCompounds(blockEntityTag, "Items");
                NbtWrap.remove(tag, "BlockEntityTag");

                if (NbtWrap.getKeys(tag).isEmpty())
                {
                    ItemWrap.setTag(key, null);
                }
            }
        }

        counts.addTo(new ItemType(key, false, true), amount);

        if (contents != null)
        {
            addItems(contents, amount, counts);
        }
    }
}
