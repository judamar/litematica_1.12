package fi.dy.masa.litematica.materials;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import com.google.common.collect.ImmutableList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityMinecartContainer;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.text.TextFormatting;
import fi.dy.masa.malilib.util.StringUtils;
import fi.dy.masa.litematica.selection.SelectionBox;
import fi.dy.masa.malilib.util.data.ItemType;
import fi.dy.masa.malilib.util.game.wrap.GameUtils;
import fi.dy.masa.litematica.network.ContainerContentsFetcher;
import fi.dy.masa.litematica.network.ContainerContentsTarget;
import fi.dy.masa.litematica.schematic.ISchematic;
import fi.dy.masa.litematica.schematic.verifier.ContainerContentsComparator;
import fi.dy.masa.litematica.world.SchematicWorldHandler;
import fi.dy.masa.litematica.world.WorldSchematic;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.schematic.placement.SubRegionPlacement.RequiredEnabled;

/**
 * A material list of the items stored inside the containers of a schematic
 */
public class MaterialListContainers extends MaterialListBase implements ContainerContentsTarget
{
    private final ISchematic schematic;
    private final Supplier<Collection<String>> regions;
    private final Supplier<String> name;
    private final Predicate<String> includeEntities;
    @Nullable private final SchematicPlacement placement;
    private final Long2ObjectOpenHashMap<NBTTagCompound> expected = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<Object2LongOpenHashMap<ItemType>> placedByPos = new Long2ObjectOpenHashMap<>();
    private Object2LongOpenHashMap<ItemType> counts = new Object2LongOpenHashMap<>();
    private final LongOpenHashSet cartKeys = new LongOpenHashSet();
    private final LongOpenHashSet pendingContainers = new LongOpenHashSet();
    private boolean contentsUnavailable;

    public MaterialListContainers(ISchematic schematic, Collection<String> regions)
    {
        ImmutableList<String> regionsCopy = ImmutableList.copyOf(regions);

        this.schematic = schematic;
        this.regions = () -> regionsCopy;
        this.name = () -> schematic.getMetadata().getName();
        this.includeEntities = (region) -> true;
        this.placement = null;
        this.reCreateMaterialList();
    }

    public MaterialListContainers(SchematicPlacement placement)
    {
        this.schematic = placement.getSchematic();
        this.regions = () -> placement.getEnabledRelativeSubRegionPlacements().keySet();
        this.name = placement::getName;
        // The same conditions as when pasting the placement
        this.includeEntities = (region) -> placement.ignoreEntities() == false &&
                                           placement.getRelativeSubRegionPlacement(region).ignoreEntities() == false;
        this.placement = placement;
        this.reCreateMaterialList();
    }

    @Override
    public boolean isForPlacement()
    {
        return this.placement != null;
    }

    @Nullable
    public SchematicPlacement getPlacement()
    {
        return this.placement;
    }

    /**
     * The names can be very long because of the enchantments,
     * so they are limited to not push the item counts out of view.
     */
    @Override
    public int getNameWidth(int nameWidth, int availableWidth)
    {
        return Math.min(nameWidth, Math.max(40, availableWidth));
    }

    @Override
    public String getName()
    {
        return this.name.get();
    }

    @Override
    public String getTitle()
    {
        return StringUtils.translate("litematica.title.screen.container_material_list", this.getName());
    }

    @Override
    public String getHudTitle()
    {
        String title = StringUtils.translate("litematica.title.hud.container_material_list");

        if (this.contentsUnavailable)
        {
            return title + StringUtils.translate("litematica.title.hud.container_material_list.unavailable");
        }

        return this.pendingContainers.isEmpty() ? title :
               title + StringUtils.translate("litematica.title.hud.container_material_list.pending", this.pendingContainers.size());
    }

    @Override
    public void reCreateMaterialList()
    {
        this.counts = ContainerItemCounter.countSchematic(this.schematic, this.regions.get(), this.includeEntities);
        this.expected.clear();
        this.placedByPos.clear();
        this.pendingContainers.clear();
        this.cartKeys.clear();

        if (this.placement != null)
        {
            this.requestWorldContents();
        }

        this.rebuildEntries();
    }

    /** shortcut: only containers in chunks loaded in the schematic world are discounted; upgrade by transforming region-relative positions if needed. */
    private void requestWorldContents()
    {
        WorldSchematic world = SchematicWorldHandler.getSchematicWorld();

        if (world == null)
        {
            return;
        }

        Long2ObjectOpenHashMap<List<BlockPos>> perChunk = new Long2ObjectOpenHashMap<>();

        for (TileEntity te : new ArrayList<>(world.loadedTileEntityList))
        {
            BlockPos pos = te.getPos();
            NBTTagCompound tag = te.writeToNBT(new NBTTagCompound());

            if (ContainerContentsComparator.isCheckedContainer(tag) && this.isInPlacement(pos))
            {
                this.expected.put(pos.toLong(), tag);
                this.pendingContainers.add(pos.toLong());
                perChunk.computeIfAbsent(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4), k -> new ArrayList<>()).add(pos);
            }
        }

        // shortcut: two carts in one block share a key, the last one wins; upgrade by keying on the entity UUID.
        for (Entity entity : new ArrayList<>(world.loadedEntityList))
        {
            BlockPos pos = new BlockPos(entity);

            if (entity instanceof EntityMinecartContainer && this.isInPlacement(pos))
            {
                this.expected.put(pos.toLong(), entity.writeToNBT(new NBTTagCompound()));
                this.cartKeys.add(pos.toLong());
            }
        }

        perChunk.values().forEach(positions -> ContainerContentsFetcher.INSTANCE.queue(this, positions));
    }

    private boolean isInPlacement(BlockPos pos)
    {
        for (SelectionBox box : this.placement.getSubRegionBoxes(RequiredEnabled.PLACEMENT_ENABLED).values())
        {
            BlockPos p1 = box.getPos1();
            BlockPos p2 = box.getPos2();

            if (p1 != null && p2 != null &&
                pos.getX() >= Math.min(p1.getX(), p2.getX()) && pos.getX() <= Math.max(p1.getX(), p2.getX()) &&
                pos.getY() >= Math.min(p1.getY(), p2.getY()) && pos.getY() <= Math.max(p1.getY(), p2.getY()) &&
                pos.getZ() >= Math.min(p1.getZ(), p2.getZ()) && pos.getZ() <= Math.max(p1.getZ(), p2.getZ()))
            {
                return true;
            }
        }

        return false;
    }

    @Override
    public void setFoundContents(long posLong, @Nullable NBTTagCompound found)
    {
        NBTTagCompound expectedTag = this.expected.get(posLong);

        if (expectedTag == null)
        {
            return;
        }

        if (found == null)
        {
            this.placedByPos.remove(posLong);
            this.pendingContainers.add(posLong);
        }
        else
        {
            this.pendingContainers.remove(posLong);
            this.placedByPos.put(posLong, ContainerItemCounter.placedItems(expectedTag, found));
        }

        // Not reCreateMaterialList(), that would request the contents again
        this.rebuildEntries();
    }

    /** Reads the cart inventory that the client has after its GUI was closed, and matches it to the schematic cart */
    public void onCartClosed(EntityMinecartContainer cart)
    {
        WorldSchematic world = SchematicWorldHandler.getSchematicWorld();
        EntityMinecartContainer schematicCart = world != null ? ContainerContentsFetcher.findSchematicCart(cart, world) : null;

        if (schematicCart != null)
        {
            this.setFoundContents(new BlockPos(schematicCart).toLong(), ContainerContentsFetcher.cartContents(cart));
        }
    }

    @Override
    public void setContentsUnavailable(boolean unavailable)
    {
        this.contentsUnavailable = unavailable;
        this.rebuildEntries(); // refreshes the screen label and the HUD
    }

    public boolean isContentsUnavailable()
    {
        return this.contentsUnavailable;
    }

    public int getPendingContentsCount()
    {
        return this.pendingContainers.size();
    }

    @Override
    public boolean isExpectedContainer(long posLong)
    {
        // The carts are not read from the world by position
        return this.expected.containsKey(posLong) && this.cartKeys.contains(posLong) == false;
    }

    void setExpectedForTest(long posLong, NBTTagCompound tag)
    {
        this.expected.put(posLong, tag);
        this.pendingContainers.add(posLong);
    }

    private void rebuildEntries()
    {
        Object2LongOpenHashMap<ItemType> placed = new Object2LongOpenHashMap<>();
        this.placedByPos.values().forEach(map -> map.forEach(placed::addTo));
        EntityPlayer player = GameUtils.getClientPlayer();
        Object2LongOpenHashMap<ItemType> available = player != null ? ContainerItemCounter.countInventory(player.inventory)
                                                                    : new Object2LongOpenHashMap<>();
        List<MaterialListEntry> list = new ArrayList<>();

        for (ItemType type : this.counts.keySet())
        {
            ItemStack stack = type.getStack();
            long total = this.counts.getLong(type);
            long missing = Math.max(0L, total - placed.getLong(type));
            list.add(new MaterialListEntry(stack, total, missing, available.getLong(type), getItemDisplayName(stack)));
        }

        this.setMaterialListEntries(list);
    }

    @Override
    public void updateAvailableCounts(EntityPlayer player)
    {
        Object2LongOpenHashMap<ItemType> available = ContainerItemCounter.countInventory(player.inventory);

        for (MaterialListEntry entry : this.materialListAll)
        {
            entry.setCountAvailable(available.getLong(entry.getItemType()));
        }
    }

    public static String getItemDisplayName(ItemStack stack)
    {
        String originalName = stack.getItem().getItemStackDisplayName(stack);
        String name = stack.hasDisplayName() ?
                StringUtils.translate("litematica.label.container_material_list.renamed", stack.getDisplayName(), originalName) :
                StringUtils.translate("litematica.label.container_material_list.normal", originalName);
        StringJoiner enchantments = new StringJoiner(", ", " {", "}").setEmptyValue("");

        for (Map.Entry<Enchantment, Integer> entry : EnchantmentHelper.getEnchantments(stack).entrySet())
        {
            // Enchantments with an unknown ID are null
            if (entry.getKey() != null)
            {
                enchantments.add(entry.getKey().getTranslatedName(entry.getValue()));
            }
        }

        // The formatting codes would show up as text in the list, and affect the rest of the line in the HUD
        return TextFormatting.getTextWithoutFormattingCodes(name + enchantments);
    }
}
