package statshud.test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import myutils.MenuScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;

/**
 * With Osmium PvP Utils installed too, the two act as one mod: one menu (Osmium Utils') with the PvP features'
 * buttons in it, every key under the one Osmium Utils heading, and the features both have (Packs & Tweaks,
 * Damage Preview, Tab Info) only once. Run it with the PvP jar:
 * {@code ./gradlew "26.3-fabric:runClientGameTest" -PextraMods=<osmiumpvp jar>}. Without it, this test skips.
 */
public class MergeTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!FabricLoader.getInstance().isModLoaded("osmiumpvp")) {
			System.out.println("[MergeTest] SKIP: Osmium PvP Utils isn't installed");
			return;
		}
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(40);

			// Keys: the PvP mod's own features are under the Osmium Utils heading; the shared ones and its menu key are gone.
			List<String> problems = context.computeOnClient(mc -> {
				List<String> bad = new ArrayList<>();
				KeyMapping.Category ours = null;
				for (KeyMapping key : mc.options.keyMappings) {
					if (key.getName().equals("key.myutils.menu")) {
						ours = key.getCategory();
					}
				}
				boolean pvpKeys = false;
				for (KeyMapping key : mc.options.keyMappings) {
					String n = key.getName();
					if (!n.startsWith("key.osmiumpvp.")) {
						continue;
					}
					if (n.startsWith("key.osmiumpvp.menu.") || n.startsWith("key.osmiumpvp.packs.")
							|| n.startsWith("key.osmiumpvp.damagepreview.") || n.startsWith("key.osmiumpvp.tabinfo.") || n.startsWith("key.osmiumpvp.fpsping.")
							|| n.startsWith("key.osmiumpvp.coords.") || n.startsWith("key.osmiumpvp.freelook.") || n.startsWith("key.osmiumpvp.saturation.")) {
						bad.add(n + " should not exist (Osmium Utils has it)");
					} else if (key.getCategory() != ours) {
						bad.add(n + " is under " + key.getCategory().id() + ", not the Osmium Utils heading");
					} else {
						pvpKeys = true;
					}
				}
				if (!pvpKeys) {
					bad.add("no Osmium PvP Utils keys at all");
				}
				return bad;
			});
			if (!problems.isEmpty()) {
				throw new AssertionError("FAILED: keys: " + problems);
			}
			System.out.println("[MergeTest] PASS: one key heading, PvP keys in it, no doubled keys");

			// Osmium Utils' Damage Preview has no crosshair text, so the PvP mod still draws the charge %.
			world.getServer().runCommand("item replace entity @a weapon.mainhand with netherite_axe");
			context.waitTicks(40);
			context.runOnClient(mc -> mc.player.resetAttackStrengthTicker());
			context.waitTicks(5);
			String under = context.computeOnClient(mc -> {
				try {
					return Class.forName("osmiumpvp.damagepreview.DamagePreview")
							.getMethod("crosshairText", net.minecraft.client.player.LocalPlayer.class).invoke(null, mc.player).toString();
				} catch (ReflectiveOperationException e) {
					throw new AssertionError(e);
				}
			});
			context.takeScreenshot("merged-crosshair-charge");
			if (!under.contains("%")) {
				throw new AssertionError("FAILED: no swing charge under the crosshair: " + under);
			}
			System.out.println("[MergeTest] PASS: swing charge under the crosshair: " + under);

			// Menu: the PvP features are in Osmium Utils' menu, and no section is there twice.
			context.runOnClient(mc -> mc.gui.setScreen(new MenuScreen()));
			context.waitTicks(5);
			List<String> labels = context.computeOnClient(mc -> ((MenuScreen) mc.gui.screen()).labels());
			System.out.println("[MergeTest] menu: " + labels);
			context.takeScreenshot("merged-menu");
			if (FabricLoader.getInstance().isModLoaded("osmiumutils-extras")) {
				// Its features have their own group, with key buttons where they have a key.
				int[] at = context.computeOnClient(mc -> {
					var b = ((MenuScreen) mc.gui.screen()).groupButton("Freecam");
					if (b == null || !b.getMessage().getString().equals("Extras")) {
						throw new AssertionError("FAILED: Freecam is not in a group called Extras");
					}
					return new int[] {b.getX() + b.getWidth() / 2, b.getY() + b.getHeight() / 2, mc.getWindow().getGuiScale()};
				});
				context.getInput().setCursorPos(at[0] * at[2], at[1] * at[2]);
				context.waitTicks(1);
				context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
				context.waitTicks(3);
				context.takeScreenshot("menu-extras-group");
				List<String> noKey = context.computeOnClient(mc -> List.of("Freecam", "Tracking", "Radar").stream()
						.filter(f -> ((MenuScreen) mc.gui.screen()).keyButton(f) == null).toList());
				if (!noKey.isEmpty()) {
					throw new AssertionError("FAILED: no key button for " + noKey);
				}
				System.out.println("[MergeTest] PASS: the Extras have their own group with key buttons");
			}
			Set<String> seen = new HashSet<>();
			for (String label : labels) {
				if (!seen.add(label)) {
					throw new AssertionError("FAILED: \"" + label + "\" is in the menu twice");
				}
			}
			for (String want : List.of("FPS & Ping|Settings", "Coordinates|Settings", "Free Look|Settings", "Saturation|Settings", "Hitboxes|Settings", "Block Highlight|Settings", "Held Durability|Settings", "Crosshair Charge|ON", "Crosshair Charge|Settings", "Totem Counter|Settings", "Armor HUD|Settings", "Damage Preview|Settings")) {
				if (!labels.contains(want)) {
					throw new AssertionError("FAILED: the menu has no \"" + want + "\": " + labels);
				}
			}
			// Whatever the PvP mod's own menu offers must be here too, so a feature added later can't go missing.
			Set<String> sections = new HashSet<>();
			labels.forEach(l -> sections.add(l.substring(0, l.indexOf('|'))));
			Set<String> missing = new HashSet<>();
			for (java.util.function.Consumer<java.util.function.BiConsumer<java.util.function.Supplier<String>, Runnable>> menu
					: FabricLoader.getInstance().<java.util.function.Consumer>getEntrypoints("osmiumpvp_menu", java.util.function.Consumer.class)) {
				menu.accept((label, action) -> missing.add(label.get().substring(0, label.get().indexOf('|'))));
			}
			int features = missing.size();
			missing.removeAll(sections);
			if (features < 10 || !missing.isEmpty()) {
				throw new AssertionError("FAILED: Osmium PvP Utils features missing from the merged menu: " + missing + " (of " + features + ")");
			}
			System.out.println("[MergeTest] PASS: all " + features + " PvP features are in the merged menu");
			context.runOnClient(mc -> {
				try {
					mc.gui.setScreen((net.minecraft.client.gui.screens.Screen) Class.forName("osmiumpvp.damagepreview.ColorsScreen")
							.getConstructor(net.minecraft.client.gui.screens.Screen.class).newInstance(mc.gui.screen()));
				} catch (ReflectiveOperationException e) {
					throw new AssertionError(e);
				}
			});
			context.waitTicks(5);
			context.takeScreenshot("merged-crosshair-settings");
			System.out.println("[MergeTest] PASS: PvP features are in the Osmium Utils menu, nothing twice");

			// Edit HUD shows the boxes of both mods, each once.
			context.runOnClient(mc -> {
				coords.Coords.setEnabled(true);
				mc.gui.setScreen(new osmiumutils.common.Hud.MoveScreen(null));
			});
			context.waitTicks(3);
			List<String> boxes = context.computeOnClient(mc -> ((osmiumutils.common.Hud.MoveScreen) mc.gui.screen()).names());
			System.out.println("[MergeTest] Edit HUD boxes: " + boxes);
			if (!boxes.containsAll(List.of("Coordinates", "Armor HUD", "Potion Timers")) || boxes.size() != new HashSet<>(boxes).size()) {
				throw new AssertionError("FAILED: Edit HUD should show Osmium Utils' and the PvP boxes once each: " + boxes);
			}
			context.takeScreenshot("merged-edit-hud");
			context.runOnClient(mc -> {
				mc.gui.setScreen(null);
				coords.Coords.setEnabled(false);
			});
			System.out.println("[MergeTest] PASS: Edit HUD shows both mods' boxes");

			// Tweaks: the PvP copy stays out of it.
			boolean pvpTweaks = context.computeOnClient(mc -> {
				try {
					return (Boolean) Class.forName("osmiumpvp.packs.Tweaks").getMethod("active").invoke(null);
				} catch (ReflectiveOperationException e) {
					throw new AssertionError(e);
				}
			});
			if (pvpTweaks) {
				throw new AssertionError("FAILED: Osmium PvP Utils still applies the tweaks");
			}
			System.out.println("[MergeTest] PASS: only Osmium Utils applies the tweaks");

			// Totem counts go above Damage Preview's and Tab Info's rows, which Osmium Utils draws.
			int[] rows = context.computeOnClient(mc -> {
				try {
					var above = Class.forName("osmiumpvp.totems.OtherOverlays").getDeclaredMethod("rowsAbove", net.minecraft.world.entity.player.Player.class);
					above.setAccessible(true);
					int none = (Integer) above.invoke(null, mc.player);
					tabinfo.TabInfoConfig.set("NAME", true);
					tabinfo.TabInfo.forceTarget(mc.player);
					tabinfo.TabInfo.update(mc);
					int tab = (Integer) above.invoke(null, mc.player);
					var target = damagepreview.DamagePreview.class.getDeclaredField("target");
					var result = damagepreview.DamagePreview.class.getDeclaredField("result");
					target.setAccessible(true);
					result.setAccessible(true);
					target.set(null, mc.player);
					result.set(null, damagepreview.DamageCalc.compute(mc.player, mc.player));
					int both = (Integer) above.invoke(null, mc.player);
					tabinfo.TabInfo.forceTarget(null);
					tabinfo.TabInfoConfig.reset();
					return new int[] {none, tab, both};
				} catch (ReflectiveOperationException e) {
					throw new AssertionError(e);
				}
			});
			System.out.println("[MergeTest] rows under the totem count: " + java.util.Arrays.toString(rows));
			if (rows[0] != 0 || rows[1] < 1 || rows[2] <= rows[1]) {
				throw new AssertionError("FAILED: totem counts ignore Osmium Utils' rows: " + java.util.Arrays.toString(rows));
			}
			System.out.println("[MergeTest] PASS: totem counts stack above Osmium Utils' rows");

			// A menu key picked before Osmium Utils was installed keeps working; one it already has isn't replaced.
			String[] keys = context.computeOnClient(mc -> {
				try {
					var apply = Class.forName("osmiumpvp.menu.KeyCarryOver").getDeclaredMethod("apply", net.minecraft.client.Minecraft.class, java.util.Map.class);
					apply.setAccessible(true);
					KeyMapping menu = java.util.Arrays.stream(mc.options.keyMappings).filter(k -> k.getName().equals("key.myutils.menu")).findFirst().orElseThrow();
					apply.invoke(null, mc, java.util.Map.of("key.osmiumpvp.menu.open", "key.keyboard.j"));
					String first = menu.saveString();
					apply.invoke(null, mc, java.util.Map.of("key.osmiumpvp.menu.open", "key.keyboard.k"));
					String second = menu.saveString();
					menu.setKey(com.mojang.blaze3d.platform.InputConstants.UNKNOWN);
					KeyMapping.resetMapping();
					mc.options.save();
					return new String[] {first, second};
				} catch (ReflectiveOperationException e) {
					throw new AssertionError(e);
				}
			});
			if (!keys[0].equals("key.keyboard.j") || !keys[1].equals("key.keyboard.j")) {
				throw new AssertionError("FAILED: key carry-over: " + java.util.Arrays.toString(keys));
			}
			System.out.println("[MergeTest] PASS: key binds carry over");
		}
	}
}
