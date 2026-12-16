package plunderedpaths.handlers;

import net.minecraftforge.common.config.Config;
import net.minecraftforge.common.config.ConfigManager;
import net.minecraftforge.fml.client.event.ConfigChangedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import plunderedpaths.PlunderedPaths;
import plunderedpaths.compass.BiomeRecorder;

@Config(modid = PlunderedPaths.MODID)
public class ForgeConfigHandler {

	@Config.Comment("Server-Side Options")
	@Config.Name("Server Options")
	public static ServerConfig server = new ServerConfig();

	@Config.Comment("Display Options, read by both the server (action bar messages) and the client (tooltips)")
	@Config.Name("Display Options")
	public static DisplayConfig display = new DisplayConfig();

	public static class DisplayConfig {

		@Config.Comment("Text colour per dimension, for biome and dimension names in action bar messages and compass and note tooltips.\n" +
				"Format: dimension;colour. Colours: black, dark_blue, dark_green, dark_aqua, dark_red, dark_purple, gold, gray,\n" +
				"dark_gray, blue, green, aqua, red, light_purple, yellow, white. Unlisted dimensions use gold names and dark_aqua dimensions.")
		@Config.Name("Dimension Colours")
		public String[] dimensionColours = {
				"-1;red",
				"0;aqua",
				"1;light_purple",
				"3;dark_red",
				"111;dark_gray"
		};

		@Config.Comment("Text colour of structure names (Mansion, Village, ...), whatever their dimension. Same colours as above.")
		@Config.Name("Structure Colour")
		public String structureColour = "blue";
	}

	public static class ServerConfig {

		@Config.Comment("Chest loot tables that can contain Forgotten Coordinates, with the drop chance for each.\n" +
				"Format: lootTable;chance (chance from 0.0 to 1.0)")
		@Config.Name("Coordinate Loot Tables")
		public String[] coordinateLootTables = {
				"minecraft:chests/simple_dungeon;0.35",
				"minecraft:chests/abandoned_mineshaft;0.20",
				"minecraft:chests/desert_pyramid;0.30",
				"minecraft:chests/jungle_temple;0.35",
				"minecraft:chests/stronghold_library;0.50",
				"minecraft:chests/woodland_mansion;0.35"
		};

		@Config.Comment("How Forgotten Coordinates with biomes come to be. Copying, merging and adding notes to a compass always work.\n" +
				"0 = never, 1 = only found in loot, 2 = only written by right-clicking a blank note, 3 = both.")
		@Config.Name("Biome Coordinates")
		@Config.RangeInt(min = 0, max = 3)
		public int biomeCoordinates = 3;

		@Config.Comment("How Forgotten Coordinates with structures come to be (the types enabled in structures/vanilla.txt).\n" +
				"0 = never, 1 = only found in loot, 2 = only written by right-clicking a blank note inside a structure, 3 = both.\n" +
				"A note found in loot then leads to the nearest structure of its type.")
		@Config.Name("Structure Coordinates")
		@Config.RangeInt(min = 0, max = 3)
		public int structureCoordinates = 1;

		@Config.Comment("When both biome and structure notes come from loot: the share of loot notes that point to a structure.\n" +
				"A note holds either biomes or one structure, never both.")
		@Config.Name("Structure Note Share")
		@Config.RangeDouble(min = 0.0, max = 1.0)
		public double structureNoteShare = 0.25;

		@Config.Comment("Closest (in blocks) a Forgotten Coordinates note found in loot can point to, from where it was found.")
		@Config.Name("Loot Note Min Distance")
		@Config.RangeInt(min = 0, max = 100000)
		public int lootMinDistance = 2048;

		@Config.Comment("Furthest (in blocks) a Forgotten Coordinates note found in loot can point to, from where it was found.\n" +
				"Each entry of a note is the biome at a random spot between the min and max distance (isle, river and border\n" +
				"biomes count as their parent; loot_biomes.txt decides which biomes can be picked). Compasses then lead to\n" +
				"the nearest area of that biome.")
		@Config.Name("Loot Note Max Distance")
		@Config.RangeInt(min = 64, max = 100000)
		public int lootMaxDistance = 8192;

		@Config.Comment("How often a loot note picks a new random spot when somebody has already been near the spot it picked\n" +
				"(within the same 512x512 region), so notes lead to places nobody has been yet. Works in pre-generated worlds.\n" +
				"0 = always take the first spot. After the last try the spot is used anyway.")
		@Config.Name("Loot Note Attempts")
		@Config.RangeInt(min = 0, max = 50)
		public int lootAttempts = 5;

		@Config.Comment("The more a player has explored, the more entries the loot notes they find can hold: one more possible\n" +
				"entry for every this many regions (512x512 blocks, as in region files) the player has been near, over all\n" +
				"dimensions, each added with the Loot Note Extra Entry Chance. 200 regions is about the area of a circle\n" +
				"with a radius of 4096 blocks.")
		@Config.Name("Loot Note Explored Regions Per Entry")
		@Config.RangeInt(min = 1, max = 100000)
		public int lootExploredRegionsPerEntry = 200;

		@Config.Comment("Most entries one loot note can hold.")
		@Config.Name("Loot Note Max Entries")
		@Config.RangeInt(min = 1, max = 16)
		public int lootMaxEntries = 4;

		@Config.Comment("Chance (0.0 to 1.0) of each possible extra entry on a loot note.")
		@Config.Name("Loot Note Extra Entry Chance")
		@Config.RangeDouble(min = 0.0, max = 1.0)
		public double lootExtraEntryChance = 0.5;

		@Config.Comment("How compasses record biomes.\n" +
				"MANUAL: right-click while holding the compass records the biome you are in.\n" +
				"AUTOMATIC: every compass in your inventory records each new biome you enter. Right-click still works.")
		@Config.Name("Recording Mode")
		public BiomeRecorder.RecordingMode recordingMode = BiomeRecorder.RecordingMode.MANUAL;

		@Config.Comment("AUTOMATIC mode only: if true, the action bar shows a message each time a compass records a new biome.\n" +
				"Manual recording always shows a message.")
		@Config.Name("Show Biome Recorded Message")
		public boolean showBiomeRecordedMessage = false;

		@Config.Comment("Targets every new compass starts with, added the first time it is in a player's inventory.\n" +
				"Format: kind;dimension;id\n" +
				"  biome;0;minecraft:plains        (biome registry name)\n" +
				"  structure;0;Stronghold          (Village, Stronghold, Temple, Mansion, Monument, Fortress, EndCity, Mineshaft)")
		@Config.Name("Default Targets")
		public String[] defaultTargets = {};

		@Config.Comment("If true, a new compass records the biome the player stands in the first time it is in their inventory,\n" +
				"and points to it, so the needle doesn't spin until something is recorded. Not when that biome can't be recorded.")
		@Config.Name("Record Starting Biome")
		public boolean recordStartingBiome = true;

		@Config.Comment("If true, entering another dimension switches every compass in the inventory to a target there:\n" +
				"the one last selected in that dimension, or else the biome the player arrives in (when it can be recorded),\n" +
				"so the needle doesn't spin while it still points to the dimension left behind.")
		@Config.Name("Switch Target On Dimension Change")
		public boolean switchOnDimensionChange = true;

		@Config.Comment("What a player sees on reaching the target of a compass in their hotbar or offhand.\n" +
				"0 = nothing, 1 = action bar message, 2 = title (the target's name) with a subtitle.\n" +
				"A biome counts as reached on entering it (isle, river and border biomes count as their parent), a structure\n" +
				"within the Structure Arrival Radius. Not when the player already stood there when the target was selected,\n" +
				"and again only after being away from it for a while.")
		@Config.Name("Arrival Message")
		@Config.RangeInt(min = 0, max = 2)
		public int arrivalMessage = 2;

		@Config.Comment("How close (in blocks) a player must come to a structure target for the arrival message.")
		@Config.Name("Structure Arrival Radius")
		@Config.RangeInt(min = 4, max = 512)
		public int structureArrivalRadius = 48;

		@Config.Comment("How far (in blocks) a compass searches first for the nearest area of its target biome.\n" +
				"Only when there is none, the search goes on to the Biome Search Wide Radius.")
		@Config.Name("Biome Search Close Radius")
		@Config.RangeInt(min = 256, max = 100000)
		public int searchCloseRadius = 4096;

		@Config.Comment("How far (in blocks) a compass searches for its target biome when there is none within the close\n" +
				"radius, nearest first. Parts of the biome map searched before are remembered with the world and cost\n" +
				"nothing, only new parts take time. If the Biome Search Time Limit is reached first, the nearest\n" +
				"remembered area further out is used. Larger values find rare biomes from further away; they don't cost\n" +
				"TPS (see Search Time Budget), only search time.")
		@Config.Name("Biome Search Wide Radius")
		@Config.RangeInt(min = 256, max = 100000)
		public int searchWideRadius = 50000;

		@Config.Comment("Longest time (in seconds) one compass search for a biome may run before it stops with the nearest\n" +
				"match found so far, or none. Areas it read stay remembered, so the next search (after moving, a teleport or\n" +
				"a target change) gets through them quickly and reaches further. Biomes painted on an OTG FromImage map are\n" +
				"found on the map directly, at any distance, and biomes that can't generate in a world aren't searched at all.")
		@Config.Name("Biome Search Time Limit")
		@Config.RangeInt(min = 5, max = 3600)
		public int searchTimeLimitSeconds = 60;

		@Config.Comment("Size (in blocks) of the square read around a found biome to locate its heart, the point furthest\n" +
				"from its edges. Biomes larger than this point to the deepest point of the part that was read.")
		@Config.Name("Biome Heart Window")
		@Config.RangeInt(min = 128, max = 4096)
		public int heartWindow = 1024;

		@Config.Comment("Compasses search again right away on teleport, login, respawn and dimension change, and when a compass\n" +
				"is equipped or its target changes. Besides that, every this many seconds the server checks whether the\n" +
				"player moved more than Compass Update Distance blocks since the last search.")
		@Config.Name("Compass Update Interval")
		@Config.RangeInt(min = 1, max = 3600)
		public int updateIntervalSeconds = 5;

		@Config.Comment("How far (in blocks) a player must move from where the last search started before the periodic\n" +
				"check searches again for the nearest instance of the compass target.")
		@Config.Name("Compass Update Distance")
		@Config.RangeInt(min = 16, max = 100000)
		public int updateDistance = 128;

		@Config.Comment("Flavour text per world, shown under the compass target and on Forgotten Coordinates.\n" +
				"Format: preset=set. preset is an OTG preset (world folder) name or a dimension type name; set picks the lang keys\n" +
				"plunderedpaths.compass.<ancient|wilds>.<set> and plunderedpaths.coordinates.lore.<ancient|wilds>.<set>.0, .1, ...\n" +
				"(ancient = inside a painted FromImage map area, wilds = outside it). Worlds not listed show no flavour text.")
		@Config.Name("Flavour Sets")
		public String[] flavourSets = {
				"DregoraRL=dregora",
				"Underneath=dregora_underneath",
				"the_nether=dregora_nether",
				"the_end=dregora_end",
				"lostcities=dregora_lostcities"
		};

		@Config.Comment("Milliseconds per server tick that compass searches may use. Searches continue on later ticks.\n" +
				"Higher values finish far searches sooner (5 to 10 makes them several times faster) but cost more TPS while\n" +
				"a search runs; a tick is 50 ms in total. /plunderedpaths debug shows what each search costs.")
		@Config.Name("Search Time Budget")
		@Config.RangeDouble(min = 0.1, max = 20.0)
		public double searchBudgetMs = 2.0;
	}

	@Mod.EventBusSubscriber(modid = PlunderedPaths.MODID)
	private static class EventHandler {
		@SubscribeEvent
		public static void onConfigChanged(ConfigChangedEvent.OnConfigChangedEvent event) {
			if (event.getModID().equals(PlunderedPaths.MODID)) {
				ConfigManager.sync(PlunderedPaths.MODID, Config.Type.INSTANCE);
			}
		}
	}
}
