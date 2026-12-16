package plunderedpaths.item;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import plunderedpaths.PlunderedPaths;
import plunderedpaths.client.CompassKeys;
import plunderedpaths.client.TargetText;
import plunderedpaths.compass.BiomeRecorder;
import plunderedpaths.compass.CompassTargets;
import plunderedpaths.compass.DimensionColours;
import plunderedpaths.compass.LiveTargets;
import plunderedpaths.compass.DefaultTargets;
import plunderedpaths.compass.Target;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Wanderer's Compass. Its targets are stored on the stack, see {@link CompassTargets}.
 */
public class ItemCompass extends Item {

    /** Tooltip lists target counts for at most this many dimensions. */
    private static final int MAX_TOOLTIP_DIMENSIONS = 6;
    /** With Shift held, the tooltip lists this many entries around the selected one. */

    public ItemCompass(String name) {
        setRegistryName(PlunderedPaths.MODID, name);
        setTranslationKey(PlunderedPaths.MODID + "." + name);
        setMaxStackSize(1);
        setCreativeTab(CreativeTabs.TOOLS);
        addPropertyOverride(new ResourceLocation("angle"), new CompassAngle());
    }

    /** Right-click records the biome the player stands in. */
    @Override
    public ActionResult<ItemStack> onItemRightClick(World world, EntityPlayer player, EnumHand hand) {
        ItemStack stack = player.getHeldItem(hand);
        if (!world.isRemote) BiomeRecorder.recordInto(player, stack);
        return new ActionResult<>(EnumActionResult.SUCCESS, stack);
    }

    /** A new compass gets the configured default targets the first time it is in a player's inventory. */
    @Override
    public void onUpdate(ItemStack stack, World world, Entity entity, int slot, boolean selected) {
        if (!world.isRemote && entity instanceof EntityPlayer) DefaultTargets.applyOnce(stack, (EntityPlayer) entity);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, @Nullable World world, List<String> tooltip, ITooltipFlag flag) {
        List<Target> targets = CompassTargets.getTargets(stack);
        if (targets.isEmpty()) {
            tooltip.add(TextFormatting.GRAY + I18n.format("plunderedpaths.compass.no_targets"));
            tooltip.add(TargetText.help("plunderedpaths.compass.help.record", I18n.format("plunderedpaths.key.right_click")));
            return;
        }

        int selected = CompassTargets.getSelected(stack);
        if (selected >= 0) {
            tooltip.add("  " + TargetText.targetingWithPosition(stack, selected));
            // Where the target resolves to right now: the remnant (painted map) or the wilds. Nothing until resolved,
            // and a pack can blank either line in its lang file.
            LiveTargets.Position live = LiveTargets.get(targets.get(selected));
            if (live != null && live.found) {
                String line = TargetText.compassFlavour(live);
                if (!line.isEmpty()) tooltip.add(TextFormatting.DARK_PURPLE + "" + TextFormatting.ITALIC + "  " + line);
            }
        }

        // Count per dimension, biomes and structures apart, in list order (the list is sorted by dimension).
        Map<Integer, int[]> counts = new LinkedHashMap<>();
        for (Target target : targets) counts.computeIfAbsent(target.dim, k -> new int[2])[target.isStructure() ? 1 : 0]++;
        int shownDims = 0;
        for (Map.Entry<Integer, int[]> entry : counts.entrySet()) {
            if (shownDims++ == MAX_TOOLTIP_DIMENSIONS) {
                tooltip.add(TextFormatting.GRAY + "  " + I18n.format("plunderedpaths.compass.more_dimensions", counts.size() - MAX_TOOLTIP_DIMENSIONS));
                break;
            }
            int dim = entry.getKey();
            tooltip.add(DimensionColours.forDimension(dim) + "  " + I18n.format("plunderedpaths.compass.dimension_count",
                    TargetText.dimensionName(dim), countText(entry.getValue()[0], entry.getValue()[1])));
        }

        // Instructions only while Shift is held, one control per line.
        if (GuiScreen.isShiftKeyDown()) {
            tooltip.add(TargetText.help("plunderedpaths.compass.help.target", CompassKeys.name(CompassKeys.TARGET)));
            tooltip.add(TargetText.help("plunderedpaths.compass.help.dimension", CompassKeys.name(CompassKeys.DIMENSION)));
            tooltip.add(TargetText.help("plunderedpaths.compass.help.kind", CompassKeys.name(CompassKeys.KIND)));
            tooltip.add(TargetText.help("plunderedpaths.compass.help.record", I18n.format("plunderedpaths.key.right_click")));
        } else {
            tooltip.add(TargetText.shiftHint());
        }
    }

    /** "87 biomes, 4 structures", leaving out a kind with none. */
    @SideOnly(Side.CLIENT)
    private static String countText(int biomes, int structures) {
        String b = I18n.format(biomes == 1 ? "plunderedpaths.compass.count.biome" : "plunderedpaths.compass.count.biomes", biomes);
        String s = I18n.format(structures == 1 ? "plunderedpaths.compass.count.structure" : "plunderedpaths.compass.count.structures", structures);
        if (structures == 0) return b;
        if (biomes == 0) return s;
        return b + ", " + s;
    }
}
