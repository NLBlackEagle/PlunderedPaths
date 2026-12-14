package plunderedpaths.network;

import io.netty.buffer.ByteBuf;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import plunderedpaths.compass.LiveTargets;

/**
 * Server to client: where a target currently resolves to for this player (nearest instance), or that none was
 * found within range.
 */
public class MessageTargetPosition implements IMessage {

    private String key;
    private boolean found;
    private int x, z;

    public MessageTargetPosition() {}

    public MessageTargetPosition(String key, boolean found, int x, int z) {
        this.key = key;
        this.found = found;
        this.x = x;
        this.z = z;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        key = ByteBufUtils.readUTF8String(buf);
        found = buf.readBoolean();
        x = buf.readInt();
        z = buf.readInt();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        ByteBufUtils.writeUTF8String(buf, key);
        buf.writeBoolean(found);
        buf.writeInt(x);
        buf.writeInt(z);
    }

    public static class Handler implements IMessageHandler<MessageTargetPosition, IMessage> {
        @Override
        public IMessage onMessage(MessageTargetPosition message, MessageContext ctx) {
            LiveTargets.set(message.key, message.found, message.x, message.z);
            return null;
        }
    }
}
