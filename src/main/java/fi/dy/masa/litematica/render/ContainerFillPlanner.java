package fi.dy.masa.litematica.render;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.item.ItemStack;
import fi.dy.masa.malilib.util.data.ItemType;

/** Plans the PICKUP clicks that fill the missing and partial slots of a container from the player's inventory */
public class ContainerFillPlanner
{
    /**
     * @param expected the wanted stacks by container slot number
     * @param containerSlots the real container stacks, the list index is the slot number
     * @param playerSlots the player stacks by slot number, in the order they should be used
     * @return {slotNumber, mouseButton} pairs, mouseButton 0 or 1
     */
    public static List<int[]> planClicks(TreeMap<Integer, ItemStack> expected, List<ItemStack> containerSlots,
                                         Map<Integer, ItemStack> playerSlots)
    {
        List<int[]> clicks = new ArrayList<>();
        Map<Integer, Integer> sourceCounts = new java.util.LinkedHashMap<>();
        playerSlots.forEach((slot, stack) -> sourceCounts.put(slot, stack.isEmpty() ? 0 : stack.getCount()));

        for (Map.Entry<Integer, ItemStack> entry : expected.entrySet())
        {
            int target = entry.getKey();
            ItemStack wanted = entry.getValue();
            ItemStack real = target < containerSlots.size() ? containerSlots.get(target) : ItemStack.EMPTY;

            if (real.isEmpty() == false && new ItemType(real, false, true).equals(new ItemType(wanted, false, true)) == false)
            {
                continue;
            }

            int need = wanted.getCount() - (real.isEmpty() ? 0 : real.getCount());
            ItemType type = new ItemType(wanted, false, true);

            for (Map.Entry<Integer, ItemStack> source : playerSlots.entrySet())
            {
                int have = sourceCounts.get(source.getKey());

                if (need <= 0)
                {
                    break;
                }

                if (have <= 0 || new ItemType(source.getValue(), false, true).equals(type) == false)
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

                sourceCounts.put(source.getKey(), have - take);
                need -= take;
            }
        }

        return clicks;
    }
}
