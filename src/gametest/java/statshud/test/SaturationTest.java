package statshud.test;

import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import osmiumutils.common.ColorScreen;
import saturation.Saturation;
import saturation.SaturationMenu;
import saturation.Settings;

/**
 * Saturation: the value shown is the server's, the held food preview is what eating it really gives, foods you're
 * too full for have no preview, food tooltips get their two icon rows, a picked color is used and saved, and the key turns it all off.
 */
public class SaturationTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		context.runOnClient(mc -> Settings.set(new Settings()));
		TestKeys.bind(context);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(40);
			world.getServer().runCommand("gamemode survival @p");
			world.getServer().runCommand("clear @p");
			outline(context, world);
			preview(context, world);
			tooltip(context, world);
			color(context, world);
			toggle(context);
		} finally {
			context.runOnClient(mc -> Saturation.forceFlash = -1);
		}
	}

	private static void feed(TestSingleplayerContext world, int hunger, float saturation) {
		world.getServer().runOnServer(s -> {
			FoodData food = s.getPlayerList().getPlayers().get(0).getFoodData();
			food.setFoodLevel(hunger);
			food.setSaturation(saturation);
		});
	}

	private static float[] served(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(s -> {
			FoodData food = s.getPlayerList().getPlayers().get(0).getFoodData();
			return new float[] {food.getFoodLevel(), food.getSaturationLevel()};
		});
	}

	private static void outline(ClientGameTestContext context, TestSingleplayerContext world) {
		feed(world, 20, 6.5f);
		context.waitTicks(5);
		float shown = context.computeOnClient(mc -> Saturation.saturation(mc.player));
		StringBuilder levels = new StringBuilder();
		for (int bar = 0; bar < 10; bar++) {
			levels.append(Saturation.outlineLevel(shown, bar));
		}
		context.takeScreenshot("saturation-outline");
		// 6.5 is three whole drumsticks and a quarter of the fourth.
		if (shown != served(world)[1] || !levels.toString().equals("4441000000")) {
			throw new AssertionError("FAILED: shows " + shown + " as " + levels + ", server has " + served(world)[1]);
		}
		// Saturation alone changing isn't sent to the client, so this checks it's read from the server.
		feed(world, 20, 20);
		context.waitTicks(3);
		context.takeScreenshot("saturation-outline-full");
		if (context.computeOnClient(mc -> Saturation.saturation(mc.player)) != 20) {
			throw new AssertionError("FAILED: full saturation not shown");
		}
		System.out.println("[SaturationTest] PASS: outline matches the server's saturation");
	}

	private static void preview(ClientGameTestContext context, TestSingleplayerContext world) {
		world.getServer().runCommand("item replace entity @p weapon.mainhand with minecraft:cooked_beef 5");
		context.waitTicks(5);
		if (context.computeOnClient(mc -> Saturation.heldFood(mc.player)) != null) {
			throw new AssertionError("FAILED: steak has a preview with a full hunger bar");
		}
		world.getServer().runCommand("item replace entity @p weapon.offhand with minecraft:golden_apple");
		context.waitTicks(5);
		if (context.computeOnClient(mc -> Saturation.heldFood(mc.player)) == null) {
			throw new AssertionError("FAILED: a golden apple can always be eaten, but has no preview");
		}
		world.getServer().runCommand("item replace entity @p weapon.offhand with minecraft:air");
		feed(world, 9, 3);
		context.waitTicks(5);
		context.runOnClient(mc -> Saturation.forceFlash = 1);
		context.waitTicks(2);
		context.takeScreenshot("saturation-preview");
		float[] want = context.computeOnClient(mc -> {
			FoodProperties food = Saturation.heldFood(mc.player);
			int hunger = mc.player.getFoodData().getFoodLevel();
			return new float[] {Saturation.hungerAfter(hunger, food), Saturation.saturationAfter(hunger, Saturation.saturation(mc.player), food)};
		});
		context.getInput().holdKeyFor(options -> options.keyUse, 40);
		context.waitTicks(5);
		float[] got = served(world);
		System.out.println("[SaturationTest] preview " + want[0] + " / " + want[1] + ", after eating " + got[0] + " / " + got[1]);
		if (want[0] != 17 || want[0] != got[0] || Math.abs(want[1] - got[1]) > 0.01) {
			throw new AssertionError("FAILED: preview was " + want[0] + " / " + want[1] + ", eating gave " + got[0] + " / " + got[1]);
		}
		System.out.println("[SaturationTest] PASS: preview is what eating gives");
	}

	private static List<Component> rows(ClientGameTestContext context, ItemStack stack) {
		return context.computeOnClient(mc -> Screen.getTooltipFromItem(mc, stack)).stream()
				.filter(line -> line.getString().chars().anyMatch(c -> c >= 0xE000 && c <= 0xE1FF)).toList();
	}

	private static void tooltip(ClientGameTestContext context, TestSingleplayerContext world) {
		// Cooked chicken: 6 hunger, 7.2 saturation. Both rows are icons, 9 and 8 pixels apart.
		List<Component> rows = rows(context, new ItemStack(Items.COOKED_CHICKEN));
		List<Integer> widths = context.computeOnClient(mc -> rows.stream().map(r -> mc.font.width(r)).toList());
		if (!widths.equals(List.of(3 * 9, 4 * 8))) {
			throw new AssertionError("FAILED: cooked chicken's rows are " + widths + " wide");
		}
		ItemStack huge = new ItemStack(Items.BREAD);
		huge.set(DataComponents.FOOD, new FoodProperties(40, 60, false));
		List<String> text = rows(context, huge).stream().map(Component::getString).toList();
		if (text.size() != 2 || !text.get(0).endsWith(" x20") || !text.get(1).endsWith(" x30")) {
			throw new AssertionError("FAILED: 40 hunger and 60 saturation read " + text);
		}
		if (!rows(context, new ItemStack(Items.STONE)).isEmpty()) {
			throw new AssertionError("FAILED: stone has food rows");
		}
		world.getServer().runCommand("item replace entity @p hotbar.4 with minecraft:cooked_chicken");
		context.waitTicks(5);
		context.runOnClient(mc -> mc.gui.setScreen(new InventoryScreen(mc.player)));
		context.waitTicks(3);
		int[] at = context.computeOnClient(mc -> {
			var slot = mc.player.inventoryMenu.slots.get(40);
			int scale = mc.getWindow().getGuiScale();
			return new int[] {((mc.getWindow().getGuiScaledWidth() - 176) / 2 + slot.x + 8) * scale,
					((mc.getWindow().getGuiScaledHeight() - 166) / 2 + slot.y + 8) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTicks(3);
		context.takeScreenshot("saturation-tooltip");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(3);
		System.out.println("[SaturationTest] PASS: food tooltips");
	}

	/** Blue typed in the color screen: on the hunger bar, in tooltips and in the config; Reset brings gold back. */
	private static void color(ClientGameTestContext context, TestSingleplayerContext world) {
		int gold = context.computeOnClient(mc -> Settings.get().color);
		feed(world, 9, 3);
		context.waitTicks(5);
		openColors(context);
		int[] hex = context.computeOnClient(mc -> {
			int[] at = ((ColorScreen) mc.gui.screen()).hexBox();
			int scale = mc.getWindow().getGuiScale();
			return new int[] {at[0] * scale, at[1] * scale};
		});
		context.getInput().setCursorPos(hex[0], hex[1]);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		for (int i = 0; i < 7; i++) {
			context.getInput().pressKey(InputConstants.KEY_BACKSPACE);
			context.getInput().pressKey(InputConstants.KEY_DELETE);
		}
		context.getInput().typeChars("#3080FF");
		context.waitTicks(2);
		context.takeScreenshot("saturation-color-screen");
		context.clickScreenButton("Done");
		context.waitTicks(2);
		context.runOnClient(mc -> mc.gui.setScreen(null));
		context.waitTicks(3);
		context.takeScreenshot("saturation-color");
		String saved;
		try {
			saved = java.nio.file.Files.readString(platform.Platform.configDir().resolve("saturation.json"));
		} catch (java.io.IOException e) {
			throw new AssertionError(e);
		}
		var tint = rows(context, new ItemStack(Items.COOKED_CHICKEN)).get(1).getStyle().getColor();
		if (context.computeOnClient(mc -> Settings.get().color) != 0xFF3080FF || tint.getValue() != 0x3080FF
				|| !saved.contains("\"color\": " + 0xFF3080FF)) {
			throw new AssertionError("FAILED: picked color not used or saved: tooltip " + tint + ", " + saved);
		}
		openColors(context);
		context.clickScreenButton("Reset");
		context.clickScreenButton("Done");
		context.waitTicks(2);
		context.runOnClient(mc -> mc.gui.setScreen(null));
		if (context.computeOnClient(mc -> Settings.get().color) != gold) {
			throw new AssertionError("FAILED: Reset did not bring gold back");
		}
		System.out.println("[SaturationTest] PASS: custom color");
	}

	private static void openColors(ClientGameTestContext context) {
		context.runOnClient(mc -> mc.gui.setScreen(SaturationMenu.settings(null)));
		context.waitTicks(2);
		context.clickScreenButton("Color...");
		context.waitTicks(2);
	}

	private static void toggle(ClientGameTestContext context) {
		context.getInput().pressKey(InputConstants.KEY_SEMICOLON);
		context.waitTicks(3);
		if (context.computeOnClient(mc -> Saturation.enabled()) || !rows(context, new ItemStack(Items.BREAD)).isEmpty()) {
			throw new AssertionError("FAILED: the key did not turn Saturation off");
		}
		context.takeScreenshot("saturation-off");
		context.getInput().pressKey(InputConstants.KEY_SEMICOLON);
		context.waitTicks(3);
		if (!context.computeOnClient(mc -> Saturation.enabled())) {
			throw new AssertionError("FAILED: the key did not turn Saturation back on");
		}
		System.out.println("[SaturationTest] PASS: toggle key");
	}
}
