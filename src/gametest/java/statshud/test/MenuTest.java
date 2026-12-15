package statshud.test;

import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;

import damagepreview.SettingsScreen;
import myutils.MenuScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.components.Button;
import statshud.CommandGenScreen;
import statshud.OptionsScreen;
import statshud.StatsHudClient;
import tabinfo.TabInfo;
import tabinfo.TabInfoScreen;

/**
 * Osmium Utils main menu: M opens it; each feature has an ON/OFF switch with Settings under it
 * (or one Open button); clicking with the mouse flips the feature, Settings opens its screen,
 * and closing settings comes back to the menu.
 */
public class MenuTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		TestKeys.bind(context);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(40);
			// A new player has nothing bound: M does nothing until they pick a key.
			TestKeys.unbind(context);
			context.getInput().pressKey(InputConstants.KEY_M);
			context.waitTicks(5);
			if (context.computeOnClient(mc -> mc.gui.screen() != null)) {
				throw new AssertionError("FAILED: unbound M still opened a screen");
			}
			TestKeys.bind(context);
			context.getInput().pressKey(InputConstants.KEY_M);
			context.waitTicks(5);
			if (!context.computeOnClient(mc -> mc.gui.screen() instanceof MenuScreen)) {
				throw new AssertionError("FAILED: M did not open the Osmium Utils menu");
			}
			List<String> labels = labels(context);
			System.out.println("[MenuTest] buttons: " + labels);
			List<String> want = List.of("Stats HUD|OFF", "Stats HUD|Settings", "Packs & Tweaks|Open", "Command Generator|Open",
					"Damage Preview|ON", "Damage Preview|Settings", "Tab Info|ON", "Tab Info|Settings",
					"Data Inspector|ON", "Data Inspector|Settings", "Image Text|Open",
					"FPS & Ping|OFF", "FPS & Ping|Settings");
			if (!labels.equals(want)) {
				throw new AssertionError("FAILED: menu buttons are " + labels + ", wanted " + want);
			}
			context.takeScreenshot("osmium-utils-menu");

			click(context, "Tab Info", "ON");
			if (context.computeOnClient(mc -> TabInfo.enabled()) || !labels(context).contains("Tab Info|OFF")) {
				throw new AssertionError("FAILED: Tab Info switch did not turn it off: " + labels(context));
			}
			click(context, "Tab Info", "OFF");
			click(context, "Stats HUD", "OFF");
			if (!context.computeOnClient(mc -> StatsHudClient.visible())) {
				throw new AssertionError("FAILED: Stats HUD switch did not turn it on");
			}
			click(context, "Stats HUD", "ON");
			System.out.println("[MenuTest] PASS: ON/OFF switches flip the feature");

			expectSettings(context, "Stats HUD", OptionsScreen.class);
			expectSettings(context, "Damage Preview", SettingsScreen.class);
			expectSettings(context, "FPS & Ping", fpsping.OptionsScreen.class);
			checkFpsPing(context, world);
			click(context, "Tab Info", "Settings");
			check(context, TabInfoScreen.class);
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(5);
			context.getInput().pressKey(InputConstants.KEY_M);
			context.waitTicks(5);
			click(context, "Command Generator", "Open");
			check(context, CommandGenScreen.class);
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(5);
			context.getInput().pressKey(InputConstants.KEY_M);
			context.waitTicks(5);
			click(context, "Image Text", "Open");
			check(context, imagetext.ImageTextScreen.class);
			System.out.println("[MenuTest] PASS: Settings / Open buttons open the feature screens");
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(5);
			checkCommands(context);
			checkControls(context);
		}
	}

	/** The switch turns the display on, it shows the game's FPS and the server's ping, and each can be left out. */
	private static void checkFpsPing(ClientGameTestContext context, TestSingleplayerContext world) {
		click(context, "FPS & Ping", "OFF");
		int server = world.getServer().computeOnServer(s -> s.getPlayerList().getPlayers().get(0).connection.latency());
		List<String> texts = context.computeOnClient(mc -> fpsping.FpsPing.texts(mc));
		System.out.println("[MenuTest] FPS & Ping: " + texts + " (server ping " + server + ")");
		if (!context.computeOnClient(mc -> fpsping.FpsPing.enabled()) || texts.size() != 2 || !texts.get(0).matches("\\d+ FPS")
				|| !texts.get(1).matches("\\d+ ms")) {
			throw new AssertionError("FAILED: FPS & Ping shows " + texts);
		}
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(5);
		context.takeScreenshot("fps-ping");
		context.runOnClient(mc -> fpsping.Settings.get().fps = false);
		if (context.computeOnClient(mc -> fpsping.FpsPing.texts(mc)).size() != 1) {
			throw new AssertionError("FAILED: FPS still shown when off");
		}
		context.runOnClient(mc -> fpsping.Settings.get().fps = true);
		context.getInput().pressKey(InputConstants.KEY_COMMA);
		context.waitTicks(3);
		if (context.computeOnClient(mc -> fpsping.FpsPing.enabled())) {
			throw new AssertionError("FAILED: its key did not turn FPS & Ping off");
		}
		System.out.println("[MenuTest] PASS: FPS & Ping");
		context.getInput().pressKey(InputConstants.KEY_M);
		context.waitTicks(5);
	}

	/** The bottom-left Commands button lists every command; Esc comes back to the menu. */
	private static void checkCommands(ClientGameTestContext context) {
		context.getInput().pressKey(InputConstants.KEY_M);
		context.waitTicks(5);
		int[] at = context.computeOnClient(mc -> {
			Button b = ((MenuScreen) mc.gui.screen()).commandsButton();
			int w = mc.getWindow().getGuiScaledWidth();
			int h = mc.getWindow().getGuiScaledHeight();
			if (b.getX() > w / 4 || b.getY() < h * 3 / 4) {
				throw new AssertionError("FAILED: Commands button is not in the bottom left: " + b.getX() + "," + b.getY());
			}
			return new int[] { b.getX() + b.getWidth() / 2, b.getY() + b.getHeight() / 2, mc.getWindow().getGuiScale() };
		});
		context.takeScreenshot("menu-with-commands-button");
		context.getInput().setCursorPos(at[0] * at[2], at[1] * at[2]);
		context.waitTicks(1);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(5);
		check(context, myutils.CommandsScreen.class);
		List<String> commands = context.computeOnClient(mc -> ((myutils.CommandsScreen) mc.gui.screen()).shown().stream()
				.filter(r -> r.command() != null).map(myutils.CommandsScreen.Row::command).toList());
		System.out.println("[MenuTest] commands: " + commands);
		for (String want : List.of("/osmium", "/packmixer", "/tweaks", "/cmdgen",
				"/damagepreview", "/datainspect", "/copyitemdata", "/imagetext", "/bookeditor", "/mutest ran", "/mutest copy <x>")) {
			if (!commands.contains(want)) {
				throw new AssertionError("FAILED: commands list has no " + want + ": " + commands);
			}
		}
		// Every listed command really exists in the client command tree.
		List<String> missing = context.computeOnClient(mc -> {
			var root = mc.getConnection().getCommands().getRoot();
			return commands.stream().map(c -> c.substring(1).split(" ")[0]).distinct()
					.filter(c -> root.getChild(c) == null).toList();
		});
		if (!missing.isEmpty()) {
			throw new AssertionError("FAILED: listed commands that don't exist: " + missing);
		}
		context.takeScreenshot("commands-list");

		// Copy puts the command on the clipboard, up to its first argument.
		// The last commands are below the fold: scroll down to reach them.
		int scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
		context.getInput().setCursorPos(200 * scale, 100 * scale);
		context.getInput().scroll(-10);
		context.waitTicks(3);
		context.takeScreenshot("commands-scrolled");
		context.runOnClient(mc -> mc.keyboardHandler.setClipboard(""));
		clickCommandButton(context, "/mutest copy <x>", false);
		String clip = context.computeOnClient(mc -> mc.keyboardHandler.getClipboard());
		if (!clip.equals("/mutest copy ")) {
			throw new AssertionError("FAILED: Copy put '" + clip + "' on the clipboard");
		}
		context.takeScreenshot("commands-copied");
		System.out.println("[MenuTest] PASS: Copy copies the command");

		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(5);
		check(context, MenuScreen.class);
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(5);

		// Chat opens chat with the command typed in; Enter runs it.
		context.getInput().pressKey(InputConstants.KEY_M);
		context.waitTicks(5);
		context.runOnClient(mc -> mc.gui.setScreen(new myutils.CommandsScreen(mc.gui.screen())));
		context.waitTicks(3);
		clickCommandButton(context, "/mutest ran", true);
		check(context, net.minecraft.client.gui.screens.ChatScreen.class);
		String typed = context.computeOnClient(mc -> {
			try {
				var f = net.minecraft.client.gui.screens.ChatScreen.class.getDeclaredField("input");
				f.setAccessible(true);
				return ((net.minecraft.client.gui.components.EditBox) f.get(mc.gui.screen())).getValue();
			} catch (ReflectiveOperationException e) {
				throw new RuntimeException(e);
			}
		});
		if (!typed.equals("/mutest ran")) {
			throw new AssertionError("FAILED: Chat typed '" + typed + "'");
		}
		context.takeScreenshot("commands-chat");
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTicks(10);
		if (!context.computeOnClient(mc -> TestCommands.ran)) {
			throw new AssertionError("FAILED: pressing Enter did not run /mutest ran");
		}
		context.waitTicks(3);
		System.out.println("[MenuTest] PASS: Chat opens chat with the command, Enter runs it");
		System.out.println("[MenuTest] PASS: Commands button lists every command and goes back to the menu");
	}

	private static void clickCommandButton(ClientGameTestContext context, String command, boolean chat) {
		// The list order depends on mod load order: scroll to the top, then down until the button shows.
		int scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
		context.getInput().setCursorPos(200 * scale, 100 * scale);
		context.getInput().scroll(20);
		context.waitTicks(2);
		for (int i = 0; i < 20 && !context.computeOnClient(mc ->
				((myutils.CommandsScreen) mc.gui.screen()).buttonAt(command, chat) != null); i++) {
			context.getInput().setCursorPos(200 * scale, 100 * scale);
			context.getInput().scroll(-1);
			context.waitTicks(2);
		}
		int[] at = context.computeOnClient(mc -> {
			int[] p = ((myutils.CommandsScreen) mc.gui.screen()).buttonAt(command, chat);
			if (p == null) {
				throw new AssertionError("FAILED: no " + (chat ? "Chat" : "Copy") + " button for " + command);
			}
			return new int[] { p[0], p[1], mc.getWindow().getGuiScale() };
		});
		context.getInput().setCursorPos(at[0] * at[2], at[1] * at[2]);
		context.waitTicks(1);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(5);
	}

	/** Every key from every feature sits under the one "Osmium Utils" heading in Controls, menu key first. */
	private static void checkControls(ClientGameTestContext context) {
		List<String> problems = context.computeOnClient(mc -> {
			List<String> bad = new java.util.ArrayList<>();
			net.minecraft.client.KeyMapping.Category mine = null;
			int count = 0;
			for (var key : mc.options.keyMappings) {
				String n = key.getName();
				if (!(n.startsWith("key.statshud.") || n.startsWith("key.damagepreview.") || n.startsWith("key.tabinfo.") || n.startsWith("key.datainspect.") || n.startsWith("key.imagetext.") || n.startsWith("key.fpsping.")
						|| n.startsWith("key.myutils."))) {
					continue;
				}
				count++;
				if (mine == null) {
					mine = key.getCategory();
				}
				if (!key.getDefaultKey().equals(InputConstants.UNKNOWN)) {
					bad.add(n + " has a default key " + key.getDefaultKey().getName());
				}
				if (key.getCategory() != mine || !mine.id().toString().equals("myutils:main")) {
					bad.add(n + " in " + key.getCategory().id());
				}
			}
			if (count != TestKeys.KEYS.size()) {
				bad.add("expected " + TestKeys.KEYS.size() + " keys, found " + count);
			}
			if (mine != null && !mine.label().getString().equals("Osmium Utils")) {
				bad.add("heading reads " + mine.label().getString());
			}
			return bad;
		});
		if (!problems.isEmpty()) {
			throw new AssertionError("FAILED: keys not all under Osmium Utils: " + problems);
		}
		System.out.println("[MenuTest] PASS: all " + TestKeys.KEYS.size() + " keys under one Osmium Utils heading, none bound by default");
		context.runOnClient(mc -> mc.gui.setScreen(
				new net.minecraft.client.gui.screens.options.controls.KeyBindsScreen(null, mc.options)));
		context.waitTicks(5);
		int scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
		int w = context.computeOnClient(mc -> mc.getWindow().getGuiScaledWidth());
		context.getInput().setCursorPos(w / 2 * scale, 120 * scale);
		context.getInput().scroll(-1000);
		context.waitTicks(5);
		context.takeScreenshot("controls-osmium-utils");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(5);
	}

	/** Settings opens the screen, Esc comes back to the menu. */
	private static void expectSettings(ClientGameTestContext context, String section, Class<?> type) {
		click(context, section, "Settings");
		check(context, type);
		context.takeScreenshot("menu-settings-" + section.replace(" ", "-").toLowerCase());
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(5);
		check(context, MenuScreen.class);
	}

	private static void check(ClientGameTestContext context, Class<?> type) {
		String now = context.computeOnClient(mc -> String.valueOf(mc.gui.screen()));
		if (!context.computeOnClient(mc -> type.isInstance(mc.gui.screen()))) {
			throw new AssertionError("FAILED: expected " + type.getSimpleName() + ", screen is " + now);
		}
	}

	private static List<String> labels(ClientGameTestContext context) {
		context.waitTicks(2);
		return context.computeOnClient(mc -> ((MenuScreen) mc.gui.screen()).labels());
	}

	private static void click(ClientGameTestContext context, String section, String label) {
		// The menu scrolls when it doesn't fit: bring the button into view first.
		for (int i = 0; i < 40 && !context.computeOnClient(mc -> {
			Button b = ((MenuScreen) mc.gui.screen()).button(section, label);
			return b == null || b.visible;
		}); i++) {
			context.getInput().scroll(i < 10 ? 2 : -1);
			context.waitTicks(1);
		}
		int[] at = context.computeOnClient(mc -> {
			Button b = ((MenuScreen) mc.gui.screen()).button(section, label);
			if (b == null) {
				throw new AssertionError("FAILED: no '" + section + "|" + label + "' button");
			}
			return new int[] { b.getX() + b.getWidth() / 2, b.getY() + b.getHeight() / 2, mc.getWindow().getGuiScale() };
		});
		context.getInput().setCursorPos(at[0] * at[2], at[1] * at[2]);
		context.waitTicks(1);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(5);
	}
}
