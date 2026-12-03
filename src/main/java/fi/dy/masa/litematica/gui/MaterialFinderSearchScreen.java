package fi.dy.masa.litematica.gui;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.NonNullList;
import fi.dy.masa.malilib.gui.BaseScreen;
import fi.dy.masa.malilib.gui.widget.BaseTextFieldWidget;
import fi.dy.masa.malilib.gui.widget.ItemStackWidget;
import fi.dy.masa.malilib.gui.widget.button.GenericButton;
import fi.dy.masa.malilib.input.Keys;
import fi.dy.masa.malilib.overlay.message.MessageDispatcher;
import fi.dy.masa.malilib.util.game.wrap.GameUtils;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.materials.MaterialFinder;

public class MaterialFinderSearchScreen extends BaseScreen
{
    protected static final int COLUMNS = 12;
    protected static final int ROWS = 6;
    protected static final int COLOR_SLOT = 0xFF303030;
    protected static final int COLOR_SELECTED = 0xFF3A9A3A;
    private static List<ItemStack> allItems;

    protected final BaseTextFieldWidget searchField;
    protected final GenericButton handButton;
    protected final GenericButton searchButton;
    protected final GenericButton clearButton;
    protected final GenericButton prevButton;
    protected final GenericButton nextButton;
    protected final GenericButton pageButton;
    protected final List<ItemStackWidget> slotWidgets = new ArrayList<>();
    // Set before the buttons, whose label suppliers read it during construction
    protected List<ItemStack> filtered = MaterialFinder.filter(buildAllItems(), "");
    protected int page;

    public MaterialFinderSearchScreen()
    {
        this.searchField = new BaseTextFieldWidget(220, 16);
        this.searchField.setFocused(true);
        this.searchField.setListener(this::onSearchChanged);
        this.searchField.setUpdateListenerAlways(true); // filter on every key, not only on Enter or focus loss

        this.handButton = GenericButton.create("litematica.button.material_finder_search.hand", this::addHeldItem);
        this.searchButton = GenericButton.create("litematica.button.material_finder_search.search", this::startSearch);
        this.clearButton = GenericButton.create("litematica.button.material_finder_search.clear", this::clearAll);
        this.prevButton = GenericButton.create(20, () -> "<", () -> this.changePage(-1));
        this.nextButton = GenericButton.create(20, () -> ">", () -> this.changePage(1));
        this.pageButton = GenericButton.create(20, () -> (this.page + 1) + "/" + this.getPageCount(), () -> {});

        this.backgroundColor = 0xC0000000;
        this.renderBorder = true;
        this.titleY = 14;
        this.setTitle("litematica.title.screen.material_finder_search");
        this.setScreenWidthAndHeight(240, 200);
        this.centerOnScreen();
    }

    /** Every item with its sub-items (metadata variants), built once */
    public static List<ItemStack> buildAllItems()
    {
        if (allItems == null)
        {
            List<ItemStack> list = new ArrayList<>();

            for (Item item : Item.REGISTRY)
            {
                NonNullList<ItemStack> sub = NonNullList.create();
                item.getSubItems(CreativeTabs.SEARCH, sub);

                for (ItemStack stack : sub)
                {
                    if (stack.isEmpty() == false)
                    {
                        list.add(stack);
                    }
                }
            }

            allItems = list;
        }

        return allItems;
    }

    protected int getPageCount()
    {
        return Math.max(1, (this.filtered.size() + COLUMNS * ROWS - 1) / (COLUMNS * ROWS));
    }

    protected void onSearchChanged(String text)
    {
        this.filtered = MaterialFinder.filter(buildAllItems(), text);
        this.page = 0;
        this.initScreen();
    }

    protected void changePage(int diff)
    {
        this.page = Math.max(0, Math.min(this.getPageCount() - 1, this.page + diff));
        this.initScreen();
    }

    protected void addHeldItem()
    {
        ItemStack held = GameUtils.getClientPlayer().getHeldItemMainhand();

        if (held.isEmpty())
        {
            MessageDispatcher.warning("litematica.message.material_finder.empty_hand");
        }
        else
        {
            MaterialFinder.INSTANCE.addSelected(held);
            this.updateSlotColors();
        }
    }

    protected void startSearch()
    {
        // Off and on again, so that a running scan restarts with the new selection
        Configs.InfoOverlays.MATERIAL_FINDER.setBooleanValue(false);
        Configs.InfoOverlays.MATERIAL_FINDER.setBooleanValue(true);
        this.closeScreen();
    }

    protected void clearAll()
    {
        MaterialFinder.INSTANCE.clearSelection();
        Configs.InfoOverlays.MATERIAL_FINDER.setBooleanValue(false);
        this.updateSlotColors();
    }

    protected void toggle(ItemStack stack)
    {
        MaterialFinder.INSTANCE.toggleSelected(stack);
        this.updateSlotColors();
    }

    protected void updateSlotColors()
    {
        int start = this.page * COLUMNS * ROWS;

        for (int i = 0; i < this.slotWidgets.size(); ++i)
        {
            int color = MaterialFinder.INSTANCE.isSelected(this.filtered.get(start + i)) ? COLOR_SELECTED : COLOR_SLOT;
            ItemStackWidget w = this.slotWidgets.get(i);
            w.getBackgroundRenderer().getNormalSettings().setEnabledAndColor(true, color);
            w.getBackgroundRenderer().getHoverSettings().setEnabledAndColor(true, color);
        }
    }

    @Override
    protected void reAddActiveWidgets()
    {
        super.reAddActiveWidgets();

        this.addWidget(this.searchField);
        this.addWidget(this.handButton);
        this.addWidget(this.searchButton);
        this.addWidget(this.clearButton);
        this.addWidget(this.prevButton);
        this.addWidget(this.pageButton);
        this.addWidget(this.nextButton);

        this.slotWidgets.clear();
        int start = this.page * COLUMNS * ROWS;
        int end = Math.min(this.filtered.size(), start + COLUMNS * ROWS);

        for (int i = start; i < end; ++i)
        {
            ItemStack stack = this.filtered.get(i);
            ItemStackWidget w = new ItemStackWidget(stack);
            w.setClickListener(() -> this.toggle(stack));
            w.setHoverInfoRequiresShift(false);
            w.addHoverStrings(stack.getTooltip(GameUtils.getClientPlayer(), ITooltipFlag.TooltipFlags.NORMAL).toArray(new String[0]));
            this.slotWidgets.add(w);
            this.addWidget(w);
        }

        this.updateSlotColors();
    }

    @Override
    protected void updateWidgetPositions()
    {
        super.updateWidgetPositions();

        int x = this.x + 10;
        this.searchField.setPosition(x, this.y + 24);

        for (int i = 0; i < this.slotWidgets.size(); ++i)
        {
            this.slotWidgets.get(i).setPosition(x + (i % COLUMNS) * 18, this.y + 46 + (i / COLUMNS) * 18);
        }

        int by = this.y + 46 + ROWS * 18 + 6;
        this.handButton.setPosition(x, by);
        this.searchButton.setPosition(this.handButton.getRight() + 4, by);
        this.clearButton.setPosition(this.searchButton.getRight() + 4, by);
        this.nextButton.setPosition(this.getRight() - 10 - this.nextButton.getWidth(), by);
        this.pageButton.setPosition(this.nextButton.getX() - 4 - this.pageButton.getWidth(), by);
        this.prevButton.setPosition(this.pageButton.getX() - 4 - this.prevButton.getWidth(), by);
    }

    @Override
    public boolean onKeyTyped(int keyCode, int scanCode, int modifiers)
    {
        if (this.searchField.isFocused() && keyCode == Keys.KEY_ENTER)
        {
            this.startSearch();
            return true;
        }
        else if (keyCode == Keys.KEY_ESCAPE)
        {
            this.closeScreenOrShowParent();
            return true;
        }
        else if (this.searchField.onKeyTyped(keyCode, scanCode, modifiers))
        {
            return true;
        }

        return super.onKeyTyped(keyCode, scanCode, modifiers);
    }
}
