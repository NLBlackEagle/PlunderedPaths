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

	public static class ServerConfig {

		@Config.Comment("Chest loot tables that can contain Forgotten Coordinates, with the drop chance for each.\n" +
				"Format: lootTable;chance (chance from 0.0 to 1.0)")
		@Config.Name("Coordinate Loot Tables")
		public String[] coordinateLootTables = {
				"minecraft:chests/simple_dungeon;0.15",
				"minecraft:chests/abandoned_mineshaft;0.10",
				"minecraft:chests/desert_pyramid;0.15",
				"minecraft:chests/jungle_temple;0.15",
				"minecraft:chests/stronghold_library;0.25",
				"minecraft:chests/woodland_mansion;0.20"
		};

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

		@Config.Comment("How far (in blocks) a compass always searches for the nearest area of its target biome, reading\n" +
				"every part of the biome map it doesn't know yet. Within this radius the nearest area is always found.\n" +
				"Only when there is none, the search goes on to the Biome Search Wide Radius.")
		@Config.Name("Biome Search Close Radius")
		@Config.RangeInt(min = 256, max = 100000)
		public int searchCloseRadius = 4096;

		@Config.Comment("How far (in blocks) a compass searches for its target biome when there is none within the close\n" +
				"radius. First through the parts of the biome map already known (remembered with the world, so this is\n" +
				"quick): an area found there is used, even if unread parts might hold a closer one. Only if none is known,\n" +
				"the unread parts are read, nearest first, until the Biome Search Time Limit. Larger values find rare\n" +
				"biomes from further away; they don't cost TPS (see Search Time Budget), only search time.")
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
				"Underneath=dregora_underneath"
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
