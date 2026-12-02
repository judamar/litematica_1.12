package fi.dy.masa.litematica.network;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityMinecartContainer;
import net.minecraft.inventory.ItemStackHelper;
import net.minecraft.util.NonNullList;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.world.World;
import fi.dy.masa.malilib.network.PacketSplitter;
import fi.dy.masa.malilib.util.game.WorldUtils;
import fi.dy.masa.malilib.util.game.wrap.GameUtils;
import fi.dy.masa.malilib.util.game.wrap.NbtWrap;
import fi.dy.masa.malilib.util.nbt.NbtUtils;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.materials.MaterialFinder;
import fi.dy.masa.litematica.materials.MaterialListContainers;
import fi.dy.masa.litematica.schematic.verifier.SchematicVerifier;
import fi.dy.masa.litematica.schematic.verifier.SchematicVerifierManager;

/**
 * Gets the world contents of the containers the Schematic Verifier compares: directly from the
 * integrated server world in single player, and with litematica:save requests in multiplayer.
 */
public class ContainerContentsFetcher
{
    public static final ContainerContentsFetcher INSTANCE = new ContainerContentsFetcher();

    protected static final String REGION_NAME = "contents";
    protected static final int MAX_PENDING = 4;
    protected static final long MIN_INTERVAL_MS = 250L;
    protected static final long TIMEOUT_MS = 5000L;
    protected static final int MAX_FAILURES = 3;
    protected static final int LOCAL_POSITIONS_PER_TICK = 64;

    public static class Batch
    {
        protected final ContainerContentsTarget verifier;
        protected final List<BlockPos> positions;
        protected final int[] bounds;

        protected Batch(ContainerContentsTarget verifier, List<BlockPos> positions)
        {
            this.verifier = verifier;
            this.positions = positions;
            this.bounds = boundsOf(positions);
        }
    }

    protected static class Pending
    {
        protected final Batch batch;
        protected final long sentTime;

        protected Pending(Batch batch, long sentTime)
        {
            this.batch = batch;
            this.sentTime = sentTime;
        }
    }

    protected final ArrayDeque<Batch> queue = new ArrayDeque<>();
    protected final ConcurrentHashMap<UUID, Pending> pending = new ConcurrentHashMap<>();
    protected volatile int failures;
    protected long lastSendTime;
    protected boolean containerOpen;
    @Nullable protected BlockPos openedContainerPos;
    @Nullable protected Entity openedEntity;

    public void queue(ContainerContentsTarget verifier, Collection<BlockPos> positions)
    {
        if (positions.isEmpty())
        {
            return;
        }

        if (this.failures >= MAX_FAILURES)
        {
            verifier.setContentsUnavailable(true);
            return;
        }

        this.queue.add(new Batch(verifier, new ArrayList<>(positions)));
    }

    public void onTick(Minecraft mc)
    {
        this.checkContainerClosed(mc);

        if (mc.world == null || this.queue.isEmpty() && this.pending.isEmpty())
        {
            return;
        }

        if (GameUtils.isSinglePlayer())
        {
            this.readLocally(mc);
        }
        else if (mc.getConnection() != null)
        {
            this.sendRequests(mc.getConnection(), System.currentTimeMillis());
        }
    }

    public void reset()
    {
        this.queue.clear();
        this.pending.clear();
        this.failures = 0;
        this.containerOpen = false;
        this.openedContainerPos = null;
        this.openedEntity = null;
    }

    @Nullable
    public Entity getOpenedEntity()
    {
        return this.openedEntity;
    }

    /** The index of the nearest position that has the given id and is at most maxDist away, or -1 */
    public static int findNearest(List<double[]> positions, List<String> ids, String id, double x, double y, double z, double maxDist)
    {
        int best = -1;
        double bestDist = maxDist * maxDist;

        for (int i = 0; i < positions.size(); ++i)
        {
            double[] p = positions.get(i);
            double dist = (p[0] - x) * (p[0] - x) + (p[1] - y) * (p[1] - y) + (p[2] - z) * (p[2] - z);

            if (ids.get(i).equals(id) && dist <= bestDist)
            {
                best = i;
                bestDist = dist;
            }
        }

        return best;
    }

    /** The minecart of the same class that is nearest to the given (real world) cart in the schematic world, or null */
    @Nullable
    public static EntityMinecartContainer findSchematicCart(Entity cart, World schematicWorld)
    {
        List<EntityMinecartContainer> carts = schematicWorld.getEntitiesWithinAABB(EntityMinecartContainer.class,
                                                                                    cart.getEntityBoundingBox().grow(1.0));
        List<double[]> positions = new ArrayList<>();
        List<String> ids = new ArrayList<>();

        for (EntityMinecartContainer c : carts)
        {
            positions.add(new double[] { c.posX, c.posY, c.posZ });
            ids.add(c.getClass().getName());
        }

        int i = findNearest(positions, ids, cart.getClass().getName(), cart.posX, cart.posY, cart.posZ, 1.0);
        return i >= 0 ? carts.get(i) : null;
    }

    /** The Items of a cart's current inventory, in the same form as a container tile entity's tag */
    public static NBTTagCompound cartContents(EntityMinecartContainer cart)
    {
        NonNullList<ItemStack> items = NonNullList.withSize(cart.getSizeInventory(), ItemStack.EMPTY);

        for (int i = 0; i < items.size(); ++i)
        {
            items.set(i, cart.getStackInSlot(i));
        }

        return ItemStackHelper.saveAllItems(new NBTTagCompound(), items);
    }

    @Nullable
    public BlockPos getOpenedContainerPos()
    {
        return this.openedContainerPos;
    }

    public int getQueuedCount()
    {
        return this.queue.size();
    }

    @Nullable
    public Batch pollQueued()
    {
        return this.queue.poll();
    }

    /** Re-checks a tracked container after the player closes its GUI, since that changes no block */
    protected void checkContainerClosed(Minecraft mc)
    {
        if (mc.currentScreen instanceof GuiContainer)
        {
            if (this.containerOpen == false)
            {
                RayTraceResult trace = mc.objectMouseOver;
                this.containerOpen = true;
                this.openedContainerPos = trace != null && trace.typeOfHit == RayTraceResult.Type.BLOCK ? trace.getBlockPos() : null;
                this.openedEntity = trace != null && trace.typeOfHit == RayTraceResult.Type.ENTITY &&
                                    trace.entityHit instanceof EntityMinecartContainer ? trace.entityHit : null;
            }

            return;
        }

        if (this.containerOpen)
        {
            this.containerOpen = false;
            BlockPos pos = this.openedContainerPos;
            SchematicVerifier verifier = SchematicVerifierManager.INSTANCE.getSelectedVerifier();

            if (pos != null && verifier != null && verifier.isContentsCheckEnabled())
            {
                this.queue(verifier, positionsToRecheck(verifier, pos));
            }

            MaterialListContainers list = DataManager.getContainerMaterialList();

            if (pos != null && list != null && list.isForPlacement())
            {
                this.queue(list, positionsToRecheck(list, pos));
            }

            if (this.openedEntity instanceof EntityMinecartContainer && list != null && list.isForPlacement())
            {
                list.onCartClosed((EntityMinecartContainer) this.openedEntity);
            }

            if (pos != null && Configs.InfoOverlays.MATERIAL_FINDER.getBooleanValue())
            {
                this.queue(MaterialFinder.INSTANCE, positionsToRecheck(MaterialFinder.INSTANCE, pos));
            }

            this.openedEntity = null;
        }
    }

    /** The closed container, plus its horizontal neighbours that are tracked too, for the other half of a double chest */
    public static List<BlockPos> positionsToRecheck(ContainerContentsTarget verifier, BlockPos pos)
    {
        List<BlockPos> list = new ArrayList<>();

        if (verifier.isExpectedContainer(pos.toLong()))
        {
            list.add(pos);

            for (EnumFacing side : EnumFacing.Plane.HORIZONTAL)
            {
                BlockPos neighbor = pos.offset(side);

                if (verifier.isExpectedContainer(neighbor.toLong()))
                {
                    list.add(neighbor);
                }
            }
        }

        return list;
    }

    /** Never reads an unloaded position, so that the server world is not made to load chunks from the client thread */
    public static Long2ObjectOpenHashMap<NBTTagCompound> readContents(Collection<BlockPos> positions, Predicate<BlockPos> isLoaded,
                                                                     Function<BlockPos, NBTTagCompound> reader)
    {
        Long2ObjectOpenHashMap<NBTTagCompound> found = new Long2ObjectOpenHashMap<>();

        for (BlockPos pos : positions)
        {
            NBTTagCompound tag = isLoaded.test(pos) ? reader.apply(pos) : null;

            if (tag != null)
            {
                found.put(pos.toLong(), tag);
            }
        }

        return found;
    }

    protected void readLocally(Minecraft mc)
    {
        World world = WorldUtils.getBestWorld(mc);
        int count = 0;

        while (world != null && count < LOCAL_POSITIONS_PER_TICK && this.queue.isEmpty() == false)
        {
            Batch batch = this.queue.poll();
            final World w = world;
            Long2ObjectOpenHashMap<NBTTagCompound> found = readContents(batch.positions, pos -> w.isBlockLoaded(pos, false), pos -> {
                TileEntity te = w.getTileEntity(pos);
                return te != null ? te.writeToNBT(new NBTTagCompound()) : null;
            });

            applyResults(batch.verifier, batch.positions, found);
            count += batch.positions.size();
        }
    }

    protected void sendRequests(NetHandlerPlayClient handler, long now)
    {
        this.expire(now);

        if (this.pending.size() < MAX_PENDING && this.queue.isEmpty() == false && now - this.lastSendTime >= MIN_INTERVAL_MS)
        {
            Batch batch = this.queue.poll();
            UUID id = this.markSent(batch, now);
            sendRequest(id, batch.bounds, handler);
        }
    }

    public UUID markSent(Batch batch, long now)
    {
        UUID id = UUID.randomUUID();
        this.pending.put(id, new Pending(batch, now));
        this.lastSendTime = now;
        return id;
    }

    /** Drops the requests that got no answer in time, and gives up after too many of them */
    public void expire(long now)
    {
        Iterator<Map.Entry<UUID, Pending>> iter = this.pending.entrySet().iterator();

        while (iter.hasNext())
        {
            if (now - iter.next().getValue().sentTime > TIMEOUT_MS)
            {
                iter.remove();
                ++this.failures;
            }
        }

        if (this.failures >= MAX_FAILURES)
        {
            this.pending.values().forEach(p -> p.batch.verifier.setContentsUnavailable(true));
            this.queue.forEach(b -> b.verifier.setContentsUnavailable(true));
            this.pending.clear();
            this.queue.clear();
        }
    }

    /**
     * Called for every litematica:save response.
     * @return true if the response belongs to one of the contents requests, false if it is not ours
     */
    public boolean onResponse(UUID id, NBTTagCompound tag)
    {
        Pending request = this.pending.remove(id);

        if (request == null)
        {
            return false;
        }

        this.failures = 0;
        Batch batch = request.batch;
        Long2ObjectOpenHashMap<NBTTagCompound> found = parseResponse(batch.bounds, tag);
        GameUtils.getClient().addScheduledTask(() -> applyResults(batch.verifier, batch.positions, found));

        return true;
    }

    /** Positions without a tile entity in the answer (for example in a chunk the server has unloaded) stay pending */
    public static void applyResults(ContainerContentsTarget verifier, Collection<BlockPos> positions, Long2ObjectOpenHashMap<NBTTagCompound> found)
    {
        for (BlockPos pos : positions)
        {
            verifier.setFoundContents(pos.toLong(), found.get(pos.toLong()));
        }
    }

    public static int[] boundsOf(Collection<BlockPos> positions)
    {
        int[] b = { Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE };

        for (BlockPos pos : positions)
        {
            b[0] = Math.min(b[0], pos.getX());
            b[1] = Math.min(b[1], pos.getY());
            b[2] = Math.min(b[2], pos.getZ());
            b[3] = Math.max(b[3], pos.getX());
            b[4] = Math.max(b[4], pos.getY());
            b[5] = Math.max(b[5], pos.getZ());
        }

        return b;
    }

    /** Gets the tile entities of the answer by their world position. Entries outside of the bounds are dropped. */
    public static Long2ObjectOpenHashMap<NBTTagCompound> parseResponse(int[] bounds, NBTTagCompound response)
    {
        Long2ObjectOpenHashMap<NBTTagCompound> map = new Long2ObjectOpenHashMap<>();
        NBTTagCompound region = NbtWrap.getCompound(NbtWrap.getCompound(response, "Regions"), REGION_NAME);
        NBTTagList list = NbtWrap.getListOfCompounds(region, "BlockEntities");

        for (int i = 0; i < NbtWrap.getListSize(list); ++i)
        {
            NBTTagCompound tag = NbtWrap.getCompoundAt(list, i);

            if (NbtWrap.containsInt(tag, "x") == false || NbtWrap.containsInt(tag, "y") == false || NbtWrap.containsInt(tag, "z") == false)
            {
                continue;
            }

            int x = bounds[0] + NbtWrap.getInt(tag, "x");
            int y = bounds[1] + NbtWrap.getInt(tag, "y");
            int z = bounds[2] + NbtWrap.getInt(tag, "z");

            if (x <= bounds[3] && y <= bounds[4] && z <= bounds[5] && x >= bounds[0] && y >= bounds[1] && z >= bounds[2])
            {
                map.put(new BlockPos(x, y, z).toLong(), tag);
            }
        }

        return map;
    }

    protected static void sendRequest(UUID id, int[] bounds, NetHandlerPlayClient handler)
    {
        // Same format as ServerContainerSync#sendRequest
        NBTTagCompound dataTypesTag = new NBTTagCompound();
        NbtWrap.putBoolean(dataTypesTag, "Blocks", false);
        NbtWrap.putBoolean(dataTypesTag, "BlockEntities", true);
        NbtWrap.putBoolean(dataTypesTag, "BlockTicks", false);
        NbtWrap.putBoolean(dataTypesTag, "Entities", false);
        NbtWrap.putBoolean(dataTypesTag, "ExposedBlocksOnly", false);

        NBTTagCompound regionsTag = new NBTTagCompound();
        NbtWrap.putIntArray(regionsTag, REGION_NAME, bounds);

        NBTTagCompound tag = new NBTTagCompound();
        NbtUtils.writeUUID(tag, id);
        NbtWrap.putString(tag, "SaveMethod", "AllAtOnce");
        NbtWrap.putTag(tag, "RequestedData", dataTypesTag);
        NbtWrap.putTag(tag, "Regions", regionsTag);

        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        buf.writeCompoundTag(tag);
        PacketSplitter.send(SchematicSavePacketHandler.INSTANCE.channelId, buf, handler);
    }
}
