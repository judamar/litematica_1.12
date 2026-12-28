package fi.dy.masa.litematica.render;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.item.ItemStack;
import fi.dy.masa.malilib.util.data.ItemType;

/** Plans the PICKUP clicks that fill the missing and partial slots of a container from the player's inventory, one stack at a time */
public class ContainerFillPlanner
{
    /**
     * @param expected the wanted stacks by container slot number
     * @param containerSlots the real container stacks, the list index is the slot number
     * @param playerSlots the player stacks by slot number, in the order they should be used
     * @return {slotNumber, mouseButton} pairs for one player stack, mouseButton 0 or 1. The second one clicks the container slot.
     */
    public static List<int[]> planNext(TreeMap<Integer, ItemStack> expected, List<ItemStack> containerSlots,
                                         Map<Integer, ItemStack> playerSlots)
    {
        List<int[]> clicks = new ArrayList<>();

        for (Map.Entry<Integer, ItemStack> entry : expected.entrySet())
        {
            int target = entry.getKey();
            ItemStack wanted = entry.getValue();
            ItemStack real = target < containerSlots.size() ? containerSlots.get(target) : ItemStack.EMPTY;

            if (real.isEmpty() == false && new ItemType(real, false, true).equals(new ItemType(wanted, false, true)) == false)
            {
                continue;
            }

            // Schematics can hold bigger stacks than clicking can make, like 64 shulker boxes
            int need = Math.min(wanted.getCount(), wanted.getMaxStackSize()) - (real.isEmpty() ? 0 : real.getCount());
            ItemType type = new ItemType(wanted, false, true);

            for (Map.Entry<Integer, ItemStack> source : playerSlots.entrySet())
            {
                int have = source.getValue().getCount();

                if (need <= 0)
                {
                    break;
                }

                if (source.getValue().isEmpty() || new ItemType(source.getValue(), false, true).equals(type) == false)
                {
                    continue;
                }

                int take = Math.min(have, need);
                clicks.add(new int[] { source.getKey(), 0 });

                if (take == have)
                {
                    clicks.add(new int[] { target, 0 });
                }
                else
                {
                    // shortcut: one item per right-click is O(need) clicks; upgrade by placing all and picking back the excess when need is large.
                    for (int i = 0; i < take; ++i)
                    {
                        clicks.add(new int[] { target, 1 });
                    }

                    clicks.add(new int[] { source.getKey(), 0 });
                }

                return clicks;
            }
        }

        return clicks;
    }

    /** @return the player slot that can take items from the cursor, partial stacks before empty slots, or -1 */
    public static int findReturnSlot(ItemStack cursor, Map<Integer, ItemStack> playerSlots)
    {
        ItemType type = new ItemType(cursor, false, true);
        int empty = -1;

        for (Map.Entry<Integer, ItemStack> entry : playerSlots.entrySet())
        {
            ItemStack stack = entry.getValue();

            if (stack.isEmpty())
            {
                empty = empty == -1 ? entry.getKey() : empty;
            }
            else if (stack.getCount() < stack.getMaxStackSize() && new ItemType(stack, false, true).equals(type))
            {
                return entry.getKey();
            }
        }

        return empty;
    }
}
