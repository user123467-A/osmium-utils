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
							|| n.startsWith("key.osmiumpvp.damagepreview.") || n.startsWith("key.osmiumpvp.tabinfo.")) {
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

			// Menu: the PvP features are in Osmium Utils' menu, and no section is there twice.
			context.runOnClient(mc -> mc.gui.setScreen(new MenuScreen()));
			context.waitTicks(5);
			List<String> labels = context.computeOnClient(mc -> ((MenuScreen) mc.gui.screen()).labels());
			System.out.println("[MergeTest] menu: " + labels);
			context.takeScreenshot("merged-menu");
			Set<String> seen = new HashSet<>();
			for (String label : labels) {
				if (!seen.add(label)) {
					throw new AssertionError("FAILED: \"" + label + "\" is in the menu twice");
				}
			}
			for (String want : List.of("Totem Counter|Settings", "Armor HUD|Settings", "Damage Preview|Settings")) {
				if (!labels.contains(want)) {
					throw new AssertionError("FAILED: the menu has no \"" + want + "\": " + labels);
				}
			}
			System.out.println("[MergeTest] PASS: PvP features are in the Osmium Utils menu, nothing twice");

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
		}
	}
}
