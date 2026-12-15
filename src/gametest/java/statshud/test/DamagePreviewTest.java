package statshud.test;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import damagepreview.DamagePreview;
import damagepreview.DamageCalc;
import damagepreview.Settings;
import damagepreview.SettingsScreen;

/**
 * Hits armored zombies (diamond, Protection IV) and checks that the number the
 * preview showed right before the hit equals the health the zombie lost on the
 * server: full charge, half charge, Smite against undead, and a falling crit.
 */
public class DamagePreviewTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		// Defaults, not whatever an earlier run saved.
		context.runOnClient(mc -> Settings.set(new Settings()));
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			var server = world.getServer();
			context.waitTicks(40);
			server.runCommand("gamemode survival @p");
			server.runCommand("time set midnight");
			server.runCommand("tp @p 0.5 -60 0.5 0 0");
			for (int i = 0; i < 4; i++) {
				String tag = "z" + i;
				server.runCommand("summon zombie " + (i * 4 - 6 + 0.5) + " -60 4.5 {NoAI:1b,IsBaby:0b,Silent:1b,Tags:[\"" + tag + "\"]}");
				server.runCommand("attribute @e[tag=" + tag + ",limit=1] minecraft:max_health base set 1000");
				server.runCommand("data merge entity @e[tag=" + tag + ",limit=1] {Health:1000f}");
				server.runCommand("item replace entity @e[tag=" + tag + "] armor.head with diamond_helmet[enchantments={protection:4}]");
				server.runCommand("item replace entity @e[tag=" + tag + "] armor.chest with diamond_chestplate[enchantments={protection:4}]");
				server.runCommand("item replace entity @e[tag=" + tag + "] armor.legs with diamond_leggings[enchantments={protection:4}]");
				server.runCommand("item replace entity @e[tag=" + tag + "] armor.feet with diamond_boots[enchantments={protection:4}]");
				server.runCommand("item replace entity @e[tag=" + tag + "] weapon.mainhand with air");
			}
			server.runCommand("item replace entity @p weapon.mainhand with diamond_sword[enchantments={sharpness:5}]");
			context.waitTicks(40);

			// 1. Full charge, standing still.
			double full = hit(context, world, "z0", 0.5, 40, 0.01);
			context.takeScreenshot("damage-preview");

			// 2. Half charge: swing at another zombie a few ticks after the last hit.
			hit(context, world, "z1", 0.5, 0, 0.0);
			// Mid-swing the server's charge can be one tick ahead of the client's (~8% charge, ~15% damage).
			double half = hit(context, world, "z2", 0.5, 5, 0.2);
			if (half >= full) {
				throw new AssertionError("FAILED: half-charge hit should do less than full, " + half + " vs " + full);
			}

			// 3. Smite V against an undead zombie.
			server.runCommand("item replace entity @p weapon.mainhand with diamond_sword[enchantments={smite:5}]");
			context.waitTicks(5);
			double smite = hit(context, world, "z3", 0.5, 40, 0.01);
			if (smite <= full) {
				throw new AssertionError("FAILED: Smite V on a zombie should beat Sharpness V, " + smite + " vs " + full);
			}

			// 4. Crit: jump-height drop, hit while falling.
			server.runCommand("item replace entity @p weapon.mainhand with diamond_sword[enchantments={sharpness:5}]");
			context.waitTicks(30);
			aim(context, world, "z0", 1.8);
			for (int i = 0; i < 20 && !context.computeOnClient(mc -> mc.player.fallDistance > 0.2 && !mc.player.onGround()); i++) {
				context.waitTick();
			}
			double crit = hit(context, world, "z0", -1, 0, 0.02);
			boolean wasCrit = crit > full * 1.2;
			System.out.println("[DamagePreviewTest] crit hit " + crit + " (normal " + full + ")");
			if (!wasCrit) {
				throw new AssertionError("FAILED: falling hit should have been a crit, " + crit + " vs " + full);
			}
			System.out.println("[DamagePreviewTest] PASS: all predictions matched the server");

			// 5. Regen model: with full food and saturation a hurt player heals 1 HP every 10 ticks on the server.
			server.runCommand("effect give @p saturation 1 20 true");
			context.waitTicks(5);
			server.runCommand("effect clear @p saturation");
			server.runCommand("damage @p 10 minecraft:generic");
			context.waitTicks(2);
			float start = server.computeOnServer(s -> s.getPlayerList().getPlayers().get(0).getHealth());
			context.waitTicks(100);
			float end = server.computeOnServer(s -> s.getPlayerList().getPlayers().get(0).getHealth());
			System.out.println("[DamagePreviewTest] regen: " + start + " -> " + end + " in 100 ticks");
			if (Math.abs((end - start) - 10) > 1.01) {
				throw new AssertionError("FAILED: expected about 10 HP healed in 100 ticks, got " + (end - start));
			}
			// Same situation in the model: 10 HP, max 20, a 0.5-damage hit every 12.5 ticks.
			int noRegen = (int) Math.ceil(10 / 0.5);
			int withRegen = DamageCalc.hitsWithRegen(10, 20, 0.5, 12.5);
			int strong = DamageCalc.hitsWithRegen(20, 20, 8, 12.5);
			System.out.println("[DamagePreviewTest] model: weak hits " + noRegen + " -> " + withRegen + " with regen, strong hits 3 -> " + strong);
			if (withRegen <= noRegen || strong < 3 || strong > 4) {
				throw new AssertionError("FAILED: regen model gave " + withRegen + " / " + strong);
			}
			System.out.println("[DamagePreviewTest] PASS: regen rate matches the server and the model counts it");

			// 6. Aim cone: looking 15 degrees to the side of a zombie still shows it with Normal (20), not with Crosshair only.
			// Earlier hits knocked the zombies around, so put z1 back and move the others well out of the way.
			server.runCommand("tp @e[tag=z1] -1.5 -60 4.5");
			server.runCommand("tp @e[tag=z0] 30 -60 30");
			server.runCommand("tp @e[tag=z2] 34 -60 30");
			server.runCommand("tp @e[tag=z3] 38 -60 30");
			context.waitTicks(5);
			server.runCommand("execute as @e[tag=z1,limit=1] at @s run tp @p ~ -60 ~-4 15 0");
			context.waitTicks(5);
			check(context, "15 deg off, Normal aim: shows z1", st -> st.aim = Settings.Aim.NORMAL, true, true);
			check(context, "15 deg off, Crosshair only: nothing", st -> {
				st.aim = Settings.Aim.CROSSHAIR;
				st.lingerSeconds = 0;
			}, false, false);
			check(context, "15 deg off, Show on players only: nothing", st -> {
				st.lingerSeconds = 0;
				st.targets = Settings.Targets.PLAYERS;
			}, false, false);

			// 7. Linger: look away and it stays up (dimmed) for the linger time, then goes.
			context.runOnClient(mc -> {
				Settings.set(new Settings());
				Settings.get().lingerSeconds = 1;
				DamagePreview.update(mc);
			});
			context.waitTicks(2);
			server.runCommand("execute as @e[tag=z1,limit=1] at @s run tp @p ~ -60 ~-4 180 0");
			context.waitTicks(5);
			boolean lingering = context.computeOnClient(mc -> {
				DamagePreview.update(mc);
				return DamagePreview.target() != null && !DamagePreview.inView();
			});
			context.waitTicks(30);
			boolean gone = context.computeOnClient(mc -> {
				DamagePreview.update(mc);
				return DamagePreview.target() == null;
			});
			System.out.println("[DamagePreviewTest] linger: still shown after looking away=" + lingering + ", gone after 1.5s=" + gone);
			if (!lingering || !gone) {
				throw new AssertionError("FAILED: linger, shown=" + lingering + " gone=" + gone);
			}
			System.out.println("[DamagePreviewTest] PASS: stays up for the linger time after looking away, then goes");

			// 8. Line toggles.
			DamageCalc.Result sample = new DamageCalc.Result(6.4, 9.6, 3.1, 0.62f, false, 20, true, true, 20, 12.5);
			Settings onlyHit = new Settings();
			onlyHit.showCrit = onlyHit.showNow = onlyHit.showHp = onlyHit.showShield = onlyHit.showHitsToKill = false;
			var hitLines = DamagePreview.lines(sample, onlyHit).stream().map(DamagePreview.Line::text).toList();
			var allLines = DamagePreview.lines(sample, new Settings()).stream().map(DamagePreview.Line::text).toList();
			System.out.println("[DamagePreviewTest] only hit: " + hitLines + " / all: " + allLines);
			if (!hitLines.equals(java.util.List.of("Hit 6.4")) || allLines.size() != 5) {
				throw new AssertionError("FAILED: line toggles gave " + hitLines + " / " + allLines);
			}
			System.out.println("[DamagePreviewTest] PASS: line toggles hide exactly what is switched off");
			// Colors from the settings.
			Settings colored = new Settings();
			colored.hitColor = 0xFFFF55FF;
			colored.critColor = 0xFF5555FF;
			var colors = DamagePreview.lines(sample, colored).stream().filter(l -> l.text().startsWith("Hit") || l.text().startsWith("Crit"))
					.map(DamagePreview.Line::color).toList();
			if (!colors.equals(java.util.List.of(0xFF5555FF, 0xFFFF55FF))) {
				throw new AssertionError("FAILED: line colors " + colors);
			}
			context.runOnClient(mc -> mc.gui.setScreen(new damagepreview.ColorsScreen(null)));
			context.waitTicks(3);
			// Click the purple swatch of the Hit row with the mouse.
			int[] sw = context.computeOnClient(mc -> {
				int[] at = ((damagepreview.ColorsScreen) mc.gui.screen()).swatch(0, 14);
				return new int[] {at[0] + 5, at[1] + 5, mc.getWindow().getGuiScale()};
			});
			context.getInput().setCursorPos(sw[0] * sw[2], sw[1] * sw[2]);
			context.waitTicks(1);
			context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
			context.waitTicks(3);
			context.takeScreenshot("damage-preview-colors");
			int picked = context.computeOnClient(mc -> Settings.get().hitColor);
			if (picked != 0xFFFF55FF) {
				throw new AssertionError("FAILED: clicking the swatch set the hit color to " + Integer.toHexString(picked));
			}
			context.runOnClient(mc -> mc.gui.setScreen(null));
			System.out.println("[DamagePreviewTest] PASS: text colors come from the settings and the swatches set them");

			// Settings screen.
			context.runOnClient(mc -> mc.gui.setScreen(new SettingsScreen(null)));
			context.waitTicks(5);
			context.takeScreenshot("damage-preview-settings");
			context.runOnClient(mc -> mc.gui.setScreen(null));
			context.runOnClient(mc -> Settings.set(new Settings()));

			// Pictures: sword range mid-swing, and from further back.
			server.runCommand("data merge entity @e[tag=z1,limit=1] {Health:20f}");
			aim(context, world, "z1", 0);
			context.waitTicks(8);
			context.takeScreenshot("damage-preview-close");
			server.runCommand("execute as @e[tag=z1,limit=1] at @s run tp @p ~ -60 ~-6 0 0");
			context.waitTicks(30);
			context.takeScreenshot("damage-preview-far");
		}
	}

	/** Teleports in front of the zombie, looking at it. yOffset is how high above the ground to stand. */
	private static void aim(ClientGameTestContext context, TestSingleplayerContext world, String tag, double yOffset) {
		// Look at the zombie's chest: eye height 1.62 above where we stand, chest 1.0 above the ground, 3 blocks away.
		double pitch = Math.toDegrees(Math.atan2(1.62 + yOffset - 1.0, 3.0));
		world.getServer().runCommand("execute as @e[tag=" + tag + ",limit=1] at @s run tp @p ~ " + (-60 + yOffset) + " ~-3 0 " + pitch);
	}

	/**
	 * Aims at the zombie (unless yOffset < 0), waits, reads the preview, attacks, and
	 * checks the server-side health drop against it. Returns the damage dealt.
	 */
	private static double hit(ClientGameTestContext context, TestSingleplayerContext world, String tag, double yOffset,
			int wait, double tolerance) {
		if (yOffset >= 0) {
			aim(context, world, tag, yOffset);
			context.waitTicks(Math.max(wait, 3));
		}
		float before = health(world, tag);
		double predicted = context.computeOnClient(mc -> {
			DamagePreview.update(mc);
			LivingEntity target = DamagePreview.target();
			DamageCalc.Result r = DamagePreview.result();
			if (target == null || r == null) {
				StringBuilder sb = new StringBuilder();
				for (Entity e : mc.level.entitiesForRendering()) {
					sb.append(e.getType()).append('@').append(e.position()).append(' ');
				}
				throw new AssertionError("FAILED: no preview target while looking at " + tag + " player=" + mc.player.position()
						+ " rot=" + mc.player.getYRot() + "/" + mc.player.getXRot() + " hit=" + mc.hitResult + " enabled=" + DamagePreview.enabled()
						+ " entities=" + sb);
			}
			System.out.println("[DamagePreviewTest] " + tag + ": " + DamagePreview.lines(r).stream().map(DamagePreview.Line::text).toList()
					+ " charge=" + r.charge());
			mc.gameMode.attack(mc.player, target);
			return r.now();
		});
		context.waitTicks(4);
		float dealt = before - health(world, tag);
		System.out.println("[DamagePreviewTest] " + tag + ": predicted " + predicted + ", server took " + dealt);
		if (tolerance > 0) {
			double allowed = Math.max(0.01, predicted * tolerance);
			if (Math.abs(dealt - predicted) > allowed) {
				throw new AssertionError("FAILED: " + tag + " predicted " + predicted + " but server took " + dealt);
			}
			System.out.println("[DamagePreviewTest] PASS: " + tag + " prediction matched");
		}
		return dealt;
	}

	private static void check(ClientGameTestContext context, String name, java.util.function.Consumer<Settings> change,
			boolean expectTarget, boolean expectInView) {
		boolean[] got = context.computeOnClient(mc -> {
			Settings st = new Settings();
			change.accept(st);
			Settings.set(st);
			DamagePreview.update(mc);
			if (DamagePreview.target() != null) {
				System.out.println("[DamagePreviewTest] " + name + ": picked " + DamagePreview.target().entityTags() + " at "
						+ DamagePreview.target().position());
			}
			return new boolean[] {DamagePreview.target() != null, DamagePreview.inView()};
		});
		System.out.println("[DamagePreviewTest] " + name + ": target=" + got[0] + " inView=" + got[1]);
		if (got[0] != expectTarget || (expectTarget && got[1] != expectInView)) {
			throw new AssertionError("FAILED: " + name);
		}
		System.out.println("[DamagePreviewTest] PASS: " + name);
	}

	private static float health(TestSingleplayerContext world, String tag) {
		return world.getServer().computeOnServer(server -> zombie(server, tag).getHealth());
	}

	private static LivingEntity zombie(MinecraftServer server, String tag) {
		for (Entity e : server.overworld().getAllEntities()) {
			if (e.entityTags().contains(tag) && e instanceof LivingEntity living) {
				return living;
			}
		}
		throw new AssertionError("zombie " + tag + " missing");
	}
}
