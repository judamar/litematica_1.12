package fi.dy.masa.litematica.network;

import javax.annotation.Nullable;
import net.minecraft.nbt.NBTTagCompound;

/** Something that wants the world contents of containers, see ContainerContentsFetcher */
public interface ContainerContentsTarget
{
    /** @param found the container's tile entity in the world, or null if it could not be read (yet) */
    void setFoundContents(long posLong, @Nullable NBTTagCompound found);

    void setContentsUnavailable(boolean unavailable);

    boolean isExpectedContainer(long posLong);
}
