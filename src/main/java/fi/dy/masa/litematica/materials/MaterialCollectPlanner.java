package fi.dy.masa.litematica.materials;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.item.ItemStack;
import fi.dy.masa.malilib.util.StringUtils;
import fi.dy.masa.malilib.util.data.ItemType;

/** Plans the clicks that move missing materials from a container to the player */
public class MaterialCollectPlanner
{
    public static final int SHIFT_CLICK = 2;

    /**
     * @return {slotNumber, button} clicks for one container stack, or an empty list if nothing can be taken
     */
    public static List<int[]> planNext(Map<ItemType, Long> need, Map<Integer, ItemStack> container, Map<Integer, ItemStack> player)
    {
        List<int[]> clicks = new ArrayList<>();

        for (Map.Entry<Integer, ItemStack> entry : container.entrySet())
        {
            ItemStack stack = entry.getValue();

            if (stack.isEmpty())
            {
                continue;
            }

            int slot = entry.getKey();
            int count = stack.getCount();
            long needed = need.getOrDefault(new ItemType(stack, false, true), 0L);
            List<int[]> targets = targets(stack, (int) Math.max(0, Math.min(needed, count)), player);
            int take = 0;

            for (int[] target : targets)
            {
                take += target[1];
            }

            if (take == 0)
            {
                continue;
            }

            if (take == count)
            {
                clicks.add(new int[] { slot, SHIFT_CLICK });
                return clicks;
            }

            int back = count - take;
            clicks.add(new int[] { slot, 0 });

            // Only the smaller part goes one by one
            // shortcut: up to 34 clicks for a split, pick up halves first if that is too slow
            // Items can not be put back one by one on a stack over the limit, like stacked shulker boxes
            if (back <= take && count <= stack.getMaxStackSize())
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

            return clicks;
        }

        return clicks;
    }

    /** @return the needed amounts of the items that are still in the container */
    public static Map<ItemType, Long> leftIn(Map<ItemType, Long> need, Collection<ItemStack> container)
    {
        Map<ItemType, Long> left = new LinkedHashMap<>();

        for (ItemStack stack : container)
        {
            if (stack.isEmpty() == false)
            {
                ItemType type = new ItemType(stack, false, true);
                long needed = need.getOrDefault(type, 0L);

                if (needed > 0)
                {
                    left.put(type, needed);
                }
            }
        }

        return left;
    }

    public static Map<ItemType, Long> difference(Map<ItemType, Long> before, Map<ItemType, Long> after)
    {
        Map<ItemType, Long> result = new LinkedHashMap<>();

        for (Map.Entry<ItemType, Long> entry : before.entrySet())
        {
            long value = entry.getValue() - after.getOrDefault(entry.getKey(), 0L);

            if (value > 0)
            {
                result.put(entry.getKey(), value);
            }
        }

        return result;
    }

    /** The three highest counts with their names, then how many more there are */
    public static String summary(Map<ItemType, Long> counts)
    {
        List<Map.Entry<ItemType, Long>> entries = new ArrayList<>(counts.entrySet());
        entries.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        List<String> parts = new ArrayList<>();

        for (Map.Entry<ItemType, Long> entry : entries.subList(0, Math.min(3, entries.size())))
        {
            parts.add(entry.getValue() + " " + entry.getKey().getStack().getDisplayName());
        }

        String result = String.join(", ", parts);
        return entries.size() > 3 ? result + " " + StringUtils.translate("litematica.label.material_finder.more", entries.size() - 3) : result;
    }

    /** {slot, amount} in the player inventory, partial stacks before empty slots */
    private static List<int[]> targets(ItemStack stack, int left, Map<Integer, ItemStack> player)
    {
        List<int[]> targets = new ArrayList<>();
        ItemType type = new ItemType(stack, false, true);

        for (int pass = 0; pass < 2; ++pass)
        {
            for (Map.Entry<Integer, ItemStack> entry : player.entrySet())
            {
                ItemStack target = entry.getValue();
                boolean matches = pass == 0 ? target.isEmpty() == false && type.equals(new ItemType(target, false, true))
                                            : target.isEmpty();

                if (left > 0 && matches)
                {
                    int amount = Math.min(left, stack.getMaxStackSize() - target.getCount());

                    if (amount > 0)
                    {
                        targets.add(new int[] { entry.getKey(), amount });
                        left -= amount;
                    }
                }
            }
        }

        return targets;
    }
}
