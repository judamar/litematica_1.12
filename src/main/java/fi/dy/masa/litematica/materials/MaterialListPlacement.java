package fi.dy.masa.litematica.materials;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import com.google.gson.JsonObject;
import fi.dy.masa.malilib.config.value.LayerMode;
import fi.dy.masa.malilib.overlay.message.MessageDispatcher;
import fi.dy.masa.malilib.util.StringUtils;
import fi.dy.masa.malilib.util.position.LayerRange;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.scheduler.TaskScheduler;
import fi.dy.masa.litematica.scheduler.tasks.TaskCountBlocksPlacement;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.util.BlockInfoListType;

public class MaterialListPlacement extends MaterialListBase
{
    private final SchematicPlacement placement;
    private List<Object> countedLayers;

    public MaterialListPlacement(SchematicPlacement placement, boolean reCreate)
    {
        super();

        this.placement = placement;

        if (reCreate)
        {
            this.reCreateMaterialList();
        }
    }

    @Override
    public boolean isForPlacement()
    {
        return true;
    }

    @Override
    public boolean supportsRenderLayers()
    {
        return true;
    }

    @Override
    public String getName()
    {
        return this.placement.getName();
    }

    @Override
    public String getTitle()
    {
        return StringUtils.translate("litematica.title.screen.material_list.placement", this.getName());
    }

    @Override
    public void reCreateMaterialList()
    {
        TaskScheduler.getInstanceClient().scheduleTask(this.createTask(), 20);
        MessageDispatcher.generic(1000).translate("litematica.message.scheduled_task_added");
    }

    /** @return true if the list was counted now, without a scheduled task or messages */
    public boolean recount()
    {
        return this.createTask().countNow();
    }

    public boolean isCountedForCurrentLayers()
    {
        return this.getLayers().equals(this.countedLayers);
    }

    /** @return what limits the counted blocks, empty if the whole placement is counted */
    public List<Object> getLayers()
    {
        LayerRange range = DataManager.getRenderLayerRange();

        if (this.getMaterialListType() == BlockInfoListType.ALL || range.getLayerMode() == LayerMode.ALL)
        {
            return Collections.emptyList();
        }

        return Arrays.asList(range.getLayerMode(), range.getAxis(), range.getMinLayerBoundary(), range.getMaxLayerBoundary());
    }

    private TaskCountBlocksPlacement createTask()
    {
        List<Object> layers = this.getLayers();
        TaskCountBlocksPlacement task = new TaskCountBlocksPlacement(this.placement, this);
        // The boxes were clamped to the old layers, if they changed while the task was waiting
        task.setCompletionListener(() -> this.countedLayers = layers.equals(this.getLayers()) ? layers : null);
        return task;
    }

    public static MaterialListPlacement createFromJson(JsonObject obj, SchematicPlacement schematicPlacement)
    {
        MaterialListPlacement materialList = new MaterialListPlacement(schematicPlacement, false);
        materialList.fromJson(obj);
        return materialList;
    }
}
