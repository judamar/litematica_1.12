package fi.dy.masa.litematica.schematic.verifier;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeMap;
import javax.annotation.Nullable;
import com.google.common.collect.ImmutableSet;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import fi.dy.masa.malilib.util.data.ItemType;
import fi.dy.masa.litematica.materials.MaterialListContainers;

/** Compares the items of a container in the schematic with the same container in the world. */
public class ContainerContentsComparator
{
    public static final ImmutableSet<String> CHECKED_IDS = ImmutableSet.of(
            "minecraft:chest", "minecraft:hopper", "minecraft:dispenser", "minecraft:dropper", "minecraft:shulker_box");

    public enum Outcome { NOT_CHECKED, EQUAL, DIFFERENT }

    public static final class Result
    {
        public static final Result NOT_CHECKED = new Result(Outcome.NOT_CHECKED, Collections.emptyList());
        public static final Result EQUAL = new Result(Outcome.EQUAL, Collections.emptyList());

        public final Outcome outcome;
        public final List<String> lines;

        public Result(Outcome outcome, List<String> lines)
        {
            this.outcome = outcome;
            this.lines = lines;
        }
    }

    public static boolean isCheckedContainer(@Nullable NBTTagCompound tileEntityTag)
    {
        return tileEntityTag != null && CHECKED_IDS.contains(tileEntityTag.getString("id"));
    }

    public static Result compare(@Nullable NBTTagCompound expected, @Nullable NBTTagCompound found, boolean slotMode)
    {
        if (expected == null)
        {
            return Result.NOT_CHECKED;
        }

        boolean expectedHasItems = expected.hasKey("Items", 9);

        if (expectedHasItems == false && expected.hasKey("LootTable", 8) == false)
        {
            return Result.NOT_CHECKED;
        }

        TreeMap<Integer, ItemStack> expectedSlots = readSlots(expected);
        TreeMap<Integer, ItemStack> foundSlots = found != null ? readSlots(found) : new TreeMap<>();

        // An unopened loot chest has no items on either side
        if (expectedHasItems == false && expectedSlots.isEmpty() && foundSlots.isEmpty())
        {
            return Result.EQUAL;
        }

        List<String> lines = slotMode ? compareSlots(expectedSlots, foundSlots) : compareCounts(expectedSlots, foundSlots);
        return lines.isEmpty() ? Result.EQUAL : new Result(Outcome.DIFFERENT, lines);
    }

    private static List<String> compareCounts(TreeMap<Integer, ItemStack> expected, TreeMap<Integer, ItemStack> found)
    {
        Object2LongOpenHashMap<ItemType> diff = new Object2LongOpenHashMap<>();
        expected.values().forEach(s -> diff.addTo(new ItemType(s, false, true), s.getCount()));
        found.values().forEach(s -> diff.addTo(new ItemType(s, false, true), -s.getCount()));

        TreeMap<String, Long> missing = new TreeMap<>();
        TreeMap<String, Long> extra = new TreeMap<>();

        for (ItemType type : diff.keySet())
        {
            long count = diff.getLong(type);
            String label = MaterialListContainers.getItemDisplayName(type.getStack());
            if (count > 0) { missing.merge(label, count, Long::sum); }
            else if (count < 0) { extra.merge(label, -count, Long::sum); }
        }

        List<String> lines = new ArrayList<>();
        missing.forEach((label, count) -> lines.add("Missing " + count + " " + label));
        extra.forEach((label, count) -> lines.add("Extra " + count + " " + label));
        return lines;
    }

    private static List<String> compareSlots(TreeMap<Integer, ItemStack> expected, TreeMap<Integer, ItemStack> found)
    {
        TreeMap<Integer, Boolean> slots = new TreeMap<>();
        expected.keySet().forEach(i -> slots.put(i, true));
        found.keySet().forEach(i -> slots.put(i, true));
        List<String> lines = new ArrayList<>();

        for (int slot : slots.keySet())
        {
            ItemStack e = expected.get(slot);
            ItemStack f = found.get(slot);

            if (e == null || f == null || e.getCount() != f.getCount() ||
                new ItemType(e, false, true).equals(new ItemType(f, false, true)) == false)
            {
                lines.add("Slot " + slot + ": " + describe(e) + " ≠ " + describe(f));
            }
        }

        return lines;
    }

    private static String describe(@Nullable ItemStack stack)
    {
        return stack == null ? "empty" : MaterialListContainers.getItemDisplayName(stack) + " x" + stack.getCount();
    }

    private static TreeMap<Integer, ItemStack> readSlots(NBTTagCompound tag)
    {
        TreeMap<Integer, ItemStack> slots = new TreeMap<>();
        NBTTagList items = tag.getTagList("Items", 10);

        for (int i = 0; i < items.tagCount(); ++i)
        {
            NBTTagCompound itemTag = items.getCompoundTagAt(i).copy();
            ItemStack stack = new ItemStack(itemTag);

            if (stack.isEmpty() == false)
            {
                slots.put(itemTag.getByte("Slot") & 255, stack);
            }
        }

        return slots;
    }
}
