package plunderedpaths.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import plunderedpaths.PlunderedPaths;
import plunderedpaths.compass.CompassTargets;
import plunderedpaths.item.ItemCompass;
import plunderedpaths.network.MessageSelectTarget;
import plunderedpaths.network.PacketHandler;

/**
 * While holding a compass: Shift + scroll cycles the targets in the selected dimension,
 * Ctrl + scroll switches dimension. Plain scrolling still switches hotbar slots.
 */
@Mod.EventBusSubscriber(modid = PlunderedPaths.MODID, value = Side.CLIENT)
public final class CompassScrollHandler {

    private CompassScrollHandler() {}

    @SubscribeEvent
    public static void onMouse(MouseEvent event) {
        int wheel = event.getDwheel();
        if (wheel == 0) return;

        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayerSP player = mc.player;
        if (player == null || mc.currentScreen != null) return;
        boolean shift = GuiScreen.isShiftKeyDown();
        boolean ctrl = GuiScreen.isCtrlKeyDown();
        if (!shift && !ctrl) return;

        EnumHand hand = getCompassHand(player.getHeldItemMainhand(), player.getHeldItemOffhand());
        if (hand == null) return;
        event.setCanceled(true);

        ItemStack stack = player.getHeldItem(hand);
        int count = CompassTargets.getTargetCount(stack);
        if (count == 0) {
            mc.ingameGUI.setOverlayMessage(new TextComponentTranslation("plunderedpaths.compass.no_targets"), false);
            return;
        }

        int step = wheel > 0 ? -1 : 1;
        int next = shift ? CompassTargets.stepWithinDimension(stack, step) : CompassTargets.stepDimension(stack, step);
        if (next < 0) return;

        CompassTargets.setSelected(stack, next); // show it right away, the server confirms
        PacketHandler.CHANNEL.sendToServer(new MessageSelectTarget(hand, next));

        mc.ingameGUI.setOverlayMessage(new TextComponentString(TargetText.targetingWithPosition(stack, next)), false);
    }

    private static EnumHand getCompassHand(ItemStack main, ItemStack off) {
        if (main.getItem() instanceof ItemCompass) return EnumHand.MAIN_HAND;
        if (off.getItem() instanceof ItemCompass) return EnumHand.OFF_HAND;
        return null;
    }
}
