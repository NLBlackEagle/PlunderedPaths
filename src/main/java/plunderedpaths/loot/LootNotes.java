package plunderedpaths.loot;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.storage.loot.LootEntry;
import net.minecraft.world.storage.loot.LootEntryItem;
import net.minecraft.world.storage.loot.LootPool;
import net.minecraft.world.storage.loot.RandomValueRange;
import net.minecraft.world.storage.loot.conditions.LootCondition;
import net.minecraft.world.storage.loot.conditions.RandomChance;
import net.minecraft.world.storage.loot.functions.LootFunction;
import net.minecraft.world.storage.loot.functions.LootFunctionManager;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.event.LootTableLoadEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import plunderedpaths.PlunderedPaths;
import plunderedpaths.compass.BiomeLookup;
import plunderedpaths.compass.CompassTargets;
import plunderedpaths.compass.FlavourSets;
import plunderedpaths.compass.Target;
import plunderedpaths.compass.search.BiomeTileCache;
import plunderedpaths.compass.search.ImageHearts;
import plunderedpaths.compass.search.StructureCache;
import plunderedpaths.config.VanillaStructureList;
import plunderedpaths.config.BiomeLists;
import plunderedpaths.handlers.ForgeConfigHandler;
import plunderedpaths.handlers.ModRegistry;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Forgotten Coordinates in chest loot.
 * <ul>
 *     <li>The tables in {@code Coordinate Loot Tables} get a pool with one note at the configured chance, marked
 *     pending by {@link LootFunctionPending}.</li>
 *     <li>A pending note in a player's inventory is written from the player's position (next to the chest: chest
 *     loot is generated when a player opens it). Each entry: a random spot at an even random distance between the
 *     min and max distance; a spot in a region somebody has been near ({@link Exploration}) is picked again (up to
 *     {@code Loot Note Attempts} times). The biome there (isle, river and border biomes count as their parent) is the entry, accepted with
 *     chance weight / highest weight from {@code loot_biomes.txt} (0 or not recordable = never, pick again).</li>
 *     <li>The more the player has explored, the more entries a note can hold: one more possible entry per
 *     {@code Loot Note Explored Regions Per Entry}, each rolled with {@code Loot Note Extra Entry Chance}.</li>
 *     <li>Entries are biome targets: compasses lead to the nearest area of that biome, as for written notes. The
 *     ✦ follows the spot that was picked (painted or not).</li>
 * </ul>
 * Runs on the server thread within the search time budget, one spot per step. Results wait (by the note's id) until
 * the note is held again; lost on restart, then the note is simply written again.
 */
@Mod.EventBusSubscriber(modid = PlunderedPaths.MODID)
public final class LootNotes {

    private static final String POOL_NAME = PlunderedPaths.MODID + "_coordinates";
    /** Spots rejected for their biome (weight, already on the note) per entry before giving up on that entry. */
    private static final int MAX_REJECTS = 64;

    /** Note id -> job writing it. */
    private static final Map<String, Job> JOBS = new LinkedHashMap<>();
    /** Note id -> finished entries (empty: nothing could be written, the note turns blank). */
    private static final Map<String, List<Target>> DONE = new HashMap<>();

    private LootNotes() {}

    public static void init() {
        LootFunctionManager.registerFunction(new LootFunctionPending.Serializer());
    }

    public static void clear() {
        JOBS.clear();
        DONE.clear();
    }

    /**
     * On a note written from loot: it is an old, found note and shows the lore of where it points. Crafted,
     * self-written, copied and merged notes don't carry it.
     */
    public static final String TAG_FOUND = "Found";

    public static boolean isFound(ItemStack stack) {
        return stack.hasTagCompound() && stack.getTagCompound().getBoolean(TAG_FOUND);
    }

    /** The pending note's id, for picking its line while it is being written. */
    public static String pendingId(ItemStack stack) {
        return isPending(stack) ? stack.getTagCompound().getString(LootFunctionPending.TAG_PENDING) : "";
    }

    public static boolean isPending(ItemStack stack) {
        return stack.hasTagCompound() && stack.getTagCompound().hasKey(LootFunctionPending.TAG_PENDING);
    }

    @SubscribeEvent
    public static void onLootTableLoad(LootTableLoadEvent event) {
        if (!CoordinateRules.anyFromLoot()) return;
        for (String entry : ForgeConfigHandler.server.coordinateLootTables) {
            String[] parts = entry.split(";");
            if (parts.length != 2 || !new ResourceLocation(parts[0].trim()).equals(event.getName())) continue;
            float chance;
            try {
                chance = Float.parseFloat(parts[1].trim());
            } catch (NumberFormatException e) {
                PlunderedPaths.LOGGER.warn("Coordinate Loot Tables: bad chance in '{}'", entry);
                continue;
            }
            LootEntry note = new LootEntryItem(ModRegistry.COORDINATES, 1, 0,
                    new LootFunction[]{new LootFunctionPending(new LootCondition[0])}, new LootCondition[0],
                    PlunderedPaths.MODID + ":coordinates");
            event.getTable().addPool(new LootPool(new LootEntry[]{note},
                    new LootCondition[]{new RandomChance(chance)}, new RandomValueRange(1), new RandomValueRange(0),
                    POOL_NAME));
            return;
        }
    }

    /** A pending note in a player's inventory: write it if its entries are ready, otherwise start (or wait). */
    public static void update(ItemStack stack, EntityPlayerMP player) {
        String id = stack.getTagCompound().getString(LootFunctionPending.TAG_PENDING);
        List<Target> done = DONE.remove(id);
        if (done != null) {
            stack.getTagCompound().removeTag(LootFunctionPending.TAG_PENDING);
            stack.getTagCompound().setBoolean(TAG_FOUND, true);
            for (Target target : done) CompassTargets.addTarget(stack, target);
            return;
        }
        if (!JOBS.containsKey(id)) JOBS.put(id, new Job(player));
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || JOBS.isEmpty()) return;
        long deadline = System.nanoTime() + (long) (ForgeConfigHandler.server.searchBudgetMs * 1_000_000L);
        Iterator<Map.Entry<String, Job>> it = JOBS.entrySet().iterator();
        while (it.hasNext() && System.nanoTime() < deadline) {
            Map.Entry<String, Job> entry = it.next();
            Job job = entry.getValue();
            WorldServer world = DimensionManager.getWorld(job.dim);
            if (world == null) {
                it.remove();
                continue;
            }
            // Painted map still being read: wait, or remnant spots wouldn't get their ✦.
            if (ImageHearts.getState(world) == ImageHearts.MapState.LOADING) continue;
            while (!job.isDone() && System.nanoTime() < deadline) job.step(world);
            if (job.isDone()) {
                it.remove();
                DONE.put(entry.getKey(), job.found);
            }
        }
    }

    private static final class Job {
        final int dim;
        final int originX;
        final int originZ;
        int wanted;
        final Random random = new Random();
        final List<Target> found = new ArrayList<>();
        final Set<String> used = new HashSet<>();
        /** A structure note: one structure type, the nearest of it from where the note was found. */
        boolean structure;
        /** Structure types still to try, in random order. */
        final List<String> structureTypes = new ArrayList<>(VanillaStructureList.enabledNames());
        int attemptsLeft = ForgeConfigHandler.server.lootAttempts;
        int rejects = 0;
        boolean gaveUp = false;

        Job(EntityPlayerMP player) {
            this.dim = player.dimension;
            this.originX = (int) Math.floor(player.posX);
            this.originZ = (int) Math.floor(player.posZ);
            // One more possible entry per so many regions the player has explored, each rolled separately.
            int step = Math.max(1, ForgeConfigHandler.server.lootExploredRegionsPerEntry);
            int explored = Exploration.getExploredRegions(player.getUniqueID());
            int extras = Math.min(Math.max(0, ForgeConfigHandler.server.lootMaxEntries - 1), explored / step);
            int count = 1;
            for (int i = 0; i < extras; i++) {
                if (random.nextDouble() < ForgeConfigHandler.server.lootExtraEntryChance) count++;
            }
            boolean biomes = CoordinateRules.biomesFromLoot();
            boolean structures = CoordinateRules.structuresFromLoot() && !structureTypes.isEmpty();
            this.structure = structures && (!biomes || random.nextDouble() < ForgeConfigHandler.server.structureNoteShare);
            this.wanted = structure ? 1 : (biomes ? count : 0);
            java.util.Collections.shuffle(structureTypes, random);
        }

        boolean isDone() {
            return gaveUp || found.size() >= wanted;
        }

        /** Tries one spot, or one structure type. */
        void step(WorldServer world) {
            if (structure) {
                stepStructure(world);
                return;
            }
            int min = Math.max(0, ForgeConfigHandler.server.lootMinDistance);
            int max = Math.max(min, ForgeConfigHandler.server.lootMaxDistance);
            double distance = min + random.nextDouble() * (max - min); // even by distance
            double angle = random.nextDouble() * Math.PI * 2;
            int x = originX + (int) Math.round(Math.cos(angle) * distance);
            int z = originZ + (int) Math.round(Math.sin(angle) * distance);

            // Prefer places nobody has been near yet (not "not generated": worlds may be pre-generated).
            if (attemptsLeft > 0 && Exploration.isExplored(dim, x, z)) {
                attemptsLeft--;
                return;
            }

            String id = biomeAt(world, x, z);
            double chance = id == null || used.contains(id.toLowerCase(Locale.ROOT)) ? 0 : BiomeLists.lootChance(world, id);
            if (chance <= 0 || random.nextDouble() >= chance) {
                if (++rejects >= MAX_REJECTS) gaveUp = true; // keep what was found; none at all = blank note
                return;
            }
            Biome biome = BiomeLookup.byName(world, id);
            String name = biome != null ? BiomeLookup.getName(biome) : id;
            found.add(new Target(Target.KIND_BIOME, id, name, dim, x, z, ImageHearts.isPainted(world, x, z),
                    FlavourSets.get(world)));
            used.add(id.toLowerCase(Locale.ROOT));
            attemptsLeft = ForgeConfigHandler.server.lootAttempts;
            rejects = 0;
        }

        /**
         * Tries the next structure type: its nearest instance from where the note was found, if within Loot Note Max
         * Distance. Uses and fills the structure cache (one search per type and cell). When no type has one in reach,
         * the note becomes a biome note if those come from loot, otherwise it stays blank.
         */
        private void stepStructure(WorldServer world) {
            if (structureTypes.isEmpty()) {
                structure = false;
                if (CoordinateRules.biomesFromLoot()) wanted = 1;
                else gaveUp = true;
                return;
            }
            String type = structureTypes.remove(0);
            StructureCache cache = StructureCache.get(world);
            StructureCache.Entry known = cache.lookup(type, originX, originZ);
            boolean found;
            int x, z;
            if (known != null) {
                found = known.found;
                x = known.x;
                z = known.z;
            } else {
                BlockPos pos = world.findNearestStructure(type, new BlockPos(originX, 64, originZ), false);
                found = pos != null;
                x = found ? pos.getX() : 0;
                z = found ? pos.getZ() : 0;
                cache.remember(type, originX, originZ, found, x, z);
            }
            if (!found) return;
            long dx = x - originX;
            long dz = z - originZ;
            long max = ForgeConfigHandler.server.lootMaxDistance;
            if (dx * dx + dz * dz > max * max) return;
            this.found.add(new Target(Target.KIND_STRUCTURE, type, VanillaStructureList.displayName(type), dim, x, z, ImageHearts.isPainted(world, x, z),
                    FlavourSets.get(world)));
        }

        /** The biome at the spot as it would record (isle, river, border biome: its parent), or null. */
        private static String biomeAt(World world, int x, int z) {
            BiomeTileCache cache = BiomeTileCache.get(world);
            int index = cache.cellAt(x >> 2, z >> 2);
            Biome biome = cache.biomeAt(index);
            if (biome == null) biome = BiomeLookup.byName(world, cache.nameAt(index));
            if (biome == null) return null;
            biome = BiomeLists.resolve(world, new BlockPos(x, 64, z), biome);
            return biome == null || biome.getRegistryName() == null ? null : biome.getRegistryName().toString();
        }
    }
}
