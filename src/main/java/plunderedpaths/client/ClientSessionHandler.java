package plunderedpaths.client;

import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import net.minecraftforge.fml.relauncher.Side;
import plunderedpaths.PlunderedPaths;
import plunderedpaths.compass.DebugMode;
import plunderedpaths.compass.LiveTargets;

/**
 * Forgets what the last server sent (resolved target positions, debug mode) on disconnect.
 */
@Mod.EventBusSubscriber(modid = PlunderedPaths.MODID, value = Side.CLIENT)
public final class ClientSessionHandler {

    private ClientSessionHandler() {}

    @SubscribeEvent
    public static void onDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        LiveTargets.clear();
        DebugMode.clientEnabled = false;
    }
}
