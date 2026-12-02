package fi.dy.masa.litematica.schematic.verifier;

import java.util.List;
import net.minecraft.block.state.IBlockState;

/** A container whose items differ from the schematic. One per position, so equality is by position. */
public class ContainerContentsPair extends BlockStatePair
{
    public final long posLong;
    public final List<String> lines;

    public ContainerContentsPair(IBlockState state, long posLong, List<String> lines)
    {
        super(VerifierResultType.WRONG_CONTENTS, state, state);

        this.posLong = posLong;
        this.lines = lines;
    }

    @Override
    public boolean equals(Object o)
    {
        return o != null && o.getClass() == this.getClass() && ((ContainerContentsPair) o).posLong == this.posLong;
    }

    @Override
    public int hashCode()
    {
        return Long.hashCode(this.posLong);
    }
}
