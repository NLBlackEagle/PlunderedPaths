package plunderedpaths.client;

import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.DimensionType;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import plunderedpaths.compass.CompassTargets;
import plunderedpaths.compass.DebugMode;
import plunderedpaths.compass.DimensionColours;
import plunderedpaths.compass.LiveTargets;
import plunderedpaths.compass.Target;

/**
 * Client-side text for targets: names, dimension names, the selected-target line.
 */
@SideOnly(Side.CLIENT)
public final class TargetText {

    private TargetText() {}

    /** Colour of the text around coloured names. */
    private static final TextFormatting LABEL = DimensionColours.LABEL;

    /** Colour of key names in help lines. */
    private static final TextFormatting KEY = TextFormatting.YELLOW;

    /**
     * "Plains [Overworld]": the name in its dimension's colour, the dimension also bold.
     * Structures: "Mansion in the Overworld", the name in the structure colour.
     */
    public static String targeting(Target target) {
        String text = target.isStructure()
                ? I18n.format("plunderedpaths.compass.targeting.structure", colouredName(target), colouredDimensionIn(target.dim))
                : I18n.format("plunderedpaths.compass.targeting", colouredName(target), colouredDimension(target.dim));
        return LABEL + text + debugCoords(target);
    }

    /** "the Overworld", bold, in the dimension's colour, followed by the label colour. */
    public static String colouredDimensionIn(int dim) {
        return DimensionColours.forDimension(dim) + "" + TextFormatting.BOLD + dimensionNameIn(dim) + TextFormatting.RESET + LABEL;
    }

    /**
     * A help line: the lang text in grey with the key name ({@code %s}) highlighted, e.g. "Ctrl + scroll: change target".
     */
    public static String help(String langKey, String keyName) {
        return TextFormatting.GRAY + I18n.format(langKey, KEY + keyName + TextFormatting.GRAY);
    }

    /** "Hold Shift for info". */
    public static String shiftHint() {
        return TextFormatting.DARK_GRAY + I18n.format("plunderedpaths.help.shift", KEY + I18n.format("plunderedpaths.key.shift") + TextFormatting.DARK_GRAY);
    }

    /** "Plains", for switching targets within a dimension: the colour already tells the dimension. */
    public static String targetingShort(Target target) {
        return LABEL + I18n.format("plunderedpaths.compass.targeting.short", colouredName(target)) + debugCoords(target);
    }

    /** The live name in its dimension's colour, followed by the label colour. */
    public static String colouredName(Target target) {
        return DimensionColours.forTarget(target) + liveName(target) + TextFormatting.RESET + LABEL;
    }

    /** The dimension name, bold, in its colour, followed by the label colour. */
    public static String colouredDimension(int dim) {
        return DimensionColours.forDimension(dim) + "" + TextFormatting.BOLD + dimensionName(dim) + TextFormatting.RESET + LABEL;
    }

    /** The target's name, marked if it currently resolves into the ancient lands (known only once resolved). */
    public static String liveName(Target target) {
        return name(target, LiveTargets.isAncient(target));
    }

    /** The target's name, followed by the ancient marker ("✦") if {@code ancient}. */
    public static String name(Target target, boolean ancient) {
        return ancient ? target.getDisplayName() + " " + I18n.format("plunderedpaths.ancient.marker") : target.getDisplayName();
    }

    /**
     * The compass line under the selected target: {@code plunderedpaths.compass.<ancient|wilds>.<set>} for the
     * world's flavour set. Empty without a set or key.
     */
    public static String compassFlavour(LiveTargets.Position live) {
        if (live.flavour.isEmpty()) return "";
        String key = "plunderedpaths.compass." + (live.ancient ? "ancient" : "wilds") + "." + live.flavour;
        return I18n.hasKey(key) ? I18n.format(key) : "";
    }

    /**
     * A lore line for a note, picked by its target from {@code plunderedpaths.coordinates.lore.<ancient|wilds>.<set>.0},
     * {@code .1}, ... for the flavour set it was written with, so every note keeps its line. Empty without a set or lines.
     */
    public static String noteLore(Target target) {
        if (target.flavour.isEmpty()) return "";
        String prefix = "plunderedpaths.coordinates.lore." + (target.ancient ? "ancient" : "wilds") + "." + target.flavour + ".";
        int count = 0;
        while (I18n.hasKey(prefix + count)) count++;
        if (count == 0) return "";
        int pick = Math.floorMod(31 * (31 * target.id.hashCode() + target.x) + target.z, count);
        return I18n.format(prefix + pick);
    }

    /**
     * The line of a loot note still being written: one of {@code plunderedpaths.coordinates.pending.0}, {@code .1}, ...
     * picked by the note's id, so it doesn't change while the tooltip is open.
     */
    public static String pendingLine(String id) {
        String prefix = "plunderedpaths.coordinates.pending.";
        int count = 0;
        while (I18n.hasKey(prefix + count)) count++;
        if (count == 0) return "";
        return I18n.format(prefix + Math.floorMod(id.hashCode(), count));
    }

    /**
     * While debug mode is on ({@code /plunderedpaths debug}): where the compass points ("[x, z]"), that nothing was
     * found, or, before the server resolved it, where it was recorded. Otherwise empty.
     */
    public static String debugCoords(Target target) {
        if (!DebugMode.clientEnabled) return "";
        LiveTargets.Position pos = LiveTargets.get(target);
        String text;
        if (pos == null) text = I18n.format("plunderedpaths.debug.coords_recorded", target.x, target.z);
        else if (pos.found) text = I18n.format("plunderedpaths.debug.coords", pos.x, pos.z);
        else text = I18n.format("plunderedpaths.debug.not_found");
        return TextFormatting.GRAY + " " + text;
    }

    /** "X [Dimension] 12/87": the selected target and its position within its dimension. */
    public static String targetingWithPosition(ItemStack stack, int index) {
        return targetingWithPosition(stack, index, true);
    }

    /** As {@link #targetingWithPosition(ItemStack, int)}, leaving out the dimension if {@code withDimension} is false. */
    public static String targetingWithPosition(ItemStack stack, int index, boolean withDimension) {
        Target target = CompassTargets.getTargets(stack).get(index);
        int[] position = CompassTargets.positionInDimension(stack, index);
        return (withDimension ? targeting(target) : targetingShort(target))
                + TextFormatting.GRAY + " " + I18n.format("plunderedpaths.compass.position", position[0], position[1]);
    }

    /** Lang key {@code plunderedpaths.dimension.<name>} if present, else the dimension's own name made readable. */
    public static String dimensionName(int dim) {
        String name = typeName(dim);
        if (name == null) return I18n.format("plunderedpaths.dimension.unknown", dim);

        String key = "plunderedpaths.dimension." + name;
        return I18n.hasKey(key) ? I18n.format(key) : readable(name);
    }

    /**
     * The dimension's name after "in": lang key {@code plunderedpaths.dimension.in.<name>} ("the Overworld") if
     * present, else {@link #dimensionName}.
     */
    public static String dimensionNameIn(int dim) {
        String name = typeName(dim);
        String key = "plunderedpaths.dimension.in." + name;
        return name != null && I18n.hasKey(key) ? I18n.format(key) : dimensionName(dim);
    }

    private static String typeName(int dim) {
        try {
            DimensionType type = DimensionManager.getProviderType(dim);
            return type != null ? type.getName() : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String readable(String name) {
        StringBuilder out = new StringBuilder();
        boolean upper = true;
        for (char c : name.replace('_', ' ').toCharArray()) {
            out.append(upper ? Character.toUpperCase(c) : c);
            upper = c == ' ';
        }
        return out.toString();
    }
}
