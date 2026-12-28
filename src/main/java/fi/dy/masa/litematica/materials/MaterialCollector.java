package fi.dy.masa.litematica.materials;

import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import fi.dy.masa.litematica.data.DataManager;

/** Keeps the material list current for the material collecting */
public class MaterialCollector
{
    public static final MaterialCollector INSTANCE = new MaterialCollector();

    private List<Object> lastLayers;
    private int countDelay;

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
