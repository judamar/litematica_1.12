package fi.dy.masa.litematica.render;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import fi.dy.masa.malilib.util.data.ItemType;

/** Run from ContainerItemCounterCheck, with: build-env/build.sh checkContainerItems */
public class ContainerFillCheck
{
    public interface Check { void run() throws Exception; }
    public interface Runner { int run(String name, Check check); }

    public static final int CONTAINER_SIZE = 3;

    public static int run(Runner runner)
    {
        int failed = 0;
        failed += runner.run("fillReachesTargetAndLeavesWrongSlots", ContainerFillCheck::fillReachesTargetAndLeavesWrongSlots);
        failed += runner.run("insufficientItemsFillPartially", ContainerFillCheck::insufficientItemsFillPartially);
        failed += runner.run("partialSlotIsNeverOverfilled", ContainerFillCheck::partialSlotIsNeverOverfilled);
        failed += runner.run("overstackedSchematicStacksLeaveNothingOnTheCursor", ContainerFillCheck::overstackedSchematicStacksLeaveNothingOnTheCursor);
        failed += runner.run("cursorLeftoversReturnToThePlayer", ContainerFillCheck::cursorLeftoversReturnToThePlayer);
        return failed;
    }

    /** Slots 0..CONTAINER_SIZE-1 are the container, the rest the player. Same PICKUP rules as Container#slotClick. */
    public static class Sim
    {
        public final ItemStack[] slots;
        public ItemStack cursor = ItemStack.EMPTY;

        public Sim(ItemStack[] slots)
        {
            this.slots = slots;
        }

        public void click(int slot, int button)
        {
            ItemStack s = this.slots[slot];

            if (button == fi.dy.masa.litematica.materials.MaterialCollectPlanner.SHIFT_CLICK)
            {
                this.shiftClick(slot);
                return;
            }

            if (this.cursor.isEmpty())
            {
                this.cursor = s;
                this.slots[slot] = ItemStack.EMPTY;
            }
            else if (s.isEmpty())
            {
                int n = button == 0 ? this.cursor.getCount() : 1;
                this.slots[slot] = this.cursor.splitStack(n);
            }
            else if (same(s, this.cursor))
            {
                int n = Math.min(button == 0 ? this.cursor.getCount() : 1, s.getMaxStackSize() - s.getCount());
                s.grow(n);
                this.cursor.shrink(n);
            }
            else
            {
                this.slots[slot] = this.cursor;
                this.cursor = s;
            }
        }

        /** Like Container#mergeItemStack with reverseDirection, over the player slots */
        private void shiftClick(int slot)
        {
            ItemStack s = this.slots[slot];

            for (int i = this.slots.length - 1; i >= CONTAINER_SIZE && s.isEmpty() == false; --i)
            {
                ItemStack target = this.slots[i];

                if (target.isEmpty() == false && same(target, s))
                {
                    int n = Math.min(s.getCount(), target.getMaxStackSize() - target.getCount());
                    target.grow(n);
                    s.shrink(n);
                }
            }

            for (int i = this.slots.length - 1; i >= CONTAINER_SIZE && s.isEmpty() == false; --i)
            {
                if (this.slots[i].isEmpty())
                {
                    this.slots[i] = s.splitStack(s.getMaxStackSize());
                }
            }

            if (s.isEmpty())
            {
                this.slots[slot] = ItemStack.EMPTY;
            }
        }

        long count(net.minecraft.item.Item item)
        {
            long total = this.cursor.getItem() == item ? this.cursor.getCount() : 0;

            for (ItemStack s : this.slots)
            {
                total += s.getItem() == item ? s.getCount() : 0;
            }

            return total;
        }
    }

    private static boolean same(ItemStack a, ItemStack b)
    {
        return new ItemType(a, false, true).equals(new ItemType(b, false, true));
    }

    private static Sim fill(TreeMap<Integer, ItemStack> expected, ItemStack... slots)
    {
        Sim sim = new Sim(slots);

        for (int run = 0; run < 20; ++run)
        {
            List<ItemStack> container = new ArrayList<>();
            Map<Integer, ItemStack> player = new LinkedHashMap<>();

            for (int i = 0; i < slots.length; ++i)
            {
                if (i < CONTAINER_SIZE)
                {
                    container.add(sim.slots[i]);
                }
                else
                {
                    player.put(i, sim.slots[i]);
                }
            }

            List<int[]> clicks = ContainerFillPlanner.planNext(expected, container, player);

            if (clicks.isEmpty())
            {
                return sim;
            }

            assert clicks.get(1)[0] < CONTAINER_SIZE : "the second click names the filled slot";
            clicks.forEach(click -> sim.click(click[0], click[1]));
            assert sim.cursor.isEmpty() : "cursor must end empty: " + sim.cursor;
        }

        throw new AssertionError("the fill does not end");
    }

    private static TreeMap<Integer, ItemStack> expected(Object... slotAndStack)
    {
        TreeMap<Integer, ItemStack> map = new TreeMap<>();

        for (int i = 0; i < slotAndStack.length; i += 2)
        {
            map.put((Integer) slotAndStack[i], (ItemStack) slotAndStack[i + 1]);
        }

        return map;
    }

    static void fillReachesTargetAndLeavesWrongSlots()
    {
        ItemStack stone = new ItemStack(Blocks.STONE);
        Sim sim = fill(expected(0, new ItemStack(Items.STICK, 5), 1, new ItemStack(Items.STICK, 10), 2, new ItemStack(Items.STICK, 4)),
                       ItemStack.EMPTY, new ItemStack(Items.STICK, 3), stone.copy(),
                       new ItemStack(Items.STICK, 64), new ItemStack(Items.STICK, 2));

        assert sim.slots[0].getCount() == 5 : sim.slots[0];
        assert sim.slots[1].getCount() == 10 : sim.slots[1];
        assert same(sim.slots[2], stone) && sim.slots[2].getCount() == 1 : "red slot must stay: " + sim.slots[2];
        assert sim.count(Items.STICK) == 69 : sim.count(Items.STICK);
    }

    static void insufficientItemsFillPartially()
    {
        Sim sim = fill(expected(0, new ItemStack(Items.STICK, 20)),
                       ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY,
                       new ItemStack(Items.STICK, 7), new ItemStack(Items.STICK, 4));

        assert sim.slots[0].getCount() == 11 : sim.slots[0];
        assert sim.count(Items.STICK) == 11 : sim.count(Items.STICK);
    }

    static void partialSlotIsNeverOverfilled()
    {
        Sim sim = fill(expected(0, new ItemStack(Items.STICK, 10)),
                       new ItemStack(Items.STICK, 8), ItemStack.EMPTY, ItemStack.EMPTY,
                       new ItemStack(Items.STICK, 64));

        assert sim.slots[0].getCount() == 10 : sim.slots[0];
        assert sim.slots[3].getCount() == 62 : sim.slots[3];
    }

    static void cursorLeftoversReturnToThePlayer()
    {
        ItemStack blocker = new ItemStack(Blocks.BARRIER, 3).setStackDisplayName("Blocker");
        Map<Integer, ItemStack> player = new LinkedHashMap<>();
        player.put(3, new ItemStack(Blocks.BARRIER, 5));
        assert ContainerFillPlanner.findReturnSlot(blocker, player) == -1 : "a plain barrier would be swapped";
        player.put(4, ItemStack.EMPTY);
        assert ContainerFillPlanner.findReturnSlot(blocker, player) == 4;
        player.put(5, blocker.copy());
        assert ContainerFillPlanner.findReturnSlot(blocker, player) == 5;
        player.get(5).setCount(64);
        assert ContainerFillPlanner.findReturnSlot(blocker, player) == 4 : "full stacks have no room";
    }

    /** Schematics can hold stacks of 64 shulker boxes, which can not be made by clicking */
    static void overstackedSchematicStacksLeaveNothingOnTheCursor()
    {
        ItemStack box = new ItemStack(Blocks.WHITE_SHULKER_BOX);
        ItemStack boxes = new ItemStack(Blocks.WHITE_SHULKER_BOX, 64);
        Sim sim = fill(expected(0, boxes, 1, new ItemStack(Items.STICK, 5)),
                       ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY,
                       box.copy(), box.copy(), box.copy(), new ItemStack(Items.STICK, 64));

        assert sim.slots[0].getCount() == 1 : sim.slots[0];
        assert sim.slots[1].getItem() == Items.STICK && sim.slots[1].getCount() == 5 : sim.slots[1];
        assert sim.count(box.getItem()) == 3 : sim.count(box.getItem());
    }
}
