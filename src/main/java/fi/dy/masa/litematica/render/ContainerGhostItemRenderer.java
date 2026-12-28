package fi.dy.masa.litematica.render;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiDispenser;
import net.minecraft.client.gui.GuiHopper;
import net.minecraft.client.gui.inventory.GuiShulkerBox;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityMinecartContainer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.ClickType;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import fi.dy.masa.malilib.util.data.ItemType;
import fi.dy.masa.malilib.util.inventory.InventoryScreenUtils;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.materials.MaterialCollectPlanner;
import fi.dy.masa.litematica.materials.MaterialCollector;
import fi.dy.masa.litematica.network.ContainerContentsFetcher;
import fi.dy.masa.litematica.schematic.verifier.ContainerContentsComparator;
import fi.dy.masa.litematica.world.SchematicWorldHandler;
import fi.dy.masa.litematica.world.WorldSchematic;

/** Shows the items that the schematic container has in an opened container GUI */
public class ContainerGhostItemRenderer
{
    private static final int MISSING_FILL = 0x90FFD700;
    private static final int FINDER_FILL = 0xB030FF30;
    private static final int PARTIAL_FILL = 0x9000A0FF;
    private static int buttonX, buttonY, buttonW;
    private static int fillX, fillW;
    private static int collectX, collectW;
    private static boolean collectVisible;
    private static TreeMap<Integer, ItemStack> lastExpected = new TreeMap<>();
    private static final ArrayDeque<int[]> clickQueue = new ArrayDeque<>();
    private static int fillWindowId;
    /** What is left to fill, empty while not filling */
    private static TreeMap<Integer, ItemStack> fillExpected = new TreeMap<>();
    private static int fillStacksLeft;
    private static int cursorCheckTicks;
    private static boolean buttonVisible;
    private static ItemStack hoveredGhost = ItemStack.EMPTY;
    private static final int DIFFERENT_FILL = 0x80FF0000;

    public static void render(GuiContainer gui, int mouseX, int mouseY)
    {
        hoveredGhost = ItemStack.EMPTY;
        BlockPos pos = ContainerContentsFetcher.INSTANCE.getOpenedContainerPos();
        WorldSchematic world = SchematicWorldHandler.getSchematicWorld();

        // The inventory screen is a GuiContainer too, and the container block that the player looks at is not its container
        buttonVisible = false;

        Entity cart = ContainerContentsFetcher.INSTANCE.getOpenedEntity();

        if ((pos == null && (cart == null || cart.isDead)) || world == null ||
            (gui instanceof GuiChest || gui instanceof GuiHopper || gui instanceof GuiDispenser || gui instanceof GuiShulkerBox) == false)
        {
            return;
        }

        int containerSlots = 0;

        for (Slot slot : gui.inventorySlots.inventorySlots)
        {
            if ((slot.inventory instanceof InventoryPlayer) == false)
            {
                ++containerSlots;
            }
        }

        TreeMap<Integer, ItemStack> expected = pos != null ? slotsForGui(containerSlots, pos, p -> {
            TileEntity te = world.getTileEntity(p);
            return te != null ? te.writeToNBT(new NBTTagCompound()) : null;
        }, p -> world.getBlockState(p).getBlock()) : cartSlots(containerSlots, cart, world);

        if (expected.isEmpty())
        {
            return;
        }

        Minecraft mc = Minecraft.getMinecraft();
        int guiX = InventoryScreenUtils.getGuiPosX(gui);
        int guiY = InventoryScreenUtils.getGuiPosY(gui);
        boolean enabled = Configs.InfoOverlays.CONTAINER_GHOST_ITEMS.getBooleanValue();
        String label = enabled ? "Ghosts: \u00a7aON" : "Ghosts: \u00a7cOFF";
        buttonW = mc.fontRenderer.getStringWidth(label) + 6;
        buttonX = guiX + InventoryScreenUtils.getGuiSizeX(gui) - buttonW;
        buttonY = guiY - 13;
        buttonVisible = true;
        lastExpected = expected;
        Gui.drawRect(buttonX, buttonY, buttonX + buttonW, buttonY + 12, 0xC0000000);
        mc.fontRenderer.drawStringWithShadow(label, buttonX + 3, buttonY + 2, 0xFFFFFFFF);
        fillW = mc.fontRenderer.getStringWidth("Fill") + 6;
        fillX = buttonX - fillW - 2;
        Gui.drawRect(fillX, buttonY, fillX + fillW, buttonY + 12, 0xC0000000);
        mc.fontRenderer.drawStringWithShadow("Fill", fillX + 3, buttonY + 2, 0xFFFFFFFF);

        if (enabled == false)
        {
            GlStateManager.color(1f, 1f, 1f, 1f);
            return;
        }

        for (Slot slot : gui.inventorySlots.inventorySlots)
        {
            if (slot.inventory instanceof InventoryPlayer)
            {
                continue;
            }

            ItemStack wanted = expected.get(slot.slotNumber);
            ItemStack real = slot.getStack();
            int x = guiX + slot.xPos;
            int y = guiY + slot.yPos;

            boolean sameType = wanted != null && real.isEmpty() == false &&
                               new ItemType(wanted, false, true).equals(new ItemType(real, false, true));

            if (wanted != null && real.isEmpty())
            {
                // Drawn before the item, so it is a background colour behind the ghost
                Gui.drawRect(x, y, x + 16, y + 16, MISSING_FILL);
                RenderHelper.enableGUIStandardItemLighting();
                mc.getRenderItem().renderItemAndEffectIntoGUI(wanted, x, y);
                mc.getRenderItem().renderItemOverlays(mc.fontRenderer, wanted, x, y);
                RenderHelper.disableStandardItemLighting();
                GlStateManager.disableLighting();

                if (mouseX >= x && mouseX < x + 16 && mouseY >= y && mouseY < y + 16)
                {
                    hoveredGhost = wanted;
                }
            }
            else if (sameType && real.getCount() < wanted.getCount())
            {
                Gui.drawRect(x, y, x + 16, y + 16, PARTIAL_FILL);
            }
            else if ((wanted == null) != real.isEmpty() || (wanted != null && (sameType == false || real.getCount() != wanted.getCount())))
            {
                Gui.drawRect(x, y, x + 16, y + 16, DIFFERENT_FILL);
            }
        }

        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    public static void renderCollectButton(GuiContainer gui)
    {
        collectVisible = MaterialCollector.isSupported(gui) && DataManager.getMaterialList() != null;

        if (collectVisible == false)
        {
            return;
        }

        Minecraft mc = Minecraft.getMinecraft();
        collectW = mc.fontRenderer.getStringWidth("Collect") + 6;
        collectX = (buttonVisible ? fillX - 2 : InventoryScreenUtils.getGuiPosX(gui) + InventoryScreenUtils.getGuiSizeX(gui)) - collectW;
        buttonY = InventoryScreenUtils.getGuiPosY(gui) - 13;
        Gui.drawRect(collectX, buttonY, collectX + collectW, buttonY + 12, 0xC0000000);
        mc.fontRenderer.drawStringWithShadow("Collect", collectX + 3, buttonY + 2, 0xFFFFFFFF);
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    /** Marks the slots holding what the active Material Finder looks for, loose or inside a shulker box. */
    public static void renderFinderHighlights(GuiContainer gui)
    {
        if (Configs.InfoOverlays.MATERIAL_FINDER.getBooleanValue() == false)
        {
            return;
        }

        java.util.function.Predicate<ItemStack> wanted = fi.dy.masa.litematica.materials.MaterialFinder.INSTANCE.wantedMatcher();
        int guiX = InventoryScreenUtils.getGuiPosX(gui);
        int guiY = InventoryScreenUtils.getGuiPosY(gui);

        for (Slot slot : gui.inventorySlots.inventorySlots)
        {
            if ((slot.inventory instanceof InventoryPlayer) == false && wanted.test(slot.getStack()))
            {
                int x = guiX + slot.xPos;
                int y = guiY + slot.yPos;
                Gui.drawRect(x - 1, y - 1, x + 17, y + 17, FINDER_FILL);
            }
        }

        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    /** Shows the name of the ghost item under the mouse; called after the screen is drawn. */
    public static void renderTooltip(GuiContainer gui, int mouseX, int mouseY)
    {
        if (hoveredGhost.isEmpty() == false)
        {
            Minecraft mc = Minecraft.getMinecraft();
            java.util.List<String> lines = hoveredGhost.getTooltip(mc.player, net.minecraft.client.util.ITooltipFlag.TooltipFlags.NORMAL);
            lines.add(net.minecraft.util.text.TextFormatting.GRAY + "Expected x" + hoveredGhost.getCount());
            gui.drawHoveringText(lines, mouseX, mouseY);
        }
    }

    /** Toggles the ghost items when the on-screen button is clicked. Returns true if the click was used. */
    public static boolean onMouseClicked(GuiContainer gui, int mouseX, int mouseY)
    {
        if (collectVisible && mouseX >= collectX && mouseX < collectX + collectW && mouseY >= buttonY && mouseY < buttonY + 12)
        {
            MaterialCollector.INSTANCE.start(false);
            return true;
        }

        if (buttonVisible && mouseX >= fillX && mouseX < fillX + fillW && mouseY >= buttonY && mouseY < buttonY + 12)
        {
            startFill(gui);
            return true;
        }

        if (buttonVisible && mouseX >= buttonX && mouseX < buttonX + buttonW && mouseY >= buttonY && mouseY < buttonY + 12)
        {
            Configs.InfoOverlays.CONTAINER_GHOST_ITEMS.toggleBooleanValue();
            return true;
        }

        return false;
    }

    private static TreeMap<Integer, ItemStack> cartSlots(int containerSlotCount, Entity cart, WorldSchematic world)
    {
        EntityMinecartContainer schematicCart = ContainerContentsFetcher.findSchematicCart(cart, world);

        if (schematicCart != null && schematicCart.getSizeInventory() == containerSlotCount)
        {
            return ContainerContentsComparator.readSlots(schematicCart.writeToNBT(new NBTTagCompound()));
        }

        return new TreeMap<>();
    }

    private static void startFill(GuiContainer gui)
    {
        Minecraft mc = Minecraft.getMinecraft();

        if (mc.player.inventory.getItemStack().isEmpty() == false || isClicking() ||
            MaterialCollector.INSTANCE.isCollecting())
        {
            return;
        }

        fillWindowId = gui.inventorySlots.windowId;
        fillExpected = new TreeMap<>(lastExpected);
        // Every stack either completes a container slot or uses up a player slot
        fillStacksLeft = lastExpected.size() + 36;
    }

    /** Plans from the real contents every time, because hoppers or a rejected click can change them during the fill */
    private static void fillNext(GuiContainer gui)
    {
        List<ItemStack> container = new ArrayList<>();

        for (Slot slot : gui.inventorySlots.inventorySlots)
        {
            if ((slot.inventory instanceof InventoryPlayer) == false)
            {
                while (container.size() <= slot.slotNumber)
                {
                    container.add(ItemStack.EMPTY);
                }

                container.set(slot.slotNumber, slot.getStack());
            }
        }

        List<int[]> clicks = fillStacksLeft-- > 0 ? ContainerFillPlanner.planNext(fillExpected, container, playerSlots(gui)) : new ArrayList<>();

        if (clicks.isEmpty())
        {
            fillExpected.clear();
            return;
        }

        // Do not go back to earlier slots, a hopper that moves its items on would never be full
        fillExpected.headMap(clicks.get(1)[0]).clear();
        queueClicks(gui, clicks);
    }

    private static Map<Integer, ItemStack> playerSlots(GuiContainer gui)
    {
        Map<Integer, ItemStack> main = new LinkedHashMap<>();
        Map<Integer, ItemStack> hotbar = new LinkedHashMap<>();
        // The player slots come last in these containers, the main inventory first and the hotbar as the final 9
        int playerSlotCount = 0;

        for (Slot slot : gui.inventorySlots.inventorySlots)
        {
            playerSlotCount += slot.inventory instanceof InventoryPlayer ? 1 : 0;
        }

        int playerSeen = 0;

        for (Slot slot : gui.inventorySlots.inventorySlots)
        {
            if (slot.inventory instanceof InventoryPlayer)
            {
                (playerSeen++ < playerSlotCount - 9 ? main : hotbar).put(slot.slotNumber, slot.getStack());
            }
        }

        main.putAll(hotbar);
        return main;
    }

    public static void queueClicks(GuiContainer gui, List<int[]> clicks)
    {
        fillWindowId = gui.inventorySlots.windowId;
        clickQueue.addAll(clicks);
    }

    public static boolean isClicking()
    {
        return clickQueue.isEmpty() == false || fillExpected.isEmpty() == false;
    }

    /** While true, the player's own clicks would use or drop the stack that is being moved */
    public static boolean isBusy()
    {
        return isClicking() || cursorCheckTicks > 0 || MaterialCollector.INSTANCE.isCollecting();
    }

    /** The server drops what is on the cursor when the container is closed, so it is put away first */
    public static void onContainerClosing(Minecraft mc)
    {
        if (isBusy() == false || (mc.currentScreen instanceof GuiContainer) == false || mc.player.openContainer.windowId != fillWindowId)
        {
            return;
        }

        clickQueue.clear();
        fillExpected.clear();

        // More than one click if it only fits on several partial stacks
        for (int i = 0; i < 64 && mc.player.inventory.getItemStack().isEmpty() == false; ++i)
        {
            int slot = returnSlot((GuiContainer) mc.currentScreen, mc.player.inventory.getItemStack());

            if (slot == -1)
            {
                return;
            }

            mc.playerController.windowClick(fillWindowId, slot, 0, ClickType.PICKUP, mc.player);
        }
    }

    /** A player slot, or a container slot if the inventory is full, or -1 */
    private static int returnSlot(GuiContainer gui, ItemStack cursor)
    {
        int slot = ContainerFillPlanner.findReturnSlot(cursor, playerSlots(gui));

        if (slot != -1)
        {
            return slot;
        }

        Map<Integer, ItemStack> container = new LinkedHashMap<>();

        for (Slot s : gui.inventorySlots.inventorySlots)
        {
            if ((s.inventory instanceof InventoryPlayer) == false)
            {
                container.put(s.slotNumber, s.getStack());
            }
        }

        return ContainerFillPlanner.findReturnSlot(cursor, container);
    }

    /** Sends the planned clicks, a few per tick */
    public static void onClientTick(Minecraft mc)
    {
        if (isClicking() == false && cursorCheckTicks <= 0)
        {
            return;
        }

        if ((mc.currentScreen instanceof GuiContainer) == false || mc.player == null || mc.player.openContainer.windowId != fillWindowId)
        {
            clickQueue.clear();
            fillExpected.clear();
            cursorCheckTicks = 0;
            return;
        }

        GuiContainer gui = (GuiContainer) mc.currentScreen;

        if (clickQueue.isEmpty())
        {
            ItemStack cursor = mc.player.inventory.getItemStack();

            // What stays on the cursor would drop when the container is closed. The server can also put it back there a bit later.
            if (cursor.isEmpty() == false)
            {
                int slot = cursorCheckTicks-- > 0 ? returnSlot(gui, cursor) : -1;

                if (slot != -1)
                {
                    mc.playerController.windowClick(fillWindowId, slot, 0, ClickType.PICKUP, mc.player);
                }
                else
                {
                    fillExpected.clear();
                }

                return;
            }

            --cursorCheckTicks;

            if (fillExpected.isEmpty() == false)
            {
                fillNext(gui);
            }

            return;
        }

        cursorCheckTicks = 10;

        for (int i = 0; i < 2 && clickQueue.isEmpty() == false; ++i)
        {
            int[] click = clickQueue.poll();
            boolean shift = click[1] == MaterialCollectPlanner.SHIFT_CLICK;
            mc.playerController.windowClick(fillWindowId, click[0], shift ? 0 : click[1], shift ? ClickType.QUICK_MOVE : ClickType.PICKUP, mc.player);
        }
    }

    /**
     * The expected stacks of the opened container by GUI slot index, or empty if the schematic
     * has no matching container, or the GUI has another number of slots than the container should have.
     */
    public static TreeMap<Integer, ItemStack> slotsForGui(int containerSlotCount, BlockPos pos,
                                                          Function<BlockPos, NBTTagCompound> schematicTag,
                                                          Function<BlockPos, Block> blockAt)
    {
        TreeMap<Integer, ItemStack> result = new TreeMap<>();
        NBTTagCompound tag = schematicTag.apply(pos);

        if (ContainerContentsComparator.isCheckedContainer(tag) == false)
        {
            return result;
        }

        String id = tag.getString("id");
        int size = id.equals("minecraft:hopper") ? 5 : (id.equals("minecraft:dispenser") || id.equals("minecraft:dropper")) ? 9 : 27;

        if (containerSlotCount == size)
        {
            return ContainerContentsComparator.readSlots(tag);
        }

        if (containerSlotCount == 54 && id.equals("minecraft:chest"))
        {
            for (EnumFacing side : EnumFacing.Plane.HORIZONTAL)
            {
                BlockPos neighbor = pos.offset(side);
                NBTTagCompound neighborTag = schematicTag.apply(neighbor);

                if (ContainerContentsComparator.isCheckedContainer(neighborTag) && neighborTag.getString("id").equals(id) &&
                    blockAt.apply(neighbor) == blockAt.apply(pos))
                {
                    // The same order as in BlockChest#getContainer, the west and north half first
                    boolean neighborFirst = side == EnumFacing.WEST || side == EnumFacing.NORTH;
                    result.putAll(ContainerContentsComparator.readSlots(neighborFirst ? neighborTag : tag));
                    ContainerContentsComparator.readSlots(neighborFirst ? tag : neighborTag).forEach((slot, stack) -> result.put(slot + 27, stack));
                    break;
                }
            }
        }

        return result;
    }
}
