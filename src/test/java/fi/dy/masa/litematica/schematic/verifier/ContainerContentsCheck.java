package fi.dy.masa.litematica.schematic.verifier;

import java.util.Arrays;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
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
