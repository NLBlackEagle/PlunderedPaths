package plunderedpaths.compass.search;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraftforge.event.entity.living.LivingEquipmentChangeEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import plunderedpaths.PlunderedPaths;
import plunderedpaths.compass.CompassTargets;
import plunderedpaths.compass.DebugMode;
import plunderedpaths.compass.FlavourSets;
import plunderedpaths.compass.LiveTargets;
import plunderedpaths.compass.Target;
import plunderedpaths.handlers.ForgeConfigHandler;
import plunderedpaths.item.ItemCompass;
import plunderedpaths.network.MessageTargetPosition;
import plunderedpaths.network.PacketHandler;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Resolves the selected target of each compass a player carries (hotbar and offhand) to its nearest instance
 * around the player, and sends it to their client.
 * <p>
 * Searches are event based:
 * <ul>
 *     <li>right away on a teleport (a jump of more than {@link #TELEPORT_JUMP} blocks in one tick), login, respawn
 *     and dimension change: every carried target is searched again;</li>
 *     <li>right away when a compass is equipped, its target is changed or a biome is recorded: targets without a
 *     result yet are searched;</li>
 *     <li>every "Compass Update Interval" seconds: targets are searched again if the player moved more than
 *     "Compass Update Distance" blocks from where their last search started.</li>
 * </ul>
 * Searches run on the server thread within a per-tick time budget, taking turns.
 */
@Mod.EventBusSubscriber(modid = PlunderedPaths.MODID)
public final class TargetResolver {

    /** Blocks moved in a single tick that count as a teleport. */
    private static final int TELEPORT_JUMP = 32;

    private static final class Tracked {
        int originX, originZ;
        boolean pending;
        /** Last result: found, and where. */
        boolean found;
        int resultX, resultZ;
        /** Bumped by each new search, so a superseded search's result is dropped. */
        int generation;
    }

    private static final class PlayerState {
        final Map<String, Tracked> tracked = new HashMap<>();
        double lastX, lastZ;
        boolean hasLast;
        /** Check carried targets on the next tick. */
        boolean triggered = true;
        /** ...and search all of them again, wherever the last search started. */
        boolean force = true;
    }

    private static final class Queued {
        final UUID player;
        final String key;
        final int generation;
        final SearchJob job;

        Queued(UUID player, String key, int generation, SearchJob job) {
            this.player = player;
            this.key = key;
            this.generation = generation;
            this.job = job;
        }
    }

    private static final Map<UUID, PlayerState> PLAYERS = new HashMap<>();
    private static final ArrayDeque<Queued> QUEUE = new ArrayDeque<>();

    private TargetResolver() {}

    /** Check the player's targets on their next tick: searches those without a result yet. Server side. */
    public static void trigger(EntityPlayer player) {
        state(player).triggered = true;
    }

    /** Search all of the player's targets again on their next tick. Server side. */
    public static void triggerAll(EntityPlayer player) {
        PlayerState state = state(player);
        state.triggered = true;
        state.force = true;
    }

    /**
     * Where the player's carried target with this key last resolved to: {x, z}, or null if not found or not resolved
     * yet. Server side.
     */
    public static int[] getResolved(EntityPlayer player, String key) {
        PlayerState state = PLAYERS.get(player.getUniqueID());
        Tracked tracked = state == null ? null : state.tracked.get(key);
        return tracked == null || !tracked.found ? null : new int[]{tracked.resultX, tracked.resultZ};
    }

    private static PlayerState state(EntityPlayer player) {
        return PLAYERS.computeIfAbsent(player.getUniqueID(), k -> new PlayerState());
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        EntityPlayer player = event.player;
        if (player.world.isRemote || !(player instanceof EntityPlayerMP)) return;
        PlayerState state = state(player);

        if (state.hasLast) {
            double dx = player.posX - state.lastX;
            double dz = player.posZ - state.lastZ;
            if (dx * dx + dz * dz > TELEPORT_JUMP * TELEPORT_JUMP) {
                state.triggered = true;
                state.force = true;
            }
        }
        state.lastX = player.posX;
        state.lastZ = player.posZ;
        state.hasLast = true;

        int interval = Math.max(1, ForgeConfigHandler.server.updateIntervalSeconds * 20);
        boolean periodic = (player.ticksExisted + player.getEntityId()) % interval == 0;
        if (!state.triggered && !periodic) return;
        boolean force = state.force;
        state.triggered = false;
        state.force = false;
        update(player, state, force);
    }

    private static void update(EntityPlayer player, PlayerState state, boolean force) {
        Map<String, Target> carried = new HashMap<>();
        for (int i = 0; i < 9; i++) addSelected(player.inventory.getStackInSlot(i), player, carried);
        addSelected(player.getHeldItemOffhand(), player, carried);
        state.tracked.keySet().retainAll(carried.keySet());

        int px = (int) Math.floor(player.posX);
        int pz = (int) Math.floor(player.posZ);
        long distance = ForgeConfigHandler.server.updateDistance;
        for (Map.Entry<String, Target> entry : carried.entrySet()) {
            Tracked tracked = state.tracked.get(entry.getKey());
            if (tracked == null) {
                tracked = new Tracked();
                state.tracked.put(entry.getKey(), tracked);
            } else if (!force) {
                if (tracked.pending) continue;
                long dx = px - tracked.originX;
                long dz = pz - tracked.originZ;
                if (dx * dx + dz * dz <= distance * distance) continue;
            }
            SearchJob job = createJob(player.world, entry.getValue(), px, pz);
            if (job == null) continue;
            tracked.originX = px;
            tracked.originZ = pz;
            tracked.pending = true;
            tracked.generation++;
            QUEUE.add(new Queued(player.getUniqueID(), entry.getKey(), tracked.generation, job));
        }
    }

    /** Equipping a compass in either hand. */
    @SubscribeEvent
    public static void onEquip(LivingEquipmentChangeEvent event) {
        if (!(event.getEntityLiving() instanceof EntityPlayerMP)) return;
        if (event.getSlot() != EntityEquipmentSlot.MAINHAND && event.getSlot() != EntityEquipmentSlot.OFFHAND) return;
        if (event.getTo().getItem() instanceof ItemCompass) trigger((EntityPlayer) event.getEntityLiving());
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        PLAYERS.put(event.player.getUniqueID(), new PlayerState());
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        triggerAll(event.player);
    }

    private static void addSelected(ItemStack stack, EntityPlayer player, Map<String, Target> carried) {
        if (!(stack.getItem() instanceof ItemCompass)) return;
        Target target = CompassTargets.getSelectedTarget(stack);
        if (target == null || target.dim != player.dimension) return;
        carried.put(LiveTargets.key(target.dim, target.kind, target.id), target);
    }

    private static SearchJob createJob(World world, Target target, int x, int z) {
        if (Target.KIND_BIOME.equals(target.kind)) {
            return new BiomeSearchJob(world, target.id, x, z, ForgeConfigHandler.server.searchCloseRadius,
                    ForgeConfigHandler.server.searchWideRadius, ForgeConfigHandler.server.heartWindow,
                    ForgeConfigHandler.server.searchTimeLimitSeconds);
        }
        if (Target.KIND_STRUCTURE.equals(target.kind)) {
            return new StructureSearchJob(world, target.id, x, z);
        }
        return null;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || QUEUE.isEmpty()) return;
        long deadline = System.nanoTime() + (long) (ForgeConfigHandler.server.searchBudgetMs * 1_000_000L);
        // A job stops unfinished when the deadline has passed or when it waits for another thread; waiting jobs sit
        // out the rest of this tick, so this ends with the budget or when only waiting jobs are left.
        List<Queued> waiting = new ArrayList<>();
        while (!QUEUE.isEmpty() && System.nanoTime() < deadline) {
            Queued queued = QUEUE.poll();
            PlayerState owner = PLAYERS.get(queued.player);
            Tracked state = owner == null ? null : owner.tracked.get(queued.key);
            // Player left, stopped carrying it, or a newer search replaced this one.
            if (state == null || state.generation != queued.generation) continue;

            boolean done;
            long started = System.nanoTime();
            try {
                done = queued.job.step(deadline);
            } catch (RuntimeException e) {
                PlunderedPaths.LOGGER.error("Target search for {} failed", queued.key, e);
                done = true;
            }
            queued.job.addWork(System.nanoTime() - started);
            if (done) {
                state.pending = false;
                state.found = queued.job.isFound();
                state.resultX = queued.job.getResultX();
                state.resultZ = queued.job.getResultZ();
                EntityPlayerMP player = FMLCommonHandler.instance().getMinecraftServerInstance().getPlayerList().getPlayerByUUID(queued.player);
                if (player != null) {
                    SearchJob job = queued.job;
                    boolean ancient = job.isFound() && ImageHearts.isPainted(player.world, job.getResultX(), job.getResultZ());
                    PacketHandler.CHANNEL.sendTo(new MessageTargetPosition(queued.key, job.isFound(),
                            job.getResultX(), job.getResultZ(), ancient, FlavourSets.get(player.world)), player);
                    if (DebugMode.isEnabled(player)) reportSearch(player, queued.key, job, state);
                }
            } else if (queued.job.isWaiting()) {
                waiting.add(queued);
            } else {
                QUEUE.add(queued); // take turns with other searches
            }
        }
        QUEUE.addAll(waiting);
    }

    /** Debug mode: one chat line (and log line) per finished search, with its cost. */
    private static void reportSearch(EntityPlayerMP player, String key, SearchJob job, Tracked state) {
        String name = key.substring(key.lastIndexOf('|') + 1);
        String work = String.format("%.1f", job.getWorkNanos() / 1.0E6);
        String elapsed = String.format("%.1f", job.getElapsedNanos() / 1.0E9);
        TextComponentTranslation text;
        if (job.isFound()) {
            long dx = job.getResultX() - state.originX;
            long dz = job.getResultZ() - state.originZ;
            text = new TextComponentTranslation("plunderedpaths.debug.search.found", name, job.getResultX(), job.getResultZ(),
                    (long) Math.sqrt(dx * dx + dz * dz), job.getTilesRead(), work, elapsed);
        } else {
            text = new TextComponentTranslation("plunderedpaths.debug.search.not_found", name, job.getTilesRead(), work, elapsed);
        }
        if (job.getNoteKey() != null) {
            text.appendText(" ");
            text.appendSibling(new TextComponentTranslation(job.getNoteKey()));
        }
        text.getStyle().setColor(TextFormatting.GRAY);
        player.sendMessage(text);
        PlunderedPaths.LOGGER.info("Search for {} by {}: found={} at {}, {}; {} tiles, {} ms work over {} s{}", name,
                player.getName(), job.isFound(), job.getResultX(), job.getResultZ(), job.getTilesRead(), work, elapsed,
                job.getNoteKey() == null ? "" : " (" + job.getNoteKey() + ")");
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        PLAYERS.remove(event.player.getUniqueID());
    }

    /** Changing dimension: drop searches of the old one and start over. */
    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        PLAYERS.put(event.player.getUniqueID(), new PlayerState());
    }

    /** World save (also the autosave): save the biome tiles read since the last one. */
    @SubscribeEvent
    public static void onWorldSave(WorldEvent.Save event) {
        if (!event.getWorld().isRemote) BiomeTileCache.save(event.getWorld().provider.getDimension());
    }

    @SubscribeEvent
    public static void onWorldUnload(WorldEvent.Unload event) {
        if (event.getWorld().isRemote) return;
        int dim = event.getWorld().provider.getDimension();
        BiomeTileCache.forget(dim);
        BiomeHearts.forget(dim);
        BiomeAvailability.forget(dim);
    }

    public static void clear() {
        PLAYERS.clear();
        QUEUE.clear();
        BiomeTileCache.clear();
        BiomeHearts.clear();
        ImageHearts.clear();
        BiomeAvailability.clear();
    }
}
