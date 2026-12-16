package plunderedpaths.compass;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.server.SPacketTitle;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.translation.I18n;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import plunderedpaths.PlunderedPaths;
import plunderedpaths.compass.search.ImageHearts;
import plunderedpaths.compass.search.TargetResolver;
import plunderedpaths.handlers.ForgeConfigHandler;
import plunderedpaths.item.ItemCompass;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Config "Arrival Message": tells a player when they reach the selected target of a compass in their hotbar or
 * offhand. A biome is reached on entering it (as it would record, so a border counts as its parent), a structure
 * within "Structure Arrival Radius" of where the compass points.
 * <p>
 * Only on arriving: a target first seen while the player already stands in it (just selected, a new compass's
 * starting biome) doesn't count. Once arrived, a target stays quiet until it has been deselected (another target
 * selected, or the compass put away) and the player has left the {@link #TILE}-block tile they arrived in, in either
 * order. Kept while the player is online in this dimension.
 * <p>
 * Texts: {@code plunderedpaths.arrival.<ancient|wilds>.<set>} (subtitle) and
 * {@code plunderedpaths.arrival.actionbar.<ancient|wilds>.<set>} for the world's flavour set, where ancient = the
 * player stands in a painted area; without those keys the general {@code plunderedpaths.arrival.subtitle} and
 * {@code plunderedpaths.arrival.actionbar}. Structures always use {@code plunderedpaths.arrival.structure} and
 * {@code plunderedpaths.arrival.actionbar.structure}, not bound to where they stand.
 */
@Mod.EventBusSubscriber(modid = PlunderedPaths.MODID)
public final class Arrival {

    private static final int CHECK_INTERVAL = 10;
    /** Size of the tile (in blocks) the player must leave after arriving: the biome search's tile. */
    private static final int TILE = 512;

    private static final class State {
        boolean inside;
        boolean armed;
    }

    /** A target the player arrived at: quiet until deselected and the arrival tile left. */
    private static final class Arrived {
        final int tileX, tileZ;
        boolean deselected;

        Arrived(int tileX, int tileZ) {
            this.tileX = tileX;
            this.tileZ = tileZ;
        }
    }

    /** Per player: the carried targets being watched. */
    private static final Map<UUID, Map<String, State>> PLAYERS = new HashMap<>();
    /** Per player: targets arrived at, also while not selected. */
    private static final Map<UUID, Map<String, Arrived>> ARRIVED = new HashMap<>();

    private Arrival() {}

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        EntityPlayer player = event.player;
        if (player.world.isRemote || !(player instanceof EntityPlayerMP) || player.isSpectator()) return;
        if (ForgeConfigHandler.server.arrivalMessage == 0) return;
        if ((player.ticksExisted + player.getEntityId()) % CHECK_INTERVAL != 0) return;

        Map<String, Target> carried = new HashMap<>();
        for (int i = 0; i < 9; i++) addSelected(player.inventory.getStackInSlot(i), player, carried);
        addSelected(player.getHeldItemOffhand(), player, carried);

        Map<String, State> states = PLAYERS.computeIfAbsent(player.getUniqueID(), k -> new HashMap<>());
        states.keySet().retainAll(carried.keySet());
        Map<String, Arrived> arrivedAt = ARRIVED.computeIfAbsent(player.getUniqueID(), k -> new HashMap<>());
        int tileX = Math.floorDiv((int) Math.floor(player.posX), TILE);
        int tileZ = Math.floorDiv((int) Math.floor(player.posZ), TILE);
        // Arrivals count again once deselected and the arrival tile is left.
        arrivedAt.values().removeIf(a -> a.deselected && (a.tileX != tileX || a.tileZ != tileZ));
        for (Map.Entry<String, Arrived> entry : arrivedAt.entrySet()) {
            if (!carried.containsKey(entry.getKey())) entry.getValue().deselected = true;
        }
        if (carried.isEmpty()) return;

        Target here = null;
        boolean hereLooked = false;
        Set<String> arrived = new HashSet<>();
        for (Map.Entry<String, Target> entry : carried.entrySet()) {
            Target target = entry.getValue();
            boolean inside;
            if (Target.KIND_BIOME.equals(target.kind)) {
                if (!hereLooked) {
                    here = BiomeRecorder.currentBiome(player);
                    hereLooked = true;
                }
                inside = here != null && here.id.equals(target.id);
            } else {
                int[] pos = TargetResolver.getResolved(player, entry.getKey());
                long radius = ForgeConfigHandler.server.structureArrivalRadius;
                double dx = pos == null ? 0 : pos[0] + 0.5 - player.posX;
                double dz = pos == null ? 0 : pos[1] + 0.5 - player.posZ;
                inside = pos != null && dx * dx + dz * dz <= radius * radius;
            }

            State state = states.get(entry.getKey());
            if (state == null) {
                // First seen: standing in it already isn't arriving.
                state = new State();
                state.inside = inside;
                state.armed = !inside;
                states.put(entry.getKey(), state);
                continue;
            }
            if (inside) {
                if (state.armed && !arrivedAt.containsKey(entry.getKey())) {
                    arrived.add(entry.getKey());
                    arrivedAt.put(entry.getKey(), new Arrived(tileX, tileZ));
                }
                state.armed = false;
            } else {
                state.armed = true;
            }
            state.inside = inside;
        }

        // Several compasses may arrive at once: one message.
        if (!arrived.isEmpty()) announce((EntityPlayerMP) player, carried.get(arrived.iterator().next()));
    }

    private static void addSelected(ItemStack stack, EntityPlayer player, Map<String, Target> carried) {
        if (!(stack.getItem() instanceof ItemCompass)) return;
        Target target = CompassTargets.getSelectedTarget(stack);
        if (target == null || target.dim != player.dimension) return;
        carried.put(LiveTargets.key(target.dim, target.kind, target.id), target);
    }

    private static void announce(EntityPlayerMP player, Target target) {
        boolean ancient = ImageHearts.isPainted(player.world, (int) Math.floor(player.posX), (int) Math.floor(player.posZ));
        String set = FlavourSets.get(player.world);
        String variant = (ancient ? "ancient" : "wilds") + "." + set;
        ITextComponent name = DimensionColours.name(target);

        // Structures: one general line, wherever they stand.
        if (target.isStructure()) {
            if (ForgeConfigHandler.server.arrivalMessage == 1) {
                player.sendStatusMessage(DimensionColours.label(new TextComponentTranslation("plunderedpaths.arrival.actionbar.structure", name)), true);
            } else {
                sendTitle(player, name, DimensionColours.label(new TextComponentTranslation("plunderedpaths.arrival.structure", name)));
            }
            return;
        }
        if (ForgeConfigHandler.server.arrivalMessage == 1) {
            String key = pick("plunderedpaths.arrival.actionbar." + variant, set, "plunderedpaths.arrival.actionbar");
            player.sendStatusMessage(DimensionColours.label(new TextComponentTranslation(key, name)), true);
            return;
        }
        String key = pick("plunderedpaths.arrival." + variant, set, "plunderedpaths.arrival.subtitle");
        sendTitle(player, name, DimensionColours.label(new TextComponentTranslation(key, name)));
    }

    private static void sendTitle(EntityPlayerMP player, ITextComponent name, ITextComponent subtitle) {
        player.connection.sendPacket(new SPacketTitle(10, 60, 20));
        player.connection.sendPacket(new SPacketTitle(SPacketTitle.Type.SUBTITLE, subtitle));
        player.connection.sendPacket(new SPacketTitle(SPacketTitle.Type.TITLE, name));
    }

    /**
     * The flavour key if the world has a set and the key exists, else the general one. Checked against the server's
     * own lang (en_us); a client without the key would show the raw key, so packs add both together.
     */
    @SuppressWarnings("deprecation")
    private static String pick(String flavourKey, String set, String generalKey) {
        return !set.isEmpty() && I18n.canTranslate(flavourKey) ? flavourKey : generalKey;
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        PLAYERS.remove(event.player.getUniqueID());
        ARRIVED.remove(event.player.getUniqueID());
    }

    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        PLAYERS.remove(event.player.getUniqueID());
        ARRIVED.remove(event.player.getUniqueID());
    }

    public static void clear() {
        PLAYERS.clear();
        ARRIVED.clear();
    }
}
