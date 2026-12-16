package plunderedpaths.compass;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.biome.Biome;
import net.minecraftforge.common.DimensionManager;
import net.minecraft.world.World;
import plunderedpaths.PlunderedPaths;
import plunderedpaths.compass.search.TargetResolver;
import plunderedpaths.handlers.ForgeConfigHandler;

import java.util.HashSet;
import java.util.Set;

/**
 * Config "Default Targets": targets every new compass starts with. Added once per compass, the first time it is in
 * a player's inventory on the server (crafted, looted or taken from creative), marked by a flag on the stack.
 * Entries: {@code kind;dimension;id}, e.g. {@code biome;0;minecraft:plains} or {@code structure;0;Stronghold}.
 * With "Record Starting Biome" on, the biome the player stands in is added too and selected.
 */
public final class DefaultTargets {

    private static final String TAG_DEFAULTS_ADDED = "DefaultsAdded";
    /** Entries already reported as invalid, so the log isn't flooded every tick. */
    private static final Set<String> REPORTED = new HashSet<>();

    private DefaultTargets() {}

    /** Adds the default targets if this compass hasn't had them yet. Server side. */
    public static void applyOnce(ItemStack stack, EntityPlayer player) {
        NBTTagCompound tag = stack.getTagCompound();
        if (tag != null && tag.getBoolean(TAG_DEFAULTS_ADDED)) return;
        if (tag == null) {
            tag = new NBTTagCompound();
            stack.setTagCompound(tag);
        }
        tag.setBoolean(TAG_DEFAULTS_ADDED, true);

        boolean added = false;
        for (String entry : ForgeConfigHandler.server.defaultTargets) {
            Target target = parse(entry, player);
            if (target != null) added |= CompassTargets.addTarget(stack, target);
        }

        // The biome the player stands in becomes the selected target, so the needle points somewhere right away.
        if (ForgeConfigHandler.server.recordStartingBiome) {
            Target here = BiomeRecorder.currentBiome(player);
            if (here != null) {
                added |= CompassTargets.addTarget(stack, here);
                CompassTargets.setSelected(stack, CompassTargets.indexOf(stack, here));
            }
        }
        if (added) TargetResolver.trigger(player);
    }

    /** The target an entry describes, positioned at the player (only shown in debug mode), or null if invalid. */
    private static Target parse(String entry, EntityPlayer player) {
        String[] parts = entry.trim().split(";");
        if (parts.length != 3) return invalid(entry, "expected kind;dimension;id");
        String kind = parts[0].trim().toLowerCase();
        String id = parts[2].trim();
        int dim;
        try {
            dim = Integer.parseInt(parts[1].trim());
        } catch (NumberFormatException e) {
            return invalid(entry, "dimension must be a number");
        }
        int x = (int) Math.floor(player.posX);
        int z = (int) Math.floor(player.posZ);

        if (Target.KIND_BIOME.equals(kind)) {
            World world = DimensionManager.getWorld(dim);
            Biome biome = BiomeLookup.byName(world != null ? world : player.world, id);
            if (biome == null) return invalid(entry, "unknown biome");
            return new Target(Target.KIND_BIOME, biome.getRegistryName().toString(), BiomeLookup.getName(biome), dim, x, z);
        }
        if (Target.KIND_STRUCTURE.equals(kind)) {
            return new Target(Target.KIND_STRUCTURE, id, id, dim, x, z);
        }
        return invalid(entry, "kind must be biome or structure");
    }

    private static Target invalid(String entry, String reason) {
        if (REPORTED.add(entry)) PlunderedPaths.LOGGER.warn("Ignoring Default Targets entry \"{}\": {}", entry, reason);
        return null;
    }
}
