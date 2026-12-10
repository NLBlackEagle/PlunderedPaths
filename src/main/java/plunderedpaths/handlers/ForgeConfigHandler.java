package plunderedpaths.handlers;

import net.minecraftforge.common.config.Config;
import net.minecraftforge.common.config.ConfigManager;
import net.minecraftforge.fml.client.event.ConfigChangedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import plunderedpaths.PlunderedPaths;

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

		@Config.Comment("If true, a Wanderer's Compass in the player's inventory records every new biome the player enters.")
		@Config.Name("Record Visited Biomes")
		public boolean recordVisitedBiomes = true;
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
