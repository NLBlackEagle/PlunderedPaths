package plunderedpaths.compass;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import plunderedpaths.PlunderedPaths;
import plunderedpaths.compass.search.TargetResolver;
import plunderedpaths.handlers.ForgeConfigHandler;
import plunderedpaths.item.ItemCompass;

/**
 * Config "Switch Target On Dimension Change": on entering a dimension, every compass the player carries whose selected
 * target lies elsewhere switches to a target of the new dimension: the one last selected there, its first one there,
 * or else the biome the player arrives in, recorded on the spot. Otherwise the needle would spin until the player scrolls.
 */
@Mod.EventBusSubscriber(modid = PlunderedPaths.MODID)
public final class DimensionSwitch {

    private DimensionSwitch() {}

    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        EntityPlayer player = event.player;
        if (player.world.isRemote || !ForgeConfigHandler.server.switchOnDimensionChange) return;

        int dim = event.toDim;
        Target here = null;
        boolean changed = false;
        for (int i = 0; i < player.inventory.getSizeInventory(); i++) {
            ItemStack stack = player.inventory.getStackInSlot(i);
            if (!(stack.getItem() instanceof ItemCompass)) continue;
            Target selected = CompassTargets.getSelectedTarget(stack);
            if (selected != null && selected.dim == dim) continue;

            int index = CompassTargets.indexForDimension(stack, dim);
            if (index < 0) {
                if (here == null) here = BiomeRecorder.currentBiome(player);
                if (here == null || here.dim != dim) continue;
                CompassTargets.addTarget(stack, here);
                index = CompassTargets.indexOf(stack, here);
            }
            if (index >= 0) {
                CompassTargets.setSelected(stack, index);
                changed = true;
            }
        }
        if (changed) TargetResolver.triggerAll(player);
    }
}
