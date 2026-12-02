package fi.dy.masa.litematica.materials;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.math.BlockPos;
import fi.dy.masa.malilib.util.StringUtils;
import fi.dy.masa.malilib.util.data.ItemType;

/** Run from ContainerItemCounterCheck, with: build-env/build.sh checkContainerItems */
public class MaterialFinderCheck
{
    public interface Check { void run() throws Exception; }
    public interface Runner { int run(String name, Check check); }

    public static int run(Runner runner)
    {
        int failed = 0;
        failed += runner.run("matchListsOnlyMissingSortedByCount", MaterialFinderCheck::matchListsOnlyMissingSortedByCount);
        failed += runner.run("nestedShulkerItemsAreFlagged", MaterialFinderCheck::nestedShulkerItemsAreFlagged);
        failed += runner.run("matchIgnoresNbtForBlockList", MaterialFinderCheck::matchIgnoresNbtForBlockList);
        failed += runner.run("foundContentsMakeAndRemoveMarker", MaterialFinderCheck::foundContentsMakeAndRemoveMarker);
        failed += runner.run("nullContentsKeepPendingAndNoMarker", MaterialFinderCheck::nullContentsKeepPendingAndNoMarker);
        failed += runner.run("unavailableClearsPendingOnce", MaterialFinderCheck::unavailableClearsPendingOnce);
        failed += runner.run("untrackedPositionIsIgnored", MaterialFinderCheck::untrackedPositionIsIgnored);
        failed += runner.run("textLinesCapAtThreeWithMore", MaterialFinderCheck::textLinesCapAtThreeWithMore);
        return failed;
    }

    static void matchListsOnlyMissingSortedByCount()
    {
        Map<ItemType, Long> missing = new HashMap<>();
        missing.put(new ItemType(new ItemStack(Blocks.GLASS), false, true), 100L);
        missing.put(new ItemType(new ItemStack(Items.STICK), false, true), 5L);
        NBTTagCompound c = ContainerItemCounterCheck.container(new ItemStack(Items.STICK, 3), new ItemStack(Blocks.GLASS, 64), new ItemStack(Blocks.DIRT, 9));
        List<MaterialFinder.Line> lines = MaterialFinder.match(missing, true, c);
        assert lines.size() == 2 : lines;
        assert lines.get(0).count == 64 && lines.get(0).type.getStack().getItem() == Item.getItemFromBlock(Blocks.GLASS);
        assert lines.get(1).count == 3 && !lines.get(1).inShulker;
        assert MaterialFinder.match(missing, true, ContainerItemCounterCheck.container(new ItemStack(Blocks.DIRT, 1))).isEmpty();
    }

    static void nestedShulkerItemsAreFlagged()
    {
        ItemStack box = new ItemStack(Blocks.PURPLE_SHULKER_BOX, 2);
        box.setTagInfo("BlockEntityTag", ContainerItemCounterCheck.container(new ItemStack(Items.DIAMOND, 3)));
        Map<ItemType, Long> missing = Collections.singletonMap(new ItemType(new ItemStack(Items.DIAMOND), false, true), 50L);
        List<MaterialFinder.Line> lines = MaterialFinder.match(missing, true, ContainerItemCounterCheck.container(box, new ItemStack(Items.DIAMOND, 1)));
        assert lines.size() == 1 && lines.get(0).count == 7 && lines.get(0).inShulker : lines;
    }

    static void matchIgnoresNbtForBlockList()
    {
        ItemStack named = new ItemStack(Blocks.GLASS, 4);
        named.setStackDisplayName("x");
        Map<ItemType, Long> missing = Collections.singletonMap(new ItemType(new ItemStack(Blocks.GLASS), false, false), 10L);
        assert MaterialFinder.match(missing, false, ContainerItemCounterCheck.container(named)).get(0).count == 4;
        Map<ItemType, Long> missingNbt = Collections.singletonMap(new ItemType(new ItemStack(Blocks.GLASS), false, true), 10L);
        assert MaterialFinder.match(missingNbt, true, ContainerItemCounterCheck.container(named)).isEmpty();
    }

    static void foundContentsMakeAndRemoveMarker()
    {
        MaterialFinder f = new MaterialFinder();
        f.setMissingForTest(Collections.singletonMap(new ItemType(new ItemStack(Items.STICK), false, true), 5L), true);
        long p = new BlockPos(1, 2, 3).toLong();
        f.trackForTest(p);
        assert f.isExpectedContainer(p) && f.getPendingCount() == 1;
        f.setFoundContents(p, ContainerItemCounterCheck.container(new ItemStack(Items.STICK, 2)));
        assert f.getMarkers().get(p).get(0).count == 2 && f.getPendingCount() == 0;
        f.setFoundContents(p, ContainerItemCounterCheck.container(new ItemStack(Blocks.DIRT, 1)));
        assert f.getMarkers().containsKey(p) == false;
    }

    static void nullContentsKeepPendingAndNoMarker()
    {
        MaterialFinder f = new MaterialFinder();
        f.setMissingForTest(Collections.singletonMap(new ItemType(new ItemStack(Items.STICK), false, true), 5L), true);
        long p = 7L;
        f.trackForTest(p);
        f.setFoundContents(p, null);
        assert f.getMarkers().isEmpty() && f.getPendingCount() == 1;
        f.setFoundContents(p, ContainerItemCounterCheck.container(new ItemStack(Items.STICK, 1)));
        f.setFoundContents(p, null);
        assert f.getMarkers().containsKey(p);
    }

    static void unavailableClearsPendingOnce()
    {
        MaterialFinder f = new MaterialFinder();
        f.trackForTest(9L);
        f.setContentsUnavailable(true);
        assert f.getPendingCount() == 0 && f.isContentsUnavailable();
    }

    static void untrackedPositionIsIgnored()
    {
        MaterialFinder f = new MaterialFinder();
        f.setFoundContents(42L, ContainerItemCounterCheck.container(new ItemStack(Items.STICK, 1)));
        assert f.getMarkers().isEmpty() && f.isExpectedContainer(42L) == false;
    }

    static void textLinesCapAtThreeWithMore()
    {
        List<MaterialFinder.Line> l = new ArrayList<>();

        for (int i = 0; i < 5; ++i)
        {
            l.add(new MaterialFinder.Line(new ItemType(new ItemStack(Items.STICK), false, true), 10 - i, i == 0));
        }

        List<String> t = MaterialFinder.textLines(l);
        assert t.size() == 4 && t.get(0).contains(" x10 ") && t.get(0).endsWith(StringUtils.translate("litematica.label.material_finder.in_shulker")) : t;
        assert t.get(1).endsWith(" x9") && t.get(3).equals(StringUtils.translate("litematica.label.material_finder.more", 2)) : t;
        assert MaterialFinder.textLines(l.subList(0, 2)).size() == 2;
    }
}
