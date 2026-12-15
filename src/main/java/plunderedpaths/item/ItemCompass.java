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
import plunderedpaths.client.TargetText;
import plunderedpaths.compass.BiomeRecorder;
import plunderedpaths.compass.CompassTargets;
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
    private static final int NEARBY_ENTRIES = 9;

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
            tooltip.add(TextFormatting.DARK_GRAY + I18n.format("plunderedpaths.compass.record_hint"));
            return;
        }

        int selected = CompassTargets.getSelected(stack);
        if (selected >= 0) {
            tooltip.add(TextFormatting.GOLD + TargetText.targetingWithPosition(stack, selected));
            // Where the target resolves to right now: the remnant (painted map) or the wilds. Nothing until resolved,
            // and a pack can blank either line in its lang file.
            LiveTargets.Position live = LiveTargets.get(targets.get(selected));
            if (live != null && live.found) {
                String line = TargetText.compassFlavour(live);
                if (!line.isEmpty()) tooltip.add(TextFormatting.DARK_PURPLE + "" + TextFormatting.ITALIC + "  " + line);
            }
        }

        // Count per dimension, in list order (the list is sorted by dimension).
        Map<Integer, Integer> counts = new LinkedHashMap<>();
        for (Target target : targets) counts.merge(target.dim, 1, Integer::sum);
        int shownDims = 0;
        for (Map.Entry<Integer, Integer> entry : counts.entrySet()) {
            if (shownDims++ == MAX_TOOLTIP_DIMENSIONS) {
                tooltip.add(TextFormatting.GRAY + "  " + I18n.format("plunderedpaths.compass.more_dimensions", counts.size() - MAX_TOOLTIP_DIMENSIONS));
                break;
            }
            tooltip.add(TextFormatting.DARK_AQUA + "  " + I18n.format("plunderedpaths.compass.dimension_count", TargetText.dimensionName(entry.getKey()), entry.getValue()));
        }

        // Shift: nearby locations. Ctrl: how to use it. Neither: how to see those, to keep the tooltip short.
        if (GuiScreen.isShiftKeyDown()) {
            addNearbyEntries(targets, selected < 0 ? 0 : selected, tooltip);
        } else if (GuiScreen.isCtrlKeyDown()) {
            tooltip.add(TextFormatting.DARK_GRAY + I18n.format("plunderedpaths.compass.scroll_hint"));
            tooltip.add(TextFormatting.DARK_GRAY + I18n.format("plunderedpaths.compass.record_hint"));
        } else {
            tooltip.add(TextFormatting.DARK_GRAY + I18n.format("plunderedpaths.compass.shift_hint"));
            tooltip.add(TextFormatting.DARK_GRAY + I18n.format("plunderedpaths.compass.ctrl_hint"));
        }
    }

    /** Up to {@link #NEARBY_ENTRIES} entries around the selected one, within its dimension. */
    @SideOnly(Side.CLIENT)
    private static void addNearbyEntries(List<Target> targets, int selected, List<String> tooltip) {
        int dim = targets.get(selected).dim;
        int first = selected;
        while (first > 0 && targets.get(first - 1).dim == dim) first--;
        int last = selected;
        while (last < targets.size() - 1 && targets.get(last + 1).dim == dim) last++;

        int from = Math.max(first, selected - NEARBY_ENTRIES / 2);
        int to = Math.min(last, from + NEARBY_ENTRIES - 1);
        from = Math.max(first, to - NEARBY_ENTRIES + 1);

        if (from > first) tooltip.add(TextFormatting.GRAY + "  ...");
        for (int i = from; i <= to; i++) {
            TextFormatting color = i == selected ? TextFormatting.YELLOW : TextFormatting.WHITE;
            tooltip.add(color + "  " + TargetText.liveName(targets.get(i)) + TargetText.debugCoords(targets.get(i)));
        }
        if (to < last) tooltip.add(TextFormatting.GRAY + "  ...");
    }
}
