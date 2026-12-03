package fi.dy.masa.litematica.materials;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import fi.dy.masa.malilib.overlay.message.MessageDispatcher;
import fi.dy.masa.malilib.util.StringUtils;
import fi.dy.masa.malilib.util.data.ItemType;
import fi.dy.masa.malilib.util.game.wrap.GameUtils;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.network.ContainerContentsFetcher;
import fi.dy.masa.litematica.network.ContainerContentsTarget;
import fi.dy.masa.litematica.schematic.verifier.ContainerContentsComparator;

/** Finds the containers that hold the items a material list still misses */
public class MaterialFinder implements ContainerContentsTarget
{
    public static final MaterialFinder INSTANCE = new MaterialFinder();

    private final LongOpenHashSet tracked = new LongOpenHashSet();
    private final LongOpenHashSet pending = new LongOpenHashSet();
    private final Long2ObjectOpenHashMap<List<Line>> markers = new Long2ObjectOpenHashMap<>();
    private Map<ItemType, Long> missing = new HashMap<>();
    private boolean checkNbt;
    private boolean missingFixed;
    private final Set<ItemType> selection = new HashSet<>();
    private boolean contentsUnavailable;

    MaterialFinder()
    {
    }

    /** Reads the items the shown material list HUD still misses. Returns false if no such HUD is shown. */
    private boolean readHudMissing()
    {
        if (this.missingFixed)
        {
            return true;
        }

        if (this.selection.isEmpty() == false)
        {
            this.missing = new HashMap<>();
            this.selection.forEach(t -> this.missing.put(t, Long.MAX_VALUE));
            this.checkNbt = false;
            return true;
        }

        MaterialListBase list = DataManager.getContainerMaterialList();
        boolean nbt = true;

        if (list == null || list.getHudRenderer().getShouldRenderCustom() == false)
        {
            list = DataManager.getMaterialList();
            nbt = false;
        }

        this.missing = new HashMap<>();

        if (list != null && list.getHudRenderer().getShouldRenderCustom())
        {
            this.checkNbt = nbt;

            for (MaterialListEntry e : list.getMissingMaterials(false))
            {
                long n = list.getMultipliedMissingCount(e) - e.getAvailableCount();

                if (n > 0L)
                {
                    this.missing.put(e.getItemType(), n);
                }
            }
        }

        return this.missing.isEmpty() == false;
    }

    /** The key ignores NBT and count; the stack is copied because ItemType would keep the caller's one */
    /** Tells whether a stack is (or, for a shulker box, holds) one of the items the finder looks for. Reads the set once. */
    public java.util.function.Predicate<ItemStack> wantedMatcher()
    {
        if (this.readHudMissing() == false)
        {
            return stack -> false;
        }

        Map<ItemType, Long> wanted = this.missing;
        boolean nbt = this.checkNbt;

        return stack -> {
            if (stack.isEmpty())
            {
                return false;
            }

            NBTTagCompound tag = new NBTTagCompound();
            net.minecraft.nbt.NBTTagList items = new net.minecraft.nbt.NBTTagList();
            items.appendTag(stack.writeToNBT(new NBTTagCompound()));
            tag.setTag("Items", items);
            return match(wanted, nbt, tag).isEmpty() == false;
        };
    }

    public static ItemType selectionKey(ItemStack stack)
    {
        ItemStack copy = stack.copy();
        copy.setCount(1);
        return new ItemType(copy, false, false);
    }

    /** Returns true if the stack is selected afterwards */
    public boolean toggleSelected(ItemStack stack)
    {
        ItemType key = selectionKey(stack);
        return this.selection.remove(key) == false && this.selection.add(key);
    }

    public boolean isSelected(ItemStack stack)
    {
        return this.selection.contains(selectionKey(stack));
    }

    public void addSelected(ItemStack stack)
    {
        if (stack.isEmpty() == false)
        {
            this.selection.add(selectionKey(stack));
        }
    }

    public void clearSelection()
    {
        this.selection.clear();
    }

    public boolean hasSelection()
    {
        return this.selection.isEmpty() == false;
    }

    public static List<ItemStack> filter(List<ItemStack> all, String query)
    {
        String q = query.toLowerCase(Locale.ROOT);
        List<ItemStack> result = new ArrayList<>();

        for (ItemStack s : all)
        {
            if (q.isEmpty() || s.getDisplayName().toLowerCase(Locale.ROOT).contains(q))
            {
                result.add(s);
            }
        }

        return result;
    }

    public void scan(World world, double x, double y, double z, int radius)
    {
        this.clear();

        if (this.readHudMissing() == false)
        {
            this.message(false, "litematica.message.material_finder.nothing_missing");
            return;
        }

        Long2ObjectOpenHashMap<List<BlockPos>> perChunk = new Long2ObjectOpenHashMap<>();
        double maxDist = (double) radius * radius;

        for (TileEntity te : new ArrayList<>(world.loadedTileEntityList))
        {
            BlockPos pos = te.getPos();

            if (te.getDistanceSq(x, y, z) <= maxDist &&
                ContainerContentsComparator.isCheckedContainer(te.writeToNBT(new NBTTagCompound())))
            {
                this.tracked.add(pos.toLong());
                this.pending.add(pos.toLong());
                perChunk.computeIfAbsent(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4), k -> new ArrayList<>()).add(pos);
            }
        }

        perChunk.values().forEach(positions -> ContainerContentsFetcher.INSTANCE.queue(this, positions));
    }

    public void clear()
    {
        this.tracked.clear();
        this.pending.clear();
        this.markers.clear();
        this.contentsUnavailable = false;
    }

    public Long2ObjectOpenHashMap<List<Line>> getMarkers()
    {
        return this.markers;
    }

    public int getPendingCount()
    {
        return this.pending.size();
    }

    public boolean isContentsUnavailable()
    {
        return this.contentsUnavailable;
    }

    @Override
    public void setFoundContents(long posLong, @Nullable NBTTagCompound found)
    {
        if (this.tracked.contains(posLong) == false)
        {
            return;
        }

        if (found == null)
        {
            // An unread container keeps whatever marker it had
            this.pending.add(posLong);
            return;
        }

        this.pending.remove(posLong);
        this.readHudMissing();
        List<Line> lines = match(this.missing, this.checkNbt, found);

        if (lines.isEmpty())
        {
            this.markers.remove(posLong);
        }
        else
        {
            this.markers.put(posLong, lines);
        }
    }

    @Override
    public void setContentsUnavailable(boolean unavailable)
    {
        boolean first = unavailable && this.contentsUnavailable == false;
        this.contentsUnavailable = unavailable;

        if (unavailable)
        {
            this.pending.clear();
        }

        if (first)
        {
            this.message(true, "litematica.message.material_finder.unavailable");
        }
    }

    @Override
    public boolean isExpectedContainer(long posLong)
    {
        return this.tracked.contains(posLong);
    }

    /** No message without a player, which also keeps the headless checks quiet */
    private void message(boolean warning, String key)
    {
        EntityPlayer player = GameUtils.getClientPlayer();

        if (player != null)
        {
            (warning ? MessageDispatcher.warning() : MessageDispatcher.generic()).translate(key);
        }
    }

    void setMissingForTest(Map<ItemType, Long> missing, boolean checkNbt)
    {
        this.missing = missing;
        this.checkNbt = checkNbt;
        this.missingFixed = true;
    }

    void trackForTest(long posLong)
    {
        this.tracked.add(posLong);
        this.pending.add(posLong);
    }

    /** The marker text: the three most numerous items, then how many more there are */
    public static List<String> textLines(List<Line> lines)
    {
        List<String> text = new ArrayList<>();

        for (int i = 0; i < Math.min(3, lines.size()); ++i)
        {
            Line line = lines.get(i);
            String s = line.type.getStack().getDisplayName() + " x" + line.count;
            text.add(line.inShulker ? s + " " + StringUtils.translate("litematica.label.material_finder.in_shulker") : s);
        }

        if (lines.size() > 3)
        {
            text.add(StringUtils.translate("litematica.label.material_finder.more", lines.size() - 3));
        }

        return text;
    }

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
        Map<ItemType, Boolean> inShulker = new HashMap<>();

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
