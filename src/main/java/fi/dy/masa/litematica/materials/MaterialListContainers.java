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
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.text.TextFormatting;
import fi.dy.masa.malilib.util.StringUtils;
import fi.dy.masa.malilib.util.data.ItemType;
import fi.dy.masa.malilib.util.game.wrap.GameUtils;
import fi.dy.masa.litematica.schematic.ISchematic;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;

/**
 * A material list of the items stored inside the containers of a schematic
 */
public class MaterialListContainers extends MaterialListBase
{
    private final ISchematic schematic;
    private final Supplier<Collection<String>> regions;
    private final Supplier<String> name;
    private final Predicate<String> includeEntities;
    @Nullable private final SchematicPlacement placement;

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
        return StringUtils.translate("litematica.title.hud.container_material_list");
    }

    @Override
    public void reCreateMaterialList()
    {
        Object2LongOpenHashMap<ItemType> counts = ContainerItemCounter.countSchematic(this.schematic, this.regions.get(),
                                                                                     this.includeEntities);
        EntityPlayer player = GameUtils.getClientPlayer();
        Object2LongOpenHashMap<ItemType> available = player != null ? ContainerItemCounter.countInventory(player.inventory)
                                                                    : new Object2LongOpenHashMap<>();
        List<MaterialListEntry> list = new ArrayList<>();

        for (ItemType type : counts.keySet())
        {
            ItemStack stack = type.getStack();
            list.add(new MaterialListEntry(stack, counts.getLong(type), available.getLong(type), getItemDisplayName(stack)));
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
