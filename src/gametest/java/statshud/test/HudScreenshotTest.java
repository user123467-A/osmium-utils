package statshud.test;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

public class HudScreenshotTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		TestKeys.bind(context);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(40);
			world.getServer().runCommand("item replace entity @p weapon.mainhand with diamond_sword[enchantments={\"minecraft:sharpness\":5}]");
			world.getServer().runCommand("item replace entity @p weapon.offhand with fishing_rod[enchantments={\"minecraft:lure\":3,\"minecraft:luck_of_the_sea\":3}]");
			world.getServer().runCommand("item replace entity @p armor.chest with diamond_chestplate[enchantments={\"minecraft:protection\":4}]");
			world.getServer().runCommand("item replace entity @p armor.head with iron_helmet");
			world.getServer().runCommand("item replace entity @p armor.feet with leather_boots[enchantments={\"minecraft:feather_falling\":4}]");
			world.getServer().runCommand("effect give @p minecraft:resistance 600 0");
			world.getServer().runCommand("attribute @p minecraft:luck base set 3");
			world.getServer().runCommand("effect give @p minecraft:strength 600 1");
			context.waitTicks(40);
			context.takeScreenshot("starts-hidden");
			// The boxes start hidden; turn them on with their key.
			context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_H);
			context.waitTicks(5);
			context.takeScreenshot("stats-hud");

			// Fishing: make a pond in front of the player, cast, and wait for two bites.
			world.getServer().runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 20");
			world.getServer().runCommand("execute as @p at @s run fill ~-4 ~-2 ~2 ~4 ~-1 ~10 water");
			world.getServer().runCommand("item replace entity @p weapon.offhand with air");
			world.getServer().runCommand("item replace entity @p weapon.mainhand with fishing_rod[enchantments={\"minecraft:lure\":3}]");
			context.waitTicks(20);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(60);
			context.takeScreenshot("stats-hud-fishing");
		}
	}
}
