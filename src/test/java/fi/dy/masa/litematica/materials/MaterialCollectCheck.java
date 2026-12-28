package fi.dy.masa.litematica.materials;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import fi.dy.masa.malilib.util.StringUtils;
import fi.dy.masa.malilib.util.data.ItemType;
import fi.dy.masa.litematica.render.ContainerFillCheck;

/** Run from ContainerItemCounterCheck, with: build-env/build.sh checkContainerItems */
public class MaterialCollectCheck
{
    public interface Check { void run() throws Exception; }
    public interface Runner { int run(String name, Check check); }

    private static final ItemStack E = ItemStack.EMPTY;

    public static int run(Runner runner)
    {
        int failed = 0;
        failed += runner.run("takesTheExactAmount", MaterialCollectCheck::takesTheExactAmount);
        failed += runner.run("wholeStackIsOneShiftClick", MaterialCollectCheck::wholeStackIsOneShiftClick);
        failed += runner.run("splitMovesTheSmallerPart", MaterialCollectCheck::splitMovesTheSmallerPart);
        failed += runner.run("needSpreadsOverStacks", MaterialCollectCheck::needSpreadsOverStacks);
        failed += runner.run("partialPlayerStacksAreFilledFirst", MaterialCollectCheck::partialPlayerStacksAreFilledFirst);
        failed += runner.run("fullInventoryTakesWhatFits", MaterialCollectCheck::fullInventoryTakesWhatFits);
        failed += runner.run("filledShulkerBoxStays", MaterialCollectCheck::filledShulkerBoxStays);
        failed += runner.run("renamedItemStays", MaterialCollectCheck::renamedItemStays);
        failed += runner.run("severalTypesInOneRun", MaterialCollectCheck::severalTypesInOneRun);
        failed += runner.run("smallStackSizesAreRespected", MaterialCollectCheck::smallStackSizesAreRespected);
        failed += runner.run("stackedShulkerBoxesAreSplit", MaterialCollectCheck::stackedShulkerBoxesAreSplit);
        failed += runner.run("changedLayersAreCountedOnceSettled", MaterialCollectCheck::changedLayersAreCountedOnceSettled);
        failed += runner.run("currentCountsRepeatOnlyPerLayer", MaterialCollectCheck::currentCountsRepeatOnlyPerLayer);
        failed += runner.run("uncountedLayersBlockCollecting", MaterialCollectCheck::uncountedLayersBlockCollecting);
        failed += runner.run("summaryNamesThreeItems", MaterialCollectCheck::summaryNamesThreeItems);
        failed += runner.run("differenceIsWhatWasCollected", MaterialCollectCheck::differenceIsWhatWasCollected);
        return failed;
    }

    static void takesTheExactAmount()
    {
        ContainerFillCheck.Sim sim = collect(counts(stone(10)), stone(64), E, E, E, E);
        assert sim.slots[0].getCount() == 54 : sim.slots[0];
        assert sim.slots[3].getCount() == 10 : sim.slots[3];
        assert sim.slots[4].isEmpty() : sim.slots[4];
    }

    static void wholeStackIsOneShiftClick()
    {
        List<int[]> clicks = planWholeStack(64);
        assert clicks.size() == 1 : clicks.size();
        assert clicks.get(0)[0] == 0 && clicks.get(0)[1] == MaterialCollectPlanner.SHIFT_CLICK;
    }

    static void splitMovesTheSmallerPart()
    {
        for (int need = 1; need < 64; ++need)
        {
            assert planWholeStack(need).size() <= 34 : need + ": " + planWholeStack(need).size();
        }

        assert planWholeStack(63).size() == 3 : planWholeStack(63).size();
    }

    static void needSpreadsOverStacks()
    {
        ContainerFillCheck.Sim sim = collect(counts(stone(100)), stone(30), stone(40), stone(50), E, E);
        assert sim.slots[0].isEmpty() && sim.slots[1].isEmpty() : sim.slots[0] + " " + sim.slots[1];
        assert sim.slots[2].getCount() == 20 : sim.slots[2];
        assert sim.slots[3].getCount() + sim.slots[4].getCount() == 100;
    }

    static void partialPlayerStacksAreFilledFirst()
    {
        ContainerFillCheck.Sim sim = collect(counts(stone(75)), stone(64), E, E, stone(60), E);
        assert sim.slots[0].getCount() == 49 : sim.slots[0];
        assert sim.slots[3].getCount() == 64 : sim.slots[3];
        assert sim.slots[4].getCount() == 11 : sim.slots[4];

        sim = collect(counts(stone(64), stone(46)), stone(64), E, E, stone(60), E);
        assert sim.slots[0].getCount() == 14 : sim.slots[0];
        assert sim.slots[3].getCount() == 64 : sim.slots[3];
        assert sim.slots[4].getCount() == 46 : sim.slots[4];
    }

    static void fullInventoryTakesWhatFits()
    {
        ContainerFillCheck.Sim sim = collect(counts(stone(64), stone(10)), stone(64), E, E, stone(60), new ItemStack(Blocks.DIRT, 64));
        assert sim.slots[0].getCount() == 60 : sim.slots[0];
        assert sim.slots[3].getCount() == 64 : sim.slots[3];
        assert sim.slots[4].getItem() == new ItemStack(Blocks.DIRT).getItem() && sim.slots[4].getCount() == 64 : sim.slots[4];

        Map<ItemType, Long> need = counts(stone(10));
        assert MaterialCollectPlanner.leftIn(need, java.util.Arrays.asList(sim.slots[0], sim.slots[1], sim.slots[2])).equals(counts(stone(10)));
    }

    static void filledShulkerBoxStays()
    {
        ItemStack filled = new ItemStack(Blocks.PURPLE_SHULKER_BOX);
        filled.setTagInfo("BlockEntityTag", ContainerItemCounterCheck.container(new ItemStack(Items.DIAMOND, 3)));
        ItemStack boxes = new ItemStack(Blocks.PURPLE_SHULKER_BOX);
        boxes.setCount(2);
        ContainerFillCheck.Sim sim = collect(counts(boxes), filled, new ItemStack(Blocks.PURPLE_SHULKER_BOX), E, E, E);
        NBTTagCompound tag = sim.slots[0].getTagCompound();
        assert tag != null && tag.hasKey("BlockEntityTag") : sim.slots[0];
        assert sim.slots[1].isEmpty() : sim.slots[1];
        assert sim.slots[3].getCount() + sim.slots[4].getCount() == 1;
        assert MaterialCollectPlanner.leftIn(counts(new ItemStack(Blocks.PURPLE_SHULKER_BOX)),
                                             java.util.Arrays.asList(sim.slots[0], sim.slots[1], sim.slots[2])).isEmpty();
    }

    static void renamedItemStays()
    {
        ContainerFillCheck.Sim sim = collect(counts(stone(64)), stone(64).setStackDisplayName("Mine"), stone(5), E, E, E);
        assert sim.slots[0].getCount() == 64 && sim.slots[0].hasDisplayName() : sim.slots[0];
        assert sim.slots[3].getCount() + sim.slots[4].getCount() == 5;
    }

    static void severalTypesInOneRun()
    {
        Map<ItemType, Long> missing = counts(stone(10), new ItemStack(Items.STICK, 5), new ItemStack(Blocks.GLASS, 64));
        ContainerFillCheck.Sim sim = collect(missing, stone(64), new ItemStack(Items.STICK, 5), new ItemStack(Blocks.GLASS, 64), E, E, E, E);
        assert counts(sim.slots[3], sim.slots[4], sim.slots[5], sim.slots[6]).equals(missing);
    }

    static void smallStackSizesAreRespected()
    {
        ContainerFillCheck.Sim sim = collect(counts(new ItemStack(Items.SIGN, 16), new ItemStack(Items.SIGN, 4)),
                                             new ItemStack(Items.SIGN, 16), new ItemStack(Items.SIGN, 16), E, E, E);
        assert sim.slots[0].isEmpty() : sim.slots[0];
        assert sim.slots[1].getCount() == 12 : sim.slots[1];
        assert sim.slots[3].getCount() <= 16 && sim.slots[4].getCount() <= 16 : sim.slots[3] + " " + sim.slots[4];
    }

    /** Carpet servers can stack empty boxes, but the client can not add a box to a slot that has one */
    static void stackedShulkerBoxesAreSplit()
    {
        ContainerFillCheck.Sim sim = collect(counts(new ItemStack(Blocks.WHITE_SHULKER_BOX, 3)),
                                             new ItemStack(Blocks.WHITE_SHULKER_BOX, 5), E, E, E, E, E, E);
        assert sim.slots[0].getCount() == 2 : sim.slots[0];
        assert sim.slots[3].getCount() == 1 && sim.slots[4].getCount() == 1 && sim.slots[5].getCount() == 1;
    }

    static void changedLayersAreCountedOnceSettled()
    {
        MaterialCollector c = new MaterialCollector();
        List<Object> layer5 = Arrays.asList("y", 5);
        List<Object> layer6 = Arrays.asList("y", 6);
        assert ticksUntilDue(c, layer5, false, true) == 10;

        for (int i = 0; i < 5; ++i)
        {
            assert c.isCountDue(layer6, false, true) == false;
        }

        assert ticksUntilDue(c, layer5, false, true) == 10 : "another change restarts the delay";
        assert ticksUntilDue(c, layer5, false, true) == 20 : "unloaded chunks are tried again every second";
    }

    static void currentCountsRepeatOnlyPerLayer()
    {
        List<Object> layer5 = Arrays.asList("y", 5);
        MaterialCollector c = new MaterialCollector();
        assert ticksUntilDue(c, layer5, true, false) == 10;
        assert ticksUntilDue(c, layer5, true, false) == 200;
        assert ticksUntilDue(new MaterialCollector(), layer5, true, true) == -1 : "Hide Available";
        assert ticksUntilDue(new MaterialCollector(), Collections.emptyList(), true, false) == -1 : "Range: All";
    }

    static void uncountedLayersBlockCollecting()
    {
        int[] calls = { 0 };
        BooleanSupplier unloaded = () -> { ++calls[0]; return false; };
        assert MaterialCollector.mayCollect(true, false, unloaded) && calls[0] == 1 : "the last count is used far from the build";
        assert MaterialCollector.mayCollect(false, false, unloaded) == false;
        assert MaterialCollector.mayCollect(false, true, unloaded) == false && calls[0] == 3;
        assert MaterialCollector.mayCollect(true, true, unloaded) && calls[0] == 3 : "Hide Available must not count again";
        assert MaterialCollector.mayCollect(false, true, () -> true);
        assert new MaterialListPlacement(ContainerItemCounterCheck.placement(), false).isCountedForCurrentLayers() == false;
    }

    /** The number of the first call that gave true, or -1 */
    private static int ticksUntilDue(MaterialCollector c, List<Object> layers, boolean counted, boolean hideAvailable)
    {
        for (int i = 1; i <= 1000; ++i)
        {
            if (c.isCountDue(layers, counted, hideAvailable))
            {
                return i;
            }
        }

        return -1;
    }

    static void summaryNamesThreeItems()
    {
        ItemStack stone = new ItemStack(Blocks.STONE, 64);
        ItemStack glass = new ItemStack(Blocks.GLASS, 12);
        assert MaterialCollectPlanner.summary(counts(glass, stone)).equals("64 " + name(stone) + ", 12 " + name(glass));

        String s = MaterialCollectPlanner.summary(counts(stone, glass, new ItemStack(Items.STICK, 5), new ItemStack(Blocks.DIRT, 3), new ItemStack(Items.SIGN, 1)));
        assert s.endsWith("5 " + name(new ItemStack(Items.STICK)) + " " + StringUtils.translate("litematica.label.material_finder.more", 2)) : s;
    }

    static void differenceIsWhatWasCollected()
    {
        Map<ItemType, Long> before = counts(new ItemStack(Blocks.STONE, 64), new ItemStack(Blocks.GLASS, 12), new ItemStack(Items.STICK, 5));
        Map<ItemType, Long> after = counts(new ItemStack(Blocks.GLASS, 12), new ItemStack(Items.STICK, 2));
        assert MaterialCollectPlanner.difference(before, after).equals(counts(new ItemStack(Blocks.STONE, 64), new ItemStack(Items.STICK, 3)));
    }

    private static String name(ItemStack stack)
    {
        return stack.getDisplayName();
    }

    private static ItemStack stone(int count)
    {
        return new ItemStack(Blocks.STONE, count);
    }

    private static ItemType type(ItemStack stack)
    {
        return new ItemType(stack, false, true);
    }

    private static Map<ItemType, Long> counts(ItemStack... stacks)
    {
        Map<ItemType, Long> counts = new HashMap<>();

        for (ItemStack stack : stacks)
        {
            if (stack.isEmpty() == false)
            {
                counts.merge(type(stack), (long) stack.getCount(), Long::sum);
            }
        }

        return counts;
    }

    private static List<int[]> planWholeStack(int need)
    {
        Map<ItemType, Long> map = new HashMap<>();
        map.put(type(stone(1)), (long) need);
        return MaterialCollectPlanner.planNext(map, new LinkedHashMap<>(java.util.Collections.singletonMap(0, stone(64))),
                                               new LinkedHashMap<>(java.util.Collections.singletonMap(3, E)));
    }

    /** Slots 0..2 are the container, the rest the player */
    private static ContainerFillCheck.Sim collect(Map<ItemType, Long> missing, ItemStack... slots)
    {
        ContainerFillCheck.Sim sim = new ContainerFillCheck.Sim(slots);

        for (int call = 0; call < 20; ++call)
        {
            Map<ItemType, Long> need = new HashMap<>(missing);
            Map<Integer, ItemStack> container = new LinkedHashMap<>();
            Map<Integer, ItemStack> player = new LinkedHashMap<>();

            for (int i = 0; i < sim.slots.length; ++i)
            {
                ItemStack stack = sim.slots[i].copy();

                if (i < ContainerFillCheck.CONTAINER_SIZE)
                {
                    container.put(i, stack);
                }
                else
                {
                    player.put(i, stack);

                    if (stack.isEmpty() == false)
                    {
                        need.computeIfPresent(type(stack), (key, value) -> value - stack.getCount());
                    }
                }
            }

            List<int[]> clicks = MaterialCollectPlanner.planNext(need, container, player);

            if (clicks.isEmpty())
            {
                return sim;
            }

            for (int[] click : clicks)
            {
                sim.click(click[0], click[1]);
            }

            assert sim.cursor.isEmpty() : "cursor must end empty: " + sim.cursor;
        }

        throw new AssertionError("still clicking after 20 calls");
    }
}
