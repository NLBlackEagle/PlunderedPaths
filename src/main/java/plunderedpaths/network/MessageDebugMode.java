package plunderedpaths.network;

import io.netty.buffer.ByteBuf;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import plunderedpaths.compass.DebugMode;

/**
 * Server to client: the player's debug mode, see {@link DebugMode}.
 */
public class MessageDebugMode implements IMessage {

    private boolean enabled;

    public MessageDebugMode() {}

    public MessageDebugMode(boolean enabled) {
        this.enabled = enabled;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        enabled = buf.readBoolean();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeBoolean(enabled);
    }

    /** Only sets a flag the render thread reads, so it needs no scheduling and no client classes. */
    public static class Handler implements IMessageHandler<MessageDebugMode, IMessage> {
        @Override
        public IMessage onMessage(MessageDebugMode message, MessageContext ctx) {
            DebugMode.clientEnabled = message.enabled;
            return null;
        }
    }
}
