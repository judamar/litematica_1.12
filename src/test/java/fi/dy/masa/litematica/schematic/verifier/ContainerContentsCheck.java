package fi.dy.masa.litematica.schematic.verifier;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import org.apache.commons.lang3.tuple.Pair;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import fi.dy.masa.malilib.util.position.PositionUtils;
import fi.dy.masa.litematica.network.ContainerContentsFetcher;
import fi.dy.masa.litematica.schematic.verifier.ContainerContentsComparator.Outcome;
import fi.dy.masa.litematica.schematic.verifier.ContainerContentsComparator.Result;

/** Run from ContainerItemCounterCheck, with: build-env/build.sh checkContainerItems */
public class ContainerContentsCheck
{
    public interface Check { void run() throws Exception; }
    public interface Runner { int run(String name, Check check); }

    public static int run(Runner runner)
    {
        int failed = 0;
        failed += runner.run("countsModeIgnoresSlots", ContainerContentsCheck::countsModeIgnoresSlots);
        failed += runner.run("countsModeReportsMissingAndExtra", ContainerContentsCheck::countsModeReportsMissingAndExtra);
        failed += runner.run("slotsModeComparesBySlotIndex", ContainerContentsCheck::slotsModeComparesBySlotIndex);
        failed += runner.run("nestedShulkerMustMatch", ContainerContentsCheck::nestedShulkerMustMatch);
        failed += runner.run("missingItemsTagIsNotChecked", ContainerContentsCheck::missingItemsTagIsNotChecked);
        failed += runner.run("emptyItemsMeansEmpty", ContainerContentsCheck::emptyItemsMeansEmpty);
        failed += runner.run("lootTableBothEmptyIsEqual", ContainerContentsCheck::lootTableBothEmptyIsEqual);
        failed += runner.run("onlyPlainInventories", ContainerContentsCheck::onlyPlainInventories);
        failed += runner.run("wrongContentsAreCounted", ContainerContentsCheck::wrongContentsAreCounted);
        failed += runner.run("fixedContainerIsCleared", ContainerContentsCheck::fixedContainerIsCleared);
        failed += runner.run("nullFoundStaysPending", ContainerContentsCheck::nullFoundStaysPending);
        failed += runner.run("statusTotalsIgnoreContents", ContainerContentsCheck::statusTotalsIgnoreContents);
        failed += runner.run("slotModeToggleRecompares", ContainerContentsCheck::slotModeToggleRecompares);
        failed += runner.run("recheckClearsAndRequeues", ContainerContentsCheck::recheckClearsAndRequeues);
        failed += runner.run("contentsOffChangesNothing", ContainerContentsCheck::contentsOffChangesNothing);
        failed += runner.run("boundsCoverAllPositions", ContainerContentsCheck::boundsCoverAllPositions);
        failed += runner.run("parseResponseMapsRelativePositions", ContainerContentsCheck::parseResponseMapsRelativePositions);
        failed += runner.run("unloadedChunkIsPending", ContainerContentsCheck::unloadedChunkIsPending);
        failed += runner.run("failuresStopRequests", ContainerContentsCheck::failuresStopRequests);
        failed += runner.run("closingDoubleChestRechecksBothHalves", ContainerContentsCheck::closingDoubleChestRechecksBothHalves);
        failed += runner.run("localReadSkipsUnloadedPositions", ContainerContentsCheck::localReadSkipsUnloadedPositions);
        failed += runner.run("manyChunksStayFast", ContainerContentsCheck::manyChunksStayFast);
        failed += runner.run("fetcherAcceptsAnyTarget", ContainerContentsCheck::fetcherAcceptsAnyTarget);
        return failed;
    }

    static void countsModeIgnoresSlots()
    {
        Result r = ContainerContentsComparator.compare(chest(0, stick(5)), chest(7, stick(5)), false);
        assert r.outcome == Outcome.EQUAL : r.outcome + " " + r.lines;
    }

    static void countsModeReportsMissingAndExtra()
    {
        Result r = ContainerContentsComparator.compare(chest(0, stick(5), 1, named(stick(3), "Filler")), chest(0, stick(6)), false);
        assert r.outcome == Outcome.DIFFERENT : r.outcome;
        assert r.lines.equals(Arrays.asList("Missing 3 " + label(named(stick(1), "Filler")), "Extra 1 " + label(stick(1)))) : r.lines;
    }

    static void slotsModeComparesBySlotIndex()
    {
        Result r = ContainerContentsComparator.compare(chest(0, stick(5)), chest(7, stick(5)), true);
        assert r.outcome == Outcome.DIFFERENT : r.outcome;
        assert r.lines.equals(Arrays.asList("Slot 0: " + label(stick(1)) + " x5 ≠ empty",
                                            "Slot 7: empty ≠ " + label(stick(1)) + " x5")) : r.lines;
    }

    static void nestedShulkerMustMatch()
    {
        NBTTagCompound expected = chest(0, box(new ItemStack(Items.DIAMOND, 3)));
        NBTTagCompound found = chest(0, box(new ItemStack(Items.DIAMOND, 2)));
        assert ContainerContentsComparator.compare(expected, found, false).outcome == Outcome.DIFFERENT;
        assert ContainerContentsComparator.compare(expected, found, true).outcome == Outcome.DIFFERENT;
        assert ContainerContentsComparator.compare(expected, expected.copy(), true).outcome == Outcome.EQUAL;
    }

    static void missingItemsTagIsNotChecked()
    {
        NBTTagCompound noItems = new NBTTagCompound();
        noItems.setString("id", "minecraft:chest");
        assert ContainerContentsComparator.compare(noItems, chest(0, stick(1)), false).outcome == Outcome.NOT_CHECKED;
        assert ContainerContentsComparator.compare(null, chest(0, stick(1)), false).outcome == Outcome.NOT_CHECKED;
    }

    static void emptyItemsMeansEmpty()
    {
        assert ContainerContentsComparator.compare(chest(), chest(0, stick(1)), false).outcome == Outcome.DIFFERENT;
        assert ContainerContentsComparator.compare(chest(), chest(), true).outcome == Outcome.EQUAL;
    }

    static void lootTableBothEmptyIsEqual()
    {
        NBTTagCompound expected = new NBTTagCompound();
        expected.setString("id", "minecraft:chest");
        expected.setString("LootTable", "minecraft:chests/simple_dungeon");
        assert ContainerContentsComparator.compare(expected, chest(), false).outcome == Outcome.EQUAL;
    }

    static void onlyPlainInventories()
    {
        for (String id : new String[] { "minecraft:chest", "minecraft:hopper", "minecraft:dispenser", "minecraft:dropper", "minecraft:shulker_box" })
        {
            assert ContainerContentsComparator.isCheckedContainer(withId(id)) : id;
        }

        for (String id : new String[] { "minecraft:furnace", "minecraft:brewing_stand", "minecraft:jukebox" })
        {
            assert ContainerContentsComparator.isCheckedContainer(withId(id)) == false : id;
        }

        assert ContainerContentsComparator.isCheckedContainer(null) == false;
    }

    /** Headless runs have no translations, so the label text comes from the same helper as in game */
    private static String label(ItemStack stack)
    {
        return fi.dy.masa.litematica.materials.MaterialListContainers.getItemDisplayName(stack);
    }

    private static final BlockPos CHEST_POS = new BlockPos(1, 64, 1);
    private static final ChunkPos CHUNK = new ChunkPos(0, 0);

    /** A verifier with the contents check on, one correct chest in chunk 0,0 and the given expected tag */
    private static SchematicVerifier verifier(List<Collection<BlockPos>> requests, NBTTagCompound expected)
    {
        SchematicVerifier verifier = new SchematicVerifier();
        verifier.setContentsRequester(requests::add);
        verifier.toggleContentsCheck();
        checkChunk(verifier, expected);
        return verifier;
    }

    private static void checkChunk(SchematicVerifier verifier, NBTTagCompound expected)
    {
        IBlockState chest = Blocks.CHEST.getDefaultState();
        Object2ObjectOpenHashMap<BlockStatePair, IntArrayList> results = new Object2ObjectOpenHashMap<>();
        IntArrayList positions = new IntArrayList();
        positions.add(PositionUtils.getPackedChunkRelativePosition(CHEST_POS));
        results.put(new BlockStatePair(VerifierResultType.CORRECT_STATE, chest, chest), positions);
        verifier.addBlockResultsFromWorld(CHUNK, results);

        Long2ObjectOpenHashMap<Pair<IBlockState, NBTTagCompound>> containers = new Long2ObjectOpenHashMap<>();
        containers.put(CHEST_POS.toLong(), Pair.of(chest, expected));
        verifier.addExpectedContainers(CHUNK, containers);
    }

    private static int wrong(SchematicVerifier verifier)
    {
        return verifier.getTotalPositionCountFor(VerifierResultType.WRONG_CONTENTS);
    }

    static void wrongContentsAreCounted()
    {
        SchematicVerifier v = verifier(new ArrayList<>(), chest(0, stick(5)));
        v.setFoundContents(CHEST_POS.toLong(), chest());
        assert wrong(v) == 1 : wrong(v);
        assert v.getPendingContentsCount() == 0;
    }

    static void fixedContainerIsCleared()
    {
        SchematicVerifier v = verifier(new ArrayList<>(), chest(0, stick(5)));
        v.setFoundContents(CHEST_POS.toLong(), chest());
        v.setFoundContents(CHEST_POS.toLong(), chest(3, stick(5)));
        assert wrong(v) == 0 : wrong(v);
    }

    static void nullFoundStaysPending()
    {
        SchematicVerifier v = verifier(new ArrayList<>(), chest(0, stick(5)));
        v.setFoundContents(CHEST_POS.toLong(), null);
        assert v.getPendingContentsCount() == 1;
        assert wrong(v) == 0;
    }

    static void statusTotalsIgnoreContents()
    {
        SchematicVerifier v = verifier(new ArrayList<>(), chest(0, stick(5)));
        int before = v.getCurrentStatus().totalBlocks;
        v.setFoundContents(CHEST_POS.toLong(), chest());
        assert wrong(v) == 1;
        assert v.getCurrentStatus().totalBlocks == before : v.getCurrentStatus().totalBlocks + " != " + before;
    }

    static void slotModeToggleRecompares()
    {
        SchematicVerifier v = verifier(new ArrayList<>(), chest(0, stick(5)));
        v.setFoundContents(CHEST_POS.toLong(), chest(4, stick(5)));
        assert wrong(v) == 0;
        v.toggleSlotMode();
        assert wrong(v) == 1 : wrong(v);
    }

    static void recheckClearsAndRequeues()
    {
        List<Collection<BlockPos>> requests = new ArrayList<>();
        SchematicVerifier v = verifier(requests, chest(0, stick(5)));
        v.setFoundContents(CHEST_POS.toLong(), chest());
        assert wrong(v) == 1;
        checkChunk(v, chest(0, stick(5)));
        assert wrong(v) == 0 : wrong(v);
        assert v.getPendingContentsCount() == 1;
        assert requests.size() == 2 && requests.get(1).contains(CHEST_POS) : requests;
    }

    static void contentsOffChangesNothing()
    {
        List<Collection<BlockPos>> requests = new ArrayList<>();
        SchematicVerifier v = new SchematicVerifier();
        v.setContentsRequester(requests::add);
        checkChunk(v, chest(0, stick(5)));
        v.setFoundContents(CHEST_POS.toLong(), chest());
        assert v.getPendingContentsCount() == 0;
        assert wrong(v) == 0;
        assert requests.isEmpty();
    }

    static void boundsCoverAllPositions()
    {
        int[] bounds = ContainerContentsFetcher.boundsOf(Arrays.asList(new BlockPos(1, 64, 1), new BlockPos(5, 70, 3)));
        assert Arrays.equals(bounds, new int[] { 1, 64, 1, 5, 70, 3 }) : Arrays.toString(bounds);
    }

    static void parseResponseMapsRelativePositions()
    {
        NBTTagCompound inside = chest(0, stick(1));
        inside.setInteger("x", 4);
        inside.setInteger("y", 6);
        inside.setInteger("z", 2);
        NBTTagCompound outside = chest();
        outside.setInteger("x", 9);
        outside.setInteger("y", 0);
        outside.setInteger("z", 0);

        NBTTagList list = new NBTTagList();
        list.appendTag(inside);
        list.appendTag(outside);
        NBTTagCompound region = new NBTTagCompound();
        region.setTag("BlockEntities", list);
        NBTTagCompound regions = new NBTTagCompound();
        regions.setTag("contents", region);
        NBTTagCompound response = new NBTTagCompound();
        response.setTag("Regions", regions);

        Long2ObjectOpenHashMap<NBTTagCompound> found = ContainerContentsFetcher.parseResponse(new int[] { 1, 64, 1, 5, 70, 3 }, response);
        assert found.size() == 1 : found;
        assert found.containsKey(new BlockPos(5, 70, 3).toLong()) : found;
    }

    static void unloadedChunkIsPending()
    {
        SchematicVerifier v = verifier(new ArrayList<>(), chest(0, stick(5)));
        ContainerContentsFetcher.applyResults(v, Collections.singletonList(CHEST_POS), new Long2ObjectOpenHashMap<>());
        assert v.getPendingContentsCount() == 1;
        assert wrong(v) == 0;
    }

    static void failuresStopRequests()
    {
        ContainerContentsFetcher fetcher = new ContainerContentsFetcher();
        SchematicVerifier v = verifier(new ArrayList<>(), chest(0, stick(5)));

        for (int i = 0; i < 4; ++i)
        {
            fetcher.queue(v, Collections.singletonList(CHEST_POS));
        }

        for (int i = 0; i < 3; ++i)
        {
            fetcher.markSent(fetcher.pollQueued(), 1000L);
        }

        fetcher.expire(1000L + 6000L);
        assert v.isContentsUnavailable();
        assert fetcher.getQueuedCount() == 0 : fetcher.getQueuedCount();
    }

    static void closingDoubleChestRechecksBothHalves()
    {
        SchematicVerifier v = verifier(new ArrayList<>(), chest(0, stick(5)));
        BlockPos other = CHEST_POS.east();
        Long2ObjectOpenHashMap<Pair<IBlockState, NBTTagCompound>> containers = new Long2ObjectOpenHashMap<>();
        containers.put(CHEST_POS.toLong(), Pair.of(Blocks.CHEST.getDefaultState(), chest(0, stick(5))));
        containers.put(other.toLong(), Pair.of(Blocks.CHEST.getDefaultState(), chest(0, stick(5))));
        v.addExpectedContainers(CHUNK, containers);

        List<BlockPos> list = ContainerContentsFetcher.positionsToRecheck(v, CHEST_POS);
        assert list.size() == 2 && list.contains(CHEST_POS) && list.contains(other) : list;
        assert ContainerContentsFetcher.positionsToRecheck(v, new BlockPos(9, 64, 9)).isEmpty();
    }

    static void fetcherAcceptsAnyTarget()
    {
        List<Long> seen = new ArrayList<>();
        fi.dy.masa.litematica.network.ContainerContentsTarget target = new fi.dy.masa.litematica.network.ContainerContentsTarget()
        {
            public void setFoundContents(long posLong, NBTTagCompound found) { seen.add(found == null ? -posLong : posLong); }
            public void setContentsUnavailable(boolean unavailable) {}
            public boolean isExpectedContainer(long posLong) { return true; }
        };
        Long2ObjectOpenHashMap<NBTTagCompound> found = new Long2ObjectOpenHashMap<>();
        found.put(CHEST_POS.toLong(), chest());
        ContainerContentsFetcher.applyResults(target, Arrays.asList(CHEST_POS, CHEST_POS.east()), found);
        assert seen.equals(Arrays.asList(CHEST_POS.toLong(), -CHEST_POS.east().toLong())) : seen;
    }

    static void localReadSkipsUnloadedPositions()
    {
        BlockPos loaded = new BlockPos(1, 64, 1);
        BlockPos unloaded = new BlockPos(100, 64, 100);
        Long2ObjectOpenHashMap<NBTTagCompound> found = ContainerContentsFetcher.readContents(
                Arrays.asList(loaded, unloaded), loaded::equals,
                pos -> {
                    if (pos.equals(loaded) == false) { throw new AssertionError("read an unloaded position " + pos); }
                    return chest(0, stick(1));
                });
        assert found.size() == 1 && found.containsKey(loaded.toLong()) : found;
    }

    static void manyChunksStayFast()
    {
        SchematicVerifier v = new SchematicVerifier();
        v.setContentsRequester(positions -> {});
        v.toggleContentsCheck();
        IBlockState chest = Blocks.CHEST.getDefaultState();
        long start = System.nanoTime();

        for (int cx = 0; cx < 4000; ++cx)
        {
            Long2ObjectOpenHashMap<Pair<IBlockState, NBTTagCompound>> containers = new Long2ObjectOpenHashMap<>();

            for (int i = 0; i < 10; ++i)
            {
                containers.put(new BlockPos(cx * 16 + i, 64, 0).toLong(), Pair.of(chest, (NBTTagCompound) null));
            }

            v.addExpectedContainers(new ChunkPos(cx, 0), containers);
        }

        long ms = (System.nanoTime() - start) / 1000000L;
        assert v.getPendingContentsCount() == 40000 : v.getPendingContentsCount();
        assert ms < 1000 : ms + " ms";
    }

    private static NBTTagCompound withId(String id)
    {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("id", id);
        return tag;
    }

    private static ItemStack stick(int count)
    {
        return new ItemStack(Items.STICK, count);
    }

    private static ItemStack named(ItemStack stack, String name)
    {
        stack.setStackDisplayName(name);
        return stack;
    }

    private static ItemStack box(ItemStack content)
    {
        ItemStack box = new ItemStack(Blocks.PURPLE_SHULKER_BOX);
        NBTTagCompound bet = chest(0, content);
        bet.removeTag("id");
        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag("BlockEntityTag", bet);
        box.setTagCompound(tag);
        return box;
    }

    /** Arguments are pairs of slot index and stack. */
    static NBTTagCompound chest(Object... slotsAndStacks)
    {
        NBTTagCompound tag = new NBTTagCompound();
        NBTTagList items = new NBTTagList();
        tag.setString("id", "minecraft:chest");

        for (int i = 0; i < slotsAndStacks.length; i += 2)
        {
            NBTTagCompound item = ((ItemStack) slotsAndStacks[i + 1]).writeToNBT(new NBTTagCompound());
            item.setByte("Slot", (byte) (int) (Integer) slotsAndStacks[i]);
            items.appendTag(item);
        }

        tag.setTag("Items", items);
        return tag;
    }
}
