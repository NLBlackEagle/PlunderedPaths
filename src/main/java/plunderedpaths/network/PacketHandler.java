package plunderedpaths.network;

import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;
import plunderedpaths.PlunderedPaths;

public final class PacketHandler {

    public static final SimpleNetworkWrapper CHANNEL = NetworkRegistry.INSTANCE.newSimpleChannel(PlunderedPaths.MODID);

    private PacketHandler() {}

    public static void init() {
        int id = 0;
        CHANNEL.registerMessage(MessageSelectTarget.Handler.class, MessageSelectTarget.class, id++, Side.SERVER);
        CHANNEL.registerMessage(MessageDebugMode.Handler.class, MessageDebugMode.class, id++, Side.CLIENT);
        CHANNEL.registerMessage(MessageTargetPosition.Handler.class, MessageTargetPosition.class, id++, Side.CLIENT);
    }
}
