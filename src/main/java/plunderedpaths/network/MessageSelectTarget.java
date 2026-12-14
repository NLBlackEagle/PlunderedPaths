package plunderedpaths.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import plunderedpaths.compass.CompassTargets;
import plunderedpaths.compass.search.TargetResolver;
import plunderedpaths.item.ItemCompass;

/**
 * Client to server: select a target on the compass in the given hand.
 */
public class MessageSelectTarget implements IMessage {

    private EnumHand hand;
    private int index;

    public MessageSelectTarget() {}

    public MessageSelectTarget(EnumHand hand, int index) {
        this.hand = hand;
        this.index = index;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        hand = buf.readBoolean() ? EnumHand.OFF_HAND : EnumHand.MAIN_HAND;
        index = buf.readInt();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeBoolean(hand == EnumHand.OFF_HAND);
        buf.writeInt(index);
    }

    public static class Handler implements IMessageHandler<MessageSelectTarget, IMessage> {
        @Override
        public IMessage onMessage(MessageSelectTarget message, MessageContext ctx) {
            EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> {
                ItemStack stack = player.getHeldItem(message.hand);
                if (!(stack.getItem() instanceof ItemCompass)) return;
                if (message.index < 0 || message.index >= CompassTargets.getTargetCount(stack)) return;
                CompassTargets.setSelected(stack, message.index);
                TargetResolver.trigger(player);
            });
            return null;
        }
    }
}
