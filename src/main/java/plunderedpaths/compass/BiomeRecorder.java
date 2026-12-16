package plunderedpaths.compass;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.biome.Biome;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import plunderedpaths.PlunderedPaths;
import plunderedpaths.compass.search.TargetResolver;
import plunderedpaths.config.BiomeLists;
import plunderedpaths.handlers.ForgeConfigHandler;
import plunderedpaths.item.ItemCompass;

/**
 * Records the biome a player stands in into their compasses: automatically for every compass they carry
 * (recording mode AUTOMATIC), or into the held compass on right-click (any mode).
 */
@Mod.EventBusSubscriber(modid = PlunderedPaths.MODID)
public final class BiomeRecorder {

    public enum RecordingMode {
        /** Right-click with the compass records the current biome. */
        MANUAL,
        /** Every compass in the inventory records each new biome the player enters. Right-click still works. */
        AUTOMATIC
    }

    private static final int CHECK_INTERVAL = 10;

    private BiomeRecorder() {}

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        EntityPlayer player = event.player;
        if (player.world.isRemote || player.isSpectator()) return;
        if (ForgeConfigHandler.server.recordingMode != RecordingMode.AUTOMATIC) return;
        if ((player.ticksExisted + player.getEntityId()) % CHECK_INTERVAL != 0) return;

        Target target = currentBiome(player);
        if (target == null) return;

        boolean recorded = false;
        for (int i = 0; i < player.inventory.getSizeInventory(); i++) {
            ItemStack stack = player.inventory.getStackInSlot(i);
            if (stack.getItem() instanceof ItemCompass) {
                recorded |= CompassTargets.addTarget(stack, target);
            }
        }

        if (recorded) TargetResolver.trigger(player);
        if (recorded && ForgeConfigHandler.server.showBiomeRecordedMessage) {
            player.sendStatusMessage(recordedMessage(player, target), true);
        }
    }

    /**
     * Manual recording: adds the current biome to one compass and always tells the player the result.
     * Server side only.
     */
    public static void recordInto(EntityPlayer player, ItemStack compass) {
        Biome here = BiomeLookup.getBiome(player.world, new BlockPos(player));
        Target target = currentBiome(player);
        if (target == null) {
            if (here != null) {
                player.sendStatusMessage(DimensionColours.label(new TextComponentTranslation("plunderedpaths.compass.not_recordable", DimensionColours.name(BiomeLookup.getName(here), player.dimension))), true);
            }
            return;
        }

        boolean added = CompassTargets.addTarget(compass, target);
        if (added) TargetResolver.trigger(player);
        ITextComponent message = added
                ? recordedMessage(player, target)
                : DimensionColours.label(new TextComponentTranslation("plunderedpaths.compass.already_recorded", DimensionColours.name(target.getDisplayName(), target.dim)));
        player.sendStatusMessage(message, true);
    }

    /**
     * "You record ...": when the player stands in a child that counted as its parent, a message naming both, by
     * child type (border, river, isle or other), or it looks like the compass recorded the wrong biome.
     */
    private static ITextComponent recordedMessage(EntityPlayer player, Target target) {
        Biome here = BiomeLookup.getBiome(player.world, new BlockPos(player));
        if (here != null && here.getRegistryName() != null && !here.getRegistryName().toString().equals(target.id)) {
            String childType = BiomeLists.getChildType(player.world, here);
            return DimensionColours.label(new TextComponentTranslation("plunderedpaths.compass.recorded." + childType,
                    DimensionColours.name(target.getDisplayName(), target.dim), DimensionColours.name(BiomeLookup.getName(here), target.dim)));
        }
        return DimensionColours.label(new TextComponentTranslation("plunderedpaths.compass.recorded",
                DimensionColours.name(target.getDisplayName(), target.dim)));
    }

    /**
     * The biome the player stands in, as a target at their position, or null if it can't be recorded.
     * Biomes listed as a child in the parent list resolve to their parent (see {@link BiomeLists}).
     */
    public static Target currentBiome(EntityPlayer player) {
        BlockPos pos = new BlockPos(player);
        Biome biome = BiomeLookup.getBiome(player.world, pos);
        if (biome == null || biome.getRegistryName() == null) return null;
        biome = BiomeLists.resolve(player.world, pos, biome);
        if (biome == null || biome.getRegistryName() == null) return null;
        return new Target(Target.KIND_BIOME, biome.getRegistryName().toString(), BiomeLookup.getName(biome),
                player.dimension, pos.getX(), pos.getZ());
    }
}
