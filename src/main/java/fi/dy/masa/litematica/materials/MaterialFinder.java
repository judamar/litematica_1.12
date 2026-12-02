package fi.dy.masa.litematica.materials;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.nbt.NBTTagCompound;
import fi.dy.masa.malilib.util.data.ItemType;

/** Finds the containers that hold the items a material list still misses */
public class MaterialFinder
{
    public static class Line
    {
        public final ItemType type;
        public final long count;
        public final boolean inShulker;

        public Line(ItemType type, long count, boolean inShulker)
        {
            this.type = type;
            this.count = count;
            this.inShulker = inShulker;
        }

        @Override
        public String toString()
        {
            return this.type.getStack().getDisplayName() + " x" + this.count + (this.inShulker ? " (in shulker)" : "");
        }
    }

    /** The missing items the container tag holds, most numerous first. The block material list ignores the item NBT. */
    public static List<Line> match(Map<ItemType, Long> missing, boolean checkNbt, NBTTagCompound container)
    {
        Object2LongOpenHashMap<ItemType> total = new Object2LongOpenHashMap<>();
        Object2LongOpenHashMap<ItemType> nested = new Object2LongOpenHashMap<>();
        ContainerItemCounter.addBlockEntity(container, total);
        ContainerItemCounter.addNestedContents(container, nested);

        Object2LongOpenHashMap<ItemType> found = new Object2LongOpenHashMap<>();
        Map<ItemType, Boolean> inShulker = new java.util.HashMap<>();

        for (ItemType key : total.keySet())
        {
            ItemType k = checkNbt ? key : new ItemType(key.getStack(), false, false);

            if (missing.containsKey(k))
            {
                found.addTo(k, total.getLong(key));
                inShulker.merge(k, nested.getLong(key) > 0L, Boolean::logicalOr);
            }
        }

        List<Line> lines = new ArrayList<>();
        found.forEach((k, n) -> lines.add(new Line(k, n, inShulker.get(k))));
        lines.sort((a, b) -> Long.compare(b.count, a.count));
        return lines;
    }
}
