package fi.dy.masa.litematica.event;

import javax.annotation.Nullable;
import net.minecraft.client.multiplayer.WorldClient;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.materials.MaterialFinder;
import fi.dy.masa.litematica.network.ContainerContentsFetcher;
import fi.dy.masa.litematica.network.ServerContainerSync;
import fi.dy.masa.litematica.network.ServerPasterPacketHandler;
import fi.dy.masa.litematica.world.SchematicWorldHandler;

public class ClientWorldChangeHandler implements fi.dy.masa.malilib.event.ClientWorldChangeHandler
{
    @Override
    public void onPreClientWorldChange(@Nullable WorldClient worldBefore, @Nullable WorldClient worldAfter)
    {
        // Save the settings before the integrated server gets shut down
        if (worldBefore != null)
        {
            boolean isDimensionChange = worldAfter != null;
            DataManager.save(isDimensionChange);
        }
    }

    @Override
    public void onPostClientWorldChange(@Nullable WorldClient worldBefore, @Nullable WorldClient worldAfter)
    {
        SchematicWorldHandler.recreateSchematicWorld(worldAfter == null);

        // This has to be the post hook: malilib calls it at the end of Minecraft.loadWorld(),
        // when the player and thus the connection exist. In the pre hook they are still null on the first join.
        ServerPasterPacketHandler.INSTANCE.onClientWorldChange(worldAfter);
        ServerContainerSync.INSTANCE.reset();
        ContainerContentsFetcher.INSTANCE.reset();
        MaterialFinder.INSTANCE.clear();
        MaterialFinder.INSTANCE.clearSelection();
        // A saved true value must not stay on without a scan; the callback clears again, which is harmless
        Configs.InfoOverlays.MATERIAL_FINDER.setBooleanValue(false);
        Configs.Generic.MATERIAL_AUTO_COLLECT.setBooleanValue(false);

        if (worldAfter != null)
        {
            boolean isDimensionChange = worldBefore != null;
            DataManager.load(isDimensionChange);
        }
        else
        {
            DataManager.clear();
        }
    }
}
