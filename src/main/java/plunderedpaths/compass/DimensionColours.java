package plunderedpaths.compass;

import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextFormatting;
import plunderedpaths.PlunderedPaths;
import plunderedpaths.handlers.ForgeConfigHandler;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Config "Dimension Colours": the text colour of each dimension, for target and dimension names.
 * Used on both sides: by the client for tooltips and the scroll line, by the server for action bar messages.
 * Parsed again whenever the config array changes (in-game config edits replace it).
 */
public final class DimensionColours {

    /** Names of targets in a dimension without a colour. */
    public static final TextFormatting DEFAULT_TARGET = TextFormatting.GOLD;
    /** Dimension names of a dimension without a colour. */
    public static final TextFormatting DEFAULT_DIMENSION = TextFormatting.DARK_AQUA;

    private static final Set<String> REPORTED = new HashSet<>();
    private static String[] parsedFrom;
    private static Map<Integer, TextFormatting> colours = new HashMap<>();

    private DimensionColours() {}

    /** The configured colour of a dimension, or null if it has none. */
    public static TextFormatting get(int dim) {
        String[] entries = ForgeConfigHandler.display.dimensionColours;
        if (entries != parsedFrom) {
            colours = parse(entries);
            parsedFrom = entries;
        }
        return colours.get(dim);
    }

    /** A target's colour: structures in the structure colour, biomes in their dimension's colour. */
    public static TextFormatting forTarget(Target target) {
        return target.isStructure() ? structure() : forTarget(target.dim);
    }

    /** Config "Structure Colour", blue if unset or unknown. */
    public static TextFormatting structure() {
        String name = ForgeConfigHandler.display.structureColour;
        TextFormatting colour = name == null ? null : TextFormatting.getValueByName(name.trim().toLowerCase());
        if (colour != null && colour.isColor()) return colour;
        invalid("Structure Colour=" + name, "unknown colour");
        return TextFormatting.BLUE;
    }

    /** A biome's name colour: its dimension's. */
    public static TextFormatting forTarget(int dim) {
        TextFormatting colour = get(dim);
        return colour != null ? colour : DEFAULT_TARGET;
    }

    public static TextFormatting forDimension(int dim) {
        TextFormatting colour = get(dim);
        return colour != null ? colour : DEFAULT_DIMENSION;
    }

    /** A target's name in its colour, for messages the server sends. */
    public static ITextComponent name(Target target) {
        ITextComponent text = new TextComponentString(target.getDisplayName());
        text.getStyle().setColor(forTarget(target));
        return text;
    }

    /** A biome or target name in its dimension's colour, for messages the server sends. */
    public static ITextComponent name(String name, int dim) {
        ITextComponent text = new TextComponentString(name);
        text.getStyle().setColor(forTarget(dim));
        return text;
    }

    /** Colour of the text around coloured names, in the action bar and tooltips. */
    public static final TextFormatting LABEL = TextFormatting.GRAY;

    /** A message to show in the action bar: label coloured, with names coloured as given. */
    public static ITextComponent label(ITextComponent message) {
        message.getStyle().setColor(LABEL);
        return message;
    }

    private static Map<Integer, TextFormatting> parse(String[] entries) {
        Map<Integer, TextFormatting> map = new HashMap<>();
        for (String entry : entries) {
            String[] parts = entry.trim().split(";");
            if (parts.length != 2) {
                invalid(entry, "expected dimension;colour");
                continue;
            }
            int dim;
            try {
                dim = Integer.parseInt(parts[0].trim());
            } catch (NumberFormatException e) {
                invalid(entry, "dimension must be a number");
                continue;
            }
            TextFormatting colour = TextFormatting.getValueByName(parts[1].trim().toLowerCase());
            if (colour == null || !colour.isColor()) {
                invalid(entry, "unknown colour");
                continue;
            }
            map.put(dim, colour);
        }
        return map;
    }

    private static void invalid(String entry, String reason) {
        if (REPORTED.add(entry)) PlunderedPaths.LOGGER.warn("Ignoring Dimension Colours entry \"{}\": {}", entry, reason);
    }
}
