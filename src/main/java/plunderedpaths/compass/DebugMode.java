package plunderedpaths.compass;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import plunderedpaths.PlunderedPaths;
import plunderedpaths.network.MessageDebugMode;
import plunderedpaths.network.PacketHandler;

/**
 * Per-player debug mode ({@code /plunderedpaths debug}): the player's client shows target coordinates.
 * Stored in the player's persisted data, so it survives relogging and death, and sent to the client on login.
 */
@Mod.EventBusSubscriber(modid = PlunderedPaths.MODID)
public final class DebugMode {

    private static final String TAG = PlunderedPaths.MODID + ":debug";

    /** Client side: whether this client's player has debug mode on. Set by {@link MessageDebugMode}. */
    public static volatile boolean clientEnabled = false;

    private DebugMode() {}

    public static boolean isEnabled(EntityPlayer player) {
        return persisted(player).getBoolean(TAG);
    }

    public static void setEnabled(EntityPlayerMP player, boolean enabled) {
        persisted(player).setBoolean(TAG, enabled);
        PacketHandler.CHANNEL.sendTo(new MessageDebugMode(enabled), player);
    }

    /** Always sent, so a client never keeps the state of a previous server. */
    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.player instanceof EntityPlayerMP) {
            PacketHandler.CHANNEL.sendTo(new MessageDebugMode(isEnabled(event.player)), (EntityPlayerMP) event.player);
        }
    }

    /** Forge keeps the PERSISTED_NBT_TAG compound across death and dimension changes. */
    private static NBTTagCompound persisted(EntityPlayer player) {
        NBTTagCompound data = player.getEntityData();
        if (!data.hasKey(EntityPlayer.PERSISTED_NBT_TAG)) data.setTag(EntityPlayer.PERSISTED_NBT_TAG, new NBTTagCompound());
        return data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
    }
}
