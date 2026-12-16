package plunderedpaths.command;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.item.ItemStack;
import plunderedpaths.compass.CompassTargets;
import plunderedpaths.compass.DebugMode;
import plunderedpaths.compass.Target;
import plunderedpaths.compass.search.StructureCache;
import plunderedpaths.config.VanillaStructureList;
import plunderedpaths.compass.search.TargetResolver;
import plunderedpaths.item.ItemCompass;
import plunderedpaths.item.ItemCoordinates;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.List;

/**
 * Ops only, for the player running it:
 * <ul>
 *     <li>{@code /plunderedpaths debug [on|off]}: toggles or sets debug mode.</li>
 *     <li>{@code /plunderedpaths addtarget structure <name>}: adds a structure target (Village, Stronghold, Temple,
 *     Mansion, Monument, Fortress, EndCity, Mineshaft) to the held compass or Forgotten Coordinates, until structure
 *     coordinates come from loot.</li>
 * </ul>
 */
public class CommandPlunderedPaths extends CommandBase {

    @Override
    public String getName() {
        return "plunderedpaths";
    }

    @Override
    public String getUsage(ICommandSender sender) {
        return "commands.plunderedpaths.usage";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 2;
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        if (args.length == 3 && "addtarget".equalsIgnoreCase(args[0]) && "structure".equalsIgnoreCase(args[1])) {
            addStructure(getCommandSenderAsPlayer(sender), args[2]);
            return;
        }
        if (args.length == 1 && "clearstructures".equalsIgnoreCase(args[0])) {
            int count = 0;
            for (net.minecraft.world.WorldServer world : server.worlds) count += StructureCache.get(world).clear();
            sender.sendMessage(new TextComponentTranslation("commands.plunderedpaths.clearstructures", count));
            return;
        }
        if (args.length < 1 || args.length > 2 || !"debug".equalsIgnoreCase(args[0])) {
            throw new WrongUsageException(getUsage(sender));
        }
        EntityPlayerMP player = getCommandSenderAsPlayer(sender);

        boolean enabled;
        if (args.length == 1) {
            enabled = !DebugMode.isEnabled(player);
        } else if ("on".equalsIgnoreCase(args[1])) {
            enabled = true;
        } else if ("off".equalsIgnoreCase(args[1])) {
            enabled = false;
        } else {
            throw new WrongUsageException(getUsage(sender));
        }

        DebugMode.setEnabled(player, enabled);
        sender.sendMessage(new TextComponentTranslation(enabled ? "commands.plunderedpaths.debug.on" : "commands.plunderedpaths.debug.off"));
    }

    private static void addStructure(EntityPlayerMP player, String name) {
        ItemStack compass = player.getHeldItemMainhand();
        if (!holdsTargets(compass)) compass = player.getHeldItemOffhand();
        if (!holdsTargets(compass)) {
            player.sendMessage(new TextComponentTranslation("commands.plunderedpaths.addtarget.no_compass"));
            return;
        }
        String type = VanillaStructureList.canonical(name);
        if (type != null) name = type;
        Target target = new Target(Target.KIND_STRUCTURE, name, VanillaStructureList.displayName(name), player.dimension,
                (int) Math.floor(player.posX), (int) Math.floor(player.posZ));
        boolean added = CompassTargets.addTarget(compass, target);
        if (added) TargetResolver.trigger(player);
        player.sendMessage(new TextComponentTranslation(added ? "commands.plunderedpaths.addtarget.added" : "commands.plunderedpaths.addtarget.exists", name));
    }

    private static boolean holdsTargets(ItemStack stack) {
        return stack.getItem() instanceof ItemCompass || stack.getItem() instanceof ItemCoordinates;
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args, @Nullable BlockPos targetPos) {
        if (args.length == 1) return getListOfStringsMatchingLastWord(args, "debug", "addtarget", "clearstructures");
        if (args.length == 2 && "debug".equalsIgnoreCase(args[0])) return getListOfStringsMatchingLastWord(args, "on", "off");
        if (args.length == 2 && "addtarget".equalsIgnoreCase(args[0])) return getListOfStringsMatchingLastWord(args, "structure");
        if (args.length == 3 && "addtarget".equalsIgnoreCase(args[0])) {
            return getListOfStringsMatchingLastWord(args, "Village", "Stronghold", "Temple", "Mansion", "Monument", "Fortress", "EndCity", "Mineshaft");
        }
        return Collections.emptyList();
    }
}
