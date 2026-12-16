package plunderedpaths.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import plunderedpaths.PlunderedPaths;
import plunderedpaths.compass.CompassTargets;
import plunderedpaths.compass.Target;
import plunderedpaths.compass.DimensionColours;
import plunderedpaths.item.ItemCompass;
import plunderedpaths.network.MessageSelectTarget;
import plunderedpaths.network.PacketHandler;

/**
 * While holding a compass: Ctrl + scroll cycles the targets in the selected dimension,
 * Shift + scroll switches dimension, Alt switches between its biomes and structures (keys set in the Controls menu,
 * see {@link CompassKeys}). Plain scrolling still switches hotbar slots. The action bar names the new target,
 * and after a dimension change its dimension too.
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
        // Keys set in the Controls menu.
        boolean byTarget = CompassKeys.isHeld(CompassKeys.TARGET);
        boolean byDimension = CompassKeys.isHeld(CompassKeys.DIMENSION);
        if (!byTarget && !byDimension) return;

        EnumHand hand = getCompassHand(player.getHeldItemMainhand(), player.getHeldItemOffhand());
        if (hand == null) return;
        event.setCanceled(true);

        ItemStack stack = player.getHeldItem(hand);
        int count = CompassTargets.getTargetCount(stack);
        if (count == 0) {
            mc.ingameGUI.setOverlayMessage(DimensionColours.label(new TextComponentTranslation("plunderedpaths.compass.no_targets")), false);
            return;
        }

        int step = wheel > 0 ? -1 : 1;
        int next = byTarget ? CompassTargets.stepWithinDimension(stack, step) : CompassTargets.stepDimension(stack, step);
        if (next < 0) return;

        CompassTargets.setSelected(stack, next); // show it right away, the server confirms
        PacketHandler.CHANNEL.sendToServer(new MessageSelectTarget(hand, next));

        mc.ingameGUI.setOverlayMessage(new TextComponentString(TargetText.targetingWithPosition(stack, next, !byTarget)), false);
    }

    /** Alt (pressed, not held) while holding a compass: switch between the dimension's biomes and structures. */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        while (CompassKeys.KIND.isPressed()) {
            EntityPlayerSP player = mc.player;
            if (player == null || mc.currentScreen != null) return;
            EnumHand hand = getCompassHand(player.getHeldItemMainhand(), player.getHeldItemOffhand());
            if (hand == null) return;

            ItemStack stack = player.getHeldItem(hand);
            Target current = CompassTargets.getSelectedTarget(stack);
            if (current == null) {
                mc.ingameGUI.setOverlayMessage(DimensionColours.label(new TextComponentTranslation("plunderedpaths.compass.no_targets")), false);
                return;
            }
            int next = CompassTargets.switchKind(stack);
            if (next < 0) {
                // Only one kind here: say the other one is missing.
                String missing = current.isStructure() ? "biome" : "structure";
                mc.ingameGUI.setOverlayMessage(new TextComponentString(DimensionColours.LABEL + I18n.format(
                        "plunderedpaths.compass.none_of_kind." + missing, TargetText.colouredDimensionIn(current.dim))), false);
                return;
            }
            CompassTargets.setSelected(stack, next);
            PacketHandler.CHANNEL.sendToServer(new MessageSelectTarget(hand, next));
            mc.ingameGUI.setOverlayMessage(new TextComponentString(TargetText.targetingWithPosition(stack, next, true)), false);
        }
    }

    private static EnumHand getCompassHand(ItemStack main, ItemStack off) {
        if (main.getItem() instanceof ItemCompass) return EnumHand.MAIN_HAND;
        if (off.getItem() instanceof ItemCompass) return EnumHand.OFF_HAND;
        return null;
    }
}
