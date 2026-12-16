package plunderedpaths.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.client.settings.IKeyConflictContext;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * The keys held while scrolling with a compass, set in the Controls menu (category Plundered Paths):
 * one to change target (default Ctrl), one to change dimension (default Shift). They are only held, never pressed
 * on their own, so they don't conflict with other bindings on the same key (Shift is also sneak).
 */
@SideOnly(Side.CLIENT)
public final class CompassKeys {

    private static final String CATEGORY = "key.categories.plunderedpaths";

    /** In game, and never in conflict: a held modifier can share its key. */
    private static final IKeyConflictContext MODIFIER = new IKeyConflictContext() {
        @Override
        public boolean isActive() {
            return Minecraft.getMinecraft().currentScreen == null;
        }

        @Override
        public boolean conflicts(IKeyConflictContext other) {
            return false;
        }
    };

    // Ctrl for the frequent one: Shift also sinks the player while flying.
    public static final KeyBinding TARGET = new KeyBinding("key.plunderedpaths.scroll_target", MODIFIER, Keyboard.KEY_LCONTROL, CATEGORY);
    public static final KeyBinding DIMENSION = new KeyBinding("key.plunderedpaths.scroll_dimension", MODIFIER, Keyboard.KEY_LSHIFT, CATEGORY);
    /** Pressed (not held): switch between the dimension's biomes and structures. */
    public static final KeyBinding KIND = new KeyBinding("key.plunderedpaths.switch_kind", KeyConflictContext.IN_GAME, Keyboard.KEY_LMENU, CATEGORY);

    private CompassKeys() {}

    public static void register() {
        ClientRegistry.registerKeyBinding(TARGET);
        ClientRegistry.registerKeyBinding(DIMENSION);
        ClientRegistry.registerKeyBinding(KIND);
    }

    /** Whether the key is held right now. Left Shift/Ctrl/Alt also accept the right one (and Ctrl Cmd on a Mac). */
    public static boolean isHeld(KeyBinding binding) {
        int code = binding.getKeyCode();
        if (code == Keyboard.KEY_NONE) return false;
        if (code < 0) return Mouse.isButtonDown(code + 100);
        if (Keyboard.isKeyDown(code)) return true;
        switch (code) {
            case Keyboard.KEY_LSHIFT:
                return Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);
            case Keyboard.KEY_LCONTROL:
                return Keyboard.isKeyDown(Keyboard.KEY_RCONTROL)
                        || (Minecraft.IS_RUNNING_ON_MAC && (Keyboard.isKeyDown(Keyboard.KEY_LMETA) || Keyboard.isKeyDown(Keyboard.KEY_RMETA)));
            case Keyboard.KEY_LMENU:
                return Keyboard.isKeyDown(Keyboard.KEY_RMENU);
            default:
                return false;
        }
    }

    /** The key's name for help lines: "Shift", "Ctrl", "Alt" for those keys, otherwise as the Controls menu shows it. */
    public static String name(KeyBinding binding) {
        switch (binding.getKeyCode()) {
            case Keyboard.KEY_LSHIFT:
            case Keyboard.KEY_RSHIFT:
                return I18n.format("plunderedpaths.key.shift");
            case Keyboard.KEY_LCONTROL:
            case Keyboard.KEY_RCONTROL:
                return I18n.format("plunderedpaths.key.ctrl");
            case Keyboard.KEY_LMENU:
            case Keyboard.KEY_RMENU:
                return I18n.format("plunderedpaths.key.alt");
            default:
                return binding.getDisplayName();
        }
    }
}
