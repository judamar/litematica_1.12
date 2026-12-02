package fi.dy.masa.litematica.materials;

import java.util.Arrays;
import java.util.List;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.math.BlockPos;
import fi.dy.masa.malilib.util.data.ItemType;
import fi.dy.masa.litematica.network.ContainerContentsFetcher;

/** Run from ContainerItemCounterCheck, with: build-env/build.sh checkContainerItems */
public class ContainerDiscountCheck
{
    public interface Check { void run() throws Exception; }
    public interface Runner { int run(String name, Check check); }

    public static int run(Runner runner)
    {
        int failed = 0;
        failed += runner.run("placedItemsIsTheSmallerCount", ContainerDiscountCheck::placedItemsIsTheSmallerCount);
        failed += runner.run("placedItemsFlattensShulkers", ContainerDiscountCheck::placedItemsFlattensShulkers);
        failed += runner.run("foundContentsLowerTheMissingCount", ContainerDiscountCheck::foundContentsLowerTheMissingCount);
        failed += runner.run("closingFindsDoubleChestNeighbours", ContainerDiscountCheck::closingFindsDoubleChestNeighbours);
        failed += runner.run("unavailableAndPendingAreReported", ContainerDiscountCheck::unavailableAndPendingAreReported);
        failed += runner.run("nearestCartMatchesIdAndDistance", ContainerDiscountCheck::nearestCartMatchesIdAndDistance);
        return failed;
    }

    static void placedItemsIsTheSmallerCount()
    {
        NBTTagCompound expected = ContainerItemCounterCheck.container(new ItemStack(Blocks.GLASS, 64), new ItemStack(Blocks.GLASS, 64));
        Object2LongOpenHashMap<ItemType> full = ContainerItemCounter.placedItems(expected, expected.copy());
        assert full.getLong(new ItemType(new ItemStack(Blocks.GLASS), false, true)) == 128 : full;

        NBTTagCompound found = ContainerItemCounterCheck.container(new ItemStack(Blocks.GLASS, 10), new ItemStack(Items.STICK, 5));
        Object2LongOpenHashMap<ItemType> placed = ContainerItemCounter.placedItems(expected, found);
        assert placed.size() == 1 : placed;
        assert placed.getLong(new ItemType(new ItemStack(Blocks.GLASS), false, true)) == 10 : placed;

        ItemStack[] stacks = new ItemStack[27];
        Arrays.setAll(stacks, i -> new ItemStack(Blocks.GLASS, 64));
        NBTTagCompound chest = ContainerItemCounterCheck.container(stacks);
        assert ContainerItemCounter.placedItems(chest, chest.copy()).getLong(new ItemType(new ItemStack(Blocks.GLASS), false, true)) == 1728;
    }

    static void placedItemsFlattensShulkers()
    {
        ItemStack box = new ItemStack(Blocks.PURPLE_SHULKER_BOX);
        box.setTagInfo("BlockEntityTag", ContainerItemCounterCheck.container(new ItemStack(Items.DIAMOND, 3)));
        NBTTagCompound expected = ContainerItemCounterCheck.container(box);
        Object2LongOpenHashMap<ItemType> placed = ContainerItemCounter.placedItems(expected, expected.copy());
        assert placed.getLong(new ItemType(new ItemStack(Items.DIAMOND), false, true)) == 3 : placed;
        assert placed.getLong(new ItemType(new ItemStack(Blocks.PURPLE_SHULKER_BOX), false, true)) == 1 : placed;
    }

    private static long missingSticks(MaterialListContainers list)
    {
        MaterialListEntry entry = list.getAllMaterials().stream().filter(e -> e.getStack().getItem() == Items.STICK).findFirst().get();
        assert entry.getTotalCount() == 7 : entry.getTotalCount();
        return entry.getMissingCount();
    }

    static void foundContentsLowerTheMissingCount()
    {
        MaterialListContainers list = new MaterialListContainers(ContainerItemCounterCheck.placement());
        long pos = BlockPos.ORIGIN.toLong();
        list.setExpectedForTest(pos, ContainerItemCounterCheck.container(new ItemStack(Items.STICK, 3)));
        assert missingSticks(list) == 7;

        list.setFoundContents(pos, ContainerItemCounterCheck.container(new ItemStack(Items.STICK, 1)));
        assert missingSticks(list) == 6;
        list.setFoundContents(pos, ContainerItemCounterCheck.container(new ItemStack(Items.STICK, 3)));
        assert missingSticks(list) == 4;
        assert list.getCountMissing() == 4 : list.getCountMissing();

        list.setFoundContents(pos, null);
        assert missingSticks(list) == 7 : "unknown contents must not count as placed";

        list.setFoundContents(BlockPos.ORIGIN.up().toLong(), ContainerItemCounterCheck.container(new ItemStack(Items.STICK, 3)));
        assert missingSticks(list) == 7 : "not an expected container";
    }

    static void closingFindsDoubleChestNeighbours()
    {
        MaterialListContainers list = new MaterialListContainers(ContainerItemCounterCheck.placement());
        NBTTagCompound tag = ContainerItemCounterCheck.container(new ItemStack(Items.STICK, 3));
        list.setExpectedForTest(BlockPos.ORIGIN.toLong(), tag);
        list.setExpectedForTest(BlockPos.ORIGIN.east().toLong(), tag);

        List<BlockPos> positions = ContainerContentsFetcher.positionsToRecheck(list, BlockPos.ORIGIN);
        assert positions.size() == 2 && positions.contains(BlockPos.ORIGIN.east()) : positions;
        assert ContainerContentsFetcher.positionsToRecheck(list, BlockPos.ORIGIN.up()).isEmpty();
    }

    static void unavailableAndPendingAreReported()
    {
        MaterialListContainers list = new MaterialListContainers(ContainerItemCounterCheck.placement());
        assert list.isContentsUnavailable() == false;
        long pos = BlockPos.ORIGIN.toLong();
        list.setExpectedForTest(pos, ContainerItemCounterCheck.container(new ItemStack(Items.STICK, 3)));
        assert list.getPendingContentsCount() == 1 : list.getPendingContentsCount();

        list.setFoundContents(pos, ContainerItemCounterCheck.container(new ItemStack(Items.STICK, 1)));
        assert list.getPendingContentsCount() == 0 : list.getPendingContentsCount();

        list.setContentsUnavailable(true);
        assert list.isContentsUnavailable();
    }

    static void nearestCartMatchesIdAndDistance()
    {
        List<double[]> positions = Arrays.asList(new double[] { 0.9, 0, 0 }, new double[] { 0.2, 0, 0 }, new double[] { 0.1, 0, 0 });
        List<String> ids = Arrays.asList("chest", "chest", "hopper");

        assert ContainerContentsFetcher.findNearest(positions, ids, "chest", 0, 0, 0, 1.0) == 1;
        assert ContainerContentsFetcher.findNearest(positions, ids, "furnace", 0, 0, 0, 1.0) == -1;
        assert ContainerContentsFetcher.findNearest(positions, ids, "chest", 5, 0, 0, 1.0) == -1;
    }
}
