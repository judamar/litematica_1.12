package fi.dy.masa.litematica.render;

import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.math.BlockPos;

/** Run from ContainerItemCounterCheck, with: build-env/build.sh checkContainerItems */
public class ContainerGhostCheck
{
    public interface Check { void run() throws Exception; }
    public interface Runner { int run(String name, Check check); }

    private static final BlockPos POS = new BlockPos(10, 64, 10);

    public static int run(Runner runner)
    {
        int failed = 0;
        failed += runner.run("singleChestMapsSlotsOneToOne", ContainerGhostCheck::singleChestMapsSlotsOneToOne);
        failed += runner.run("doubleChestAlongXPutsWestHalfFirst", ContainerGhostCheck::doubleChestAlongXPutsWestHalfFirst);
        failed += runner.run("doubleChestAlongZPutsNorthHalfFirst", ContainerGhostCheck::doubleChestAlongZPutsNorthHalfFirst);
        failed += runner.run("trappedChestIsNotDouble", ContainerGhostCheck::trappedChestIsNotDouble);
        failed += runner.run("slotCountMustMatchContainer", ContainerGhostCheck::slotCountMustMatchContainer);
        return failed;
    }

    private static NBTTagCompound chest(String id, int slot, int sticks)
    {
        NBTTagCompound item = new ItemStack(Items.STICK, sticks).writeToNBT(new NBTTagCompound());
        item.setByte("Slot", (byte) slot);
        NBTTagList items = new NBTTagList();
        items.appendTag(item);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("id", id);
        tag.setTag("Items", items);
        return tag;
    }

    private static TreeMap<Integer, ItemStack> slots(int count, BlockPos pos, Map<BlockPos, NBTTagCompound> tags, Map<BlockPos, Block> blocks)
    {
        return ContainerGhostItemRenderer.slotsForGui(count, pos, tags::get, p -> blocks.getOrDefault(p, Blocks.AIR));
    }

    static void singleChestMapsSlotsOneToOne()
    {
        Map<BlockPos, NBTTagCompound> tags = new HashMap<>();
        tags.put(POS, chest("minecraft:chest", 5, 7));
        Map<BlockPos, Block> blocks = new HashMap<>();
        blocks.put(POS, Blocks.CHEST);

        TreeMap<Integer, ItemStack> map = slots(27, POS, tags, blocks);
        assert map.size() == 1 && map.get(5).getCount() == 7 : map;
        assert slots(27, POS.up(), tags, blocks).isEmpty();
    }

    private static void doubleChest(BlockPos west, BlockPos east)
    {
        Map<BlockPos, NBTTagCompound> tags = new HashMap<>();
        tags.put(west, chest("minecraft:chest", 0, 1));
        tags.put(east, chest("minecraft:chest", 0, 2));
        Map<BlockPos, Block> blocks = new HashMap<>();
        blocks.put(west, Blocks.CHEST);
        blocks.put(east, Blocks.CHEST);

        for (BlockPos opened : new BlockPos[] { west, east })
        {
            TreeMap<Integer, ItemStack> map = slots(54, opened, tags, blocks);
            assert map.size() == 2 && map.get(0).getCount() == 1 && map.get(27).getCount() == 2 : opened + " " + map;
        }
    }

    static void doubleChestAlongXPutsWestHalfFirst()
    {
        doubleChest(POS, POS.east());
    }

    static void doubleChestAlongZPutsNorthHalfFirst()
    {
        doubleChest(POS, POS.south());
    }

    static void trappedChestIsNotDouble()
    {
        Map<BlockPos, NBTTagCompound> tags = new HashMap<>();
        tags.put(POS, chest("minecraft:chest", 0, 1));
        tags.put(POS.east(), chest("minecraft:chest", 0, 2));
        Map<BlockPos, Block> blocks = new HashMap<>();
        blocks.put(POS, Blocks.CHEST);
        blocks.put(POS.east(), Blocks.TRAPPED_CHEST);

        assert slots(54, POS, tags, blocks).isEmpty();
        TreeMap<Integer, ItemStack> map = slots(27, POS, tags, blocks);
        assert map.size() == 1 && map.get(0).getCount() == 1 : map;
    }

    static void slotCountMustMatchContainer()
    {
        Map<BlockPos, NBTTagCompound> tags = new HashMap<>();
        tags.put(POS, chest("minecraft:hopper", 0, 1));
        Map<BlockPos, Block> blocks = new HashMap<>();
        blocks.put(POS, Blocks.HOPPER);

        assert slots(5, POS, tags, blocks).size() == 1;
        assert slots(27, POS, tags, blocks).isEmpty();
        tags.put(POS, chest("minecraft:dropper", 0, 1));
        assert slots(9, POS, tags, blocks).size() == 1;
        assert slots(5, POS, tags, blocks).isEmpty();
    }
}
