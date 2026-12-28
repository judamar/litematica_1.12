package fi.dy.masa.litematica.materials;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiShulkerBox;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import fi.dy.masa.malilib.overlay.message.MessageDispatcher;
import fi.dy.masa.malilib.util.data.ItemType;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.config.Hotkeys;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.render.ContainerGhostItemRenderer;

/** Keeps the material list current for the material collecting */
public class MaterialCollector
{
    public static final MaterialCollector INSTANCE = new MaterialCollector();

    private List<Object> lastLayers;
    private int countDelay;
    private GuiContainer gui;
    /** The list being collected for, null while not collecting */
    private MaterialListBase active;
    private boolean automatic;
    private int waitTicks;
    private int stacksLeft;
    private Map<ItemType, Long> startNeed;

    MaterialCollector()
    {
    }

    public void onTick(Minecraft mc)
    {
        if (mc.player == null)
        {
            return;
        }

        MaterialListBase materialList = DataManager.getMaterialList();

        if (mc.currentScreen == null && materialList instanceof MaterialListPlacement)
        {
            MaterialListPlacement list = (MaterialListPlacement) materialList;

            // shortcut: counts in one tick, spread it over ticks if All Below on a huge schematic stutters
            if (this.isCountDue(list.getLayers(), list.isCountedForCurrentLayers(), list.getHideAvailable()) && list.recount())
            {
                this.countDelay = 200;
            }
        }

        GuiContainer current = isSupported(mc.currentScreen) ? (GuiContainer) mc.currentScreen : null;

        if (current != this.gui)
        {
            this.gui = current;
            this.active = null;
            this.waitTicks = current != null && Configs.Generic.MATERIAL_AUTO_COLLECT.getBooleanValue() ? 10 : 0;
        }

        if (this.active != null)
        {
            this.step(mc);
        }
        // The server sends the contents right after the open packet, so an item that appears later was put there by the player
        else if (this.waitTicks > 0)
        {
            --this.waitTicks;

            for (Slot slot : this.gui.inventorySlots.inventorySlots)
            {
                if ((slot.inventory instanceof InventoryPlayer) == false && slot.getStack().isEmpty() == false)
                {
                    this.start(true);
                    break;
                }
            }
        }
    }

    public static boolean isSupported(GuiScreen gui)
    {
        return gui instanceof GuiChest || gui instanceof GuiShulkerBox;
    }

    public boolean isCollecting()
    {
        return this.active != null;
    }

    public void start(boolean automatic)
    {
        Minecraft mc = Minecraft.getMinecraft();
        this.waitTicks = 0;

        if (this.gui == null || this.isCollecting() || mc.player.isSpectator() ||
            ContainerGhostItemRenderer.isClicking() || mc.player.inventory.getItemStack().isEmpty() == false)
        {
            return;
        }

        MaterialListBase list = DataManager.getMaterialList();

        if (list == null)
        {
            MessageDispatcher.warning().translate("litematica.message.material_collect.no_list",
                                                  Hotkeys.OPEN_MATERIAL_LIST_SCREEN.getKeyBind().getKeysDisplayString());
            return;
        }

        if (list instanceof MaterialListPlacement)
        {
            MaterialListPlacement placementList = (MaterialListPlacement) list;

            if (mayCollect(placementList.isCountedForCurrentLayers(), placementList.getHideAvailable(), placementList::recount) == false)
            {
                MessageDispatcher.warning().translate("litematica.message.material_collect.not_counted");
                return;
            }
        }

        this.startNeed = readNeed(list);
        this.stacksLeft = 0;

        for (Slot slot : this.gui.inventorySlots.inventorySlots)
        {
            this.stacksLeft += (slot.inventory instanceof InventoryPlayer) ? 0 : 2;
        }

        this.automatic = automatic;
        this.active = list;
    }

    private static Map<ItemType, Long> readNeed(MaterialListBase list)
    {
        // Updates the available counts, filters, and keeps the HUD sorted
        list.getHudRenderer().refreshList(-1L);
        Map<ItemType, Long> need = new LinkedHashMap<>();

        for (MaterialListEntry entry : list.getMissingMaterials(false))
        {
            need.put(new ItemType(entry.getStack(), false, true), list.getMultipliedMissingCount(entry) - entry.getAvailableCount());
        }

        return need;
    }

    /** Queues the clicks for the next stack, or ends the run */
    private void step(Minecraft mc)
    {
        if (ContainerGhostItemRenderer.isClicking())
        {
            return;
        }

        Map<ItemType, Long> need = readNeed(this.active);
        Map<Integer, ItemStack> container = new LinkedHashMap<>();
        Map<Integer, ItemStack> player = new LinkedHashMap<>();

        for (Slot slot : this.gui.inventorySlots.inventorySlots)
        {
            (slot.inventory instanceof InventoryPlayer ? player : container).put(slot.slotNumber, slot.getStack());
        }

        // Bounded, in case the contents keep changing or the server rejects the clicks
        boolean canClick = mc.player.inventory.getItemStack().isEmpty() && this.stacksLeft-- > 0;

        if (canClick)
        {
            List<int[]> clicks = MaterialCollectPlanner.planNext(need, container, player);

            if (clicks.isEmpty() == false)
            {
                ContainerGhostItemRenderer.queueClicks(this.gui, clicks);
                return;
            }
        }

        this.active = null;
        Map<ItemType, Long> left = MaterialCollectPlanner.leftIn(need, container.values());
        Map<ItemType, Long> collected = MaterialCollectPlanner.difference(this.startNeed, need);

        if (canClick && left.isEmpty() == false)
        {
            MessageDispatcher.warning().translate("litematica.message.material_collect.inventory_full", MaterialCollectPlanner.summary(left));
        }
        else if (collected.isEmpty() == false)
        {
            MessageDispatcher.generic().translate("litematica.message.material_collect.collected", MaterialCollectPlanner.summary(collected));
        }
        else if (this.automatic == false)
        {
            MessageDispatcher.generic().translate("litematica.message.material_collect.nothing");
        }
    }

    boolean isCountDue(List<Object> layers, boolean counted, boolean hideAvailable)
    {
        if (layers.equals(this.lastLayers) == false)
        {
            this.lastLayers = layers;
            this.countDelay = 10;
        }

        if (--this.countDelay > 0)
        {
            return false;
        }

        this.countDelay = counted ? 200 : 20;
        // Hide Available drops gathered items from the list, a new count would bring them back
        return counted == false || (hideAvailable == false && layers.isEmpty() == false);
    }

    static boolean mayCollect(boolean counted, boolean hideAvailable, BooleanSupplier recount)
    {
        if (counted && hideAvailable)
        {
            return true;
        }

        return recount.getAsBoolean() || counted;
    }
}
