package statshud.test;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import statshud.Tweaks;
import statshud.TweaksScreen;

/**
 * Tweaks: swing speed (timed on the client player, and the server's copy must stay
 * normal), particle hiding (counted in the particle engine, including ones the server
 * sends), crosshair and hearts (pixels on the screen), saving, and screenshots of held
 * items, side shield, fire, totem pop and every screen section.
 */
public class TweaksTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		context.runOnClient(mc -> Tweaks.resetAll());
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(40);
			world.getServer().runCommand("time set noon");
			world.getServer().runCommand("item replace entity @p weapon.mainhand with netherite_sword");
			world.getServer().runCommand("item replace entity @p weapon.offhand with shield");
			world.getServer().runCommand("tp @p 0.5 -60 0.5 0 10");
			context.waitTicks(20);

			sharing(context);
			context.runOnClient(mc -> Tweaks.claim()); // as if the Tweaks window was opened
			swing(context, world);
			particles(context, world);
			particleSizes(context, world);
			crosshair(context);
			saving(context);
			looks(context, world);
			trims(context, world);
			hearts(context, world);
			screens(context);
		} finally {
			context.runOnClient(mc -> Tweaks.resetAll());
		}
	}

	// ---------------------------------------------------------------- swing

	private static void swing(ClientGameTestContext context, TestSingleplayerContext world) {
		int normal = swingTicks(context, 100);
		int slow = swingTicks(context, 50);
		int fast = swingTicks(context, 200);
		System.out.println("[TweaksTest] swing lasts (ticks): 100% " + normal + ", 50% " + slow + ", 200% " + fast);
		// Upper limits too: with Osmium PvP Utils installed the speed must still only be applied once.
		if (slow < normal * 2 - 2 || slow > normal * 2 + 2 || fast >= normal || fast < normal / 2 - 1 || normal < 3) {
			throw new AssertionError("FAILED: swing length should follow the speed (100%: " + normal + ", 50%: " + slow
					+ ", 200%: " + fast + ")");
		}
		System.out.println("[TweaksTest] PASS: swing speed changes how long your swing lasts");

		// The server's copy of the player swings at normal speed.
		context.runOnClient(mc -> Tweaks.get().swingSpeed = 50);
		world.getServer().runOnServer(server -> {
			var player = server.getPlayerList().getPlayers().get(0);
			player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, player.getMainHandItem().getAttackAnimation(), false);
		});
		context.waitTicks(8);
		boolean serverSlow = world.getServer().computeOnServer(server -> server.getPlayerList().getPlayers().get(0).isSwinging());
		context.runOnClient(mc -> Tweaks.get().swingSpeed = 100);
		if (serverSlow) {
			throw new AssertionError("FAILED: swing speed must not change the server's player");
		}
		System.out.println("[TweaksTest] PASS: server player swings normally");
	}

	/** How many ticks a swing of the held item lasts at this speed. */
	private static int swingTicks(ClientGameTestContext context, int speed) {
		context.runOnClient(mc -> Tweaks.get().swingSpeed = speed);
		context.waitTicks(15);
		context.runOnClient(mc -> TweaksScreen.testSwing());
		int ticks = 0;
		while (ticks < 60 && context.computeOnClient(mc -> mc.player.isSwinging())) {
			context.waitTick();
			ticks++;
		}
		return ticks;
	}

	// ---------------------------------------------------------------- particles

	private static void particles(ClientGameTestContext context, TestSingleplayerContext world) {
		int shown = burst(context, world, "crit");
		context.runOnClient(mc -> Tweaks.setHidden(Tweaks.Particle.CRIT, true));
		int hidden = burst(context, world, "crit");
		int other = burst(context, world, "flame");
		System.out.println("[TweaksTest] crit from server: shown " + shown + ", hidden " + hidden + ", flame while crit hidden " + other);
		if (shown < 100 || hidden > 5 || other < 100) {
			throw new AssertionError("FAILED: hiding crits should drop only crits (" + shown + "/" + hidden + "/" + other + ")");
		}
		System.out.println("[TweaksTest] PASS: hidden crit particles from the server never appear, others still do");

		boolean nullWhenHidden = context.computeOnClient(mc -> {
			boolean a = mc.particleEngine.createParticle(ParticleTypes.DAMAGE_INDICATOR, 0, -59, 3, 0, 0, 0) != null;
			Tweaks.setHidden(Tweaks.Particle.DAMAGE, true);
			boolean b = mc.particleEngine.createParticle(ParticleTypes.DAMAGE_INDICATOR, 0, -59, 3, 0, 0, 0) != null;
			return a && !b;
		});
		if (!nullWhenHidden) {
			throw new AssertionError("FAILED: damage hearts should be dropped when hidden");
		}
		System.out.println("[TweaksTest] PASS: damage hearts hidden");

		int blocksShown = breakBurst(context);
		context.runOnClient(mc -> Tweaks.setHidden(Tweaks.Particle.BLOCK_BREAKING, true));
		int blocksHidden = breakBurst(context);
		System.out.println("[TweaksTest] block breaking particles: shown " + blocksShown + ", hidden " + blocksHidden);
		if (blocksShown < 10 || blocksHidden > 0) {
			throw new AssertionError("FAILED: block breaking particles (" + blocksShown + "/" + blocksHidden + ")");
		}
		System.out.println("[TweaksTest] PASS: block breaking particles hidden");
		context.runOnClient(mc -> {
			Tweaks.get().particles.clear();
			Tweaks.save();
		});
	}

	private static int burst(ClientGameTestContext context, TestSingleplayerContext world, String type) {
		context.runOnClient(mc -> mc.particleEngine.clearParticles());
		context.waitTicks(2);
		world.getServer().runCommand("particle minecraft:" + type + " 0.5 -58 4.5 0.5 0.5 0.5 0 300 force");
		context.waitTicks(3);
		return particleCount(context);
	}

	private static int breakBurst(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			mc.particleEngine.clearParticles();
		});
		context.waitTicks(2);
		context.runOnClient(mc -> mc.level.addDestroyBlockEffect(new BlockPos(0, -59, 4), Blocks.STONE.defaultBlockState()));
		context.waitTicks(1);
		return particleCount(context);
	}

	private static int particleCount(ClientGameTestContext context) {
		// "P: 300" style text; the first number is the live particle count.
		return context.computeOnClient(mc -> Integer.parseInt(mc.particleEngine.countParticles().replaceAll("^\\D*(\\d+).*$", "$1")));
	}

	// ---------------------------------------------------------------- particle sizes

	/** Sizes are measured as they are handed to the renderer, on particles that already exist. */
	private static void particleSizes(ClientGameTestContext context, TestSingleplayerContext world) {
		String problem = context.computeOnClient(mc -> {
			Particle crit = mc.particleEngine.createParticle(ParticleTypes.CRIT, 0, -59, 3, 0, 0, 0);
			Particle flame = mc.particleEngine.createParticle(ParticleTypes.FLAME, 0, -59, 3, 0, 0, 0);
			Particle block = new TerrainParticle(mc.level, 0, -59, 3, 0, 0, 0, Blocks.STONE.defaultBlockState());
			float c = drawnSize(mc, crit);
			float f = drawnSize(mc, flame);
			float b = drawnSize(mc, block);
			Tweaks.get().particleSize = 2f;
			if (!near(drawnSize(mc, crit), c * 2) || !near(drawnSize(mc, flame), f * 2) || !near(drawnSize(mc, block), b * 2)) {
				return "size of all at 200% should double every particle";
			}
			Tweaks.setSize(Tweaks.Particle.CRIT, 0.5f);
			Tweaks.setSize(Tweaks.Particle.BLOCK_BREAKING, 3f);
			if (!near(drawnSize(mc, crit), c) || !near(drawnSize(mc, flame), f * 2) || !near(drawnSize(mc, block), b * 6)) {
				return "a kind's own size should count on top of the size of all, for that kind only";
			}
			Tweaks.save();
			Tweaks.get().particleSize = 1f;
			Tweaks.get().particleSizes.clear();
			Tweaks.load();
			if (Tweaks.get().particleSize != 2f || Tweaks.size(Tweaks.Particle.CRIT) != 0.5f) {
				return "particle sizes were not read back from the file";
			}
			Tweaks.resetAll();
			return near(drawnSize(mc, crit), c) && near(drawnSize(mc, block), b) ? null : "reset should bring back normal sizes";
		});
		if (problem != null) {
			throw new AssertionError("FAILED: " + problem);
		}
		System.out.println("[TweaksTest] PASS: particle sizes, for all and per kind, saved and reset");

		burst(context, world, "crit");
		context.takeScreenshot("tweaks-particles-normal");
		context.runOnClient(mc -> Tweaks.setSize(Tweaks.Particle.CRIT, 3f));
		context.waitTicks(1);
		context.takeScreenshot("tweaks-particles-big");
		context.runOnClient(mc -> Tweaks.resetAll());

		// Drag the sliders with the mouse: all to the right end, crit (first row) to the left end.
		context.runOnClient(mc -> TweaksScreen.section = TweaksScreen.Section.PARTICLES);
		context.setScreen(TweaksScreen::new);
		context.waitTicks(3);
		int right = context.computeOnClient(mc -> Math.min(96 + 250, mc.getWindow().getGuiScaledWidth() - 120)) - 8;
		int sizeW = right - 104 < 220 ? 66 : 84;
		drag(context, 150, 65, right + 20);
		drag(context, right - sizeW + 20, 80, 60);
		float all = context.computeOnClient(mc -> Tweaks.get().particleSize);
		float crit = context.computeOnClient(mc -> Tweaks.size(Tweaks.Particle.CRIT));
		boolean hidden = context.computeOnClient(mc -> Tweaks.anyParticleHidden());
		context.takeScreenshot("tweaks-particles-dragged");
		context.setScreen(() -> null);
		context.runOnClient(mc -> Tweaks.resetAll());
		if (!near(all, 3f) || !near(crit, 0.1f) || hidden) {
			throw new AssertionError("FAILED: dragging the size sliders (all " + all + ", crit " + crit + ", hidden " + hidden + ")");
		}
		System.out.println("[TweaksTest] PASS: size sliders can be dragged");
	}

	private static void drag(ClientGameTestContext context, int fromX, int y, int toX) {
		double scale = context.computeOnClient(mc -> (double) mc.getWindow().getGuiScale());
		context.getInput().setCursorPos(fromX * scale, y * scale);
		context.waitTick();
		context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTick();
		context.getInput().setCursorPos(toX * scale, y * scale);
		context.waitTick();
		context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTick();
	}

	private static float drawnSize(Minecraft mc, Particle particle) {
		float[] size = {-1};
		((SingleQuadParticle) particle).extract(new QuadParticleRenderState() {
			@Override
			public void add(SingleQuadParticle.Layer layer, float x, float y, float z, float xRot, float yRot, float zRot,
					float wRot, float scale, float u0, float u1, float v0, float v1, int color, int light) {
				size[0] = scale;
			}
		}, mc.gameRenderer.mainCamera(), 1f);
		return size[0];
	}

	private static boolean near(float a, float b) {
		return Math.abs(a - b) < 0.0001f;
	}

	// ---------------------------------------------------------------- crosshair

	private static void crosshair(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			Tweaks.get().crosshair = Tweaks.Crosshair.PLUS.name();
			Tweaks.get().crosshairColor = 0xFF0000;
		});
		context.waitTicks(3);
		int red = redPixelsNearCentre(context.takeScreenshot("tweaks-crosshair-red-plus"));
		context.runOnClient(mc -> Tweaks.get().crosshair = Tweaks.Crosshair.HIDDEN.name());
		context.waitTicks(3);
		int none = redPixelsNearCentre(context.takeScreenshot("tweaks-crosshair-hidden"));
		context.runOnClient(mc -> {
			Tweaks.get().crosshair = Tweaks.Crosshair.CUSTOM.name();
			boolean[] p = new boolean[Tweaks.GRID * Tweaks.GRID];
			for (int i = 0; i < Tweaks.GRID; i++) {
				p[i * Tweaks.GRID + i] = true; // one diagonal line
			}
			Tweaks.setCustom(p);
		});
		context.waitTicks(3);
		int custom = redPixelsNearCentre(context.takeScreenshot("tweaks-crosshair-custom"));
		System.out.println("[TweaksTest] red pixels at centre: plus " + red + ", hidden " + none + ", custom diagonal " + custom);
		if (red < 20 || none > 0 || custom < 10 || custom >= red) {
			throw new AssertionError("FAILED: crosshair pixels (plus " + red + ", hidden " + none + ", custom " + custom + ")");
		}
		System.out.println("[TweaksTest] PASS: crosshair shape, colour, hidden and your own all draw");
		context.runOnClient(mc -> {
			Tweaks.get().crosshair = Tweaks.Crosshair.VANILLA.name();
			Tweaks.get().crosshairColor = 0xFFFFFF;
		});
	}

	private static int redPixelsNearCentre(Path screenshot) {
		try {
			BufferedImage image = ImageIO.read(screenshot.toFile());
			int cx = image.getWidth() / 2;
			int cy = image.getHeight() / 2;
			int count = 0;
			for (int y = cy - 40; y <= cy + 40; y++) {
				for (int x = cx - 40; x <= cx + 40; x++) {
					int rgb = image.getRGB(x, y);
					int r = (rgb >> 16) & 0xFF;
					int g = (rgb >> 8) & 0xFF;
					int b = rgb & 0xFF;
					if (r > 200 && g < 60 && b < 60) {
						count++;
					}
				}
			}
			return count;
		} catch (IOException e) {
			throw new AssertionError("FAILED: could not read " + screenshot, e);
		}
	}

	// ---------------------------------------------------------------- sharing with Osmium PvP Utils

	/**
	 * Osmium PvP Utils has the same tweaks and config file. Only the mod whose Tweaks window was opened last applies
	 * them, and it reads the file again when it takes over, so nothing happens twice and no change is lost.
	 */
	private static void sharing(ClientGameTestContext context) {
		String problem = context.computeOnClient(mc -> {
			Tweaks.claim();
			Tweaks.get().swingSpeed = 150;
			Tweaks.get().totemSize = 0.5f;
			Tweaks.save();
			if (!Tweaks.active() || Tweaks.view().swingSpeed != 150) {
				return "this mod should apply the tweaks after claiming them";
			}
			System.getProperties().put("osmium.tweaks.owner", "osmiumpvp"); // the PvP mod's window was opened
			if (Tweaks.active() || Tweaks.view().swingSpeed != 100 || Tweaks.view().totemSize != 1f) {
				return "the tweaks should be left alone while the other mod applies them";
			}
			Tweaks.get().swingSpeed = 70; // out of date: the file says 150
			Tweaks.claim();
			if (!Tweaks.active() || Tweaks.view().swingSpeed != 150) {
				return "taking over should read the file again (swing " + Tweaks.view().swingSpeed + ")";
			}
			Tweaks.resetAll();
			return null;
		});
		if (problem != null) {
			throw new AssertionError("FAILED: " + problem);
		}
		System.out.println("[TweaksTest] PASS: only one of Osmium Utils / Osmium PvP Utils applies the tweaks");
	}

	// ---------------------------------------------------------------- saving

	private static void saving(ClientGameTestContext context) {
		boolean ok = context.computeOnClient(mc -> {
			Tweaks.get().mainHand.size = 0.4f;
			Tweaks.get().sideShield = true;
			Tweaks.get().swingSpeed = 150;
			Tweaks.setHidden(Tweaks.Particle.EXPLOSIONS, true);
			Tweaks.save();
			Tweaks.get().mainHand.size = 1f; // throw away what is in memory...
			Tweaks.get().sideShield = false;
			Tweaks.load(); // ...and read the file back
			boolean read = Tweaks.get().mainHand.size == 0.4f && Tweaks.get().sideShield && Tweaks.get().swingSpeed == 150
					&& Tweaks.hidden(Tweaks.Particle.EXPLOSIONS);
			Tweaks.resetAll();
			return read;
		});
		if (!ok) {
			throw new AssertionError("FAILED: tweaks were not read back from the file");
		}
		System.out.println("[TweaksTest] PASS: tweaks are saved and read back");
	}

	// ---------------------------------------------------------------- looks (screenshots)

	private static void looks(ClientGameTestContext context, TestSingleplayerContext world) {
		context.takeScreenshot("tweaks-held-normal");
		context.runOnClient(mc -> {
			Tweaks.get().mainHand.size = 0.5f;
			Tweaks.get().mainHand.y = -0.3f;
			Tweaks.get().offHand.size = 0.6f;
			Tweaks.get().shieldLower = 0.4f;
		});
		context.waitTicks(3);
		context.takeScreenshot("tweaks-held-small-shield-low");
		context.runOnClient(mc -> {
			Tweaks.get().mainHand.reset();
			Tweaks.get().offHand.reset();
			Tweaks.get().mainHand.rotZ = 90;
			Tweaks.get().mainHand.x = -0.4f;
		});
		context.waitTicks(3);
		context.takeScreenshot("tweaks-held-turned");
		context.runOnClient(mc -> {
			Tweaks.get().mainHand.reset();
			Tweaks.get().shieldLower = 0;
		});

		// Blocking with the off hand shield: centred normally, at the side with side shield.
		context.getInput().holdKey(options -> options.keyUse);
		context.waitTicks(10);
		context.takeScreenshot("tweaks-blocking-normal");
		context.runOnClient(mc -> Tweaks.get().sideShield = true);
		context.waitTicks(3);
		context.takeScreenshot("tweaks-blocking-side-shield");
		boolean blocking = context.computeOnClient(mc -> mc.player.isBlocking());
		context.getInput().releaseKey(options -> options.keyUse);
		context.runOnClient(mc -> Tweaks.get().sideShield = false);
		if (!blocking) {
			throw new AssertionError("FAILED: player should still really block with side shield on");
		}
		System.out.println("[TweaksTest] PASS: still blocking with side shield (look at the screenshots)");

		// Fire overlay
		context.runOnClient(mc -> Tweaks.previewFire());
		context.waitTicks(3);
		context.takeScreenshot("tweaks-fire-normal");
		context.runOnClient(mc -> {
			Tweaks.get().fireLower = 0.5f;
			Tweaks.previewFire();
		});
		context.waitTicks(3);
		context.takeScreenshot("tweaks-fire-low");
		context.runOnClient(mc -> {
			Tweaks.get().hideFire = true;
			Tweaks.previewFire();
		});
		context.waitTicks(3);
		context.takeScreenshot("tweaks-fire-hidden");
		context.runOnClient(mc -> {
			Tweaks.get().hideFire = false;
			Tweaks.get().fireLower = 0;
		});

		// Totem pop
		context.runOnClient(mc -> mc.player.displayItemActivation(new ItemStack(Items.TOTEM_OF_UNDYING)));
		context.waitTicks(8);
		context.takeScreenshot("tweaks-totem-normal");
		context.runOnClient(mc -> {
			Tweaks.get().totemSize = 0.35f;
			mc.player.displayItemActivation(new ItemStack(Items.TOTEM_OF_UNDYING));
		});
		context.waitTicks(8);
		context.takeScreenshot("tweaks-totem-small");
		context.runOnClient(mc -> Tweaks.get().totemSize = 1f);
		context.waitTicks(40);
	}

	// ---------------------------------------------------------------- armor trims

	/** Picks trims with the mouse, then compares what is drawn with the real items on the client and the server. */
	private static void trims(ClientGameTestContext context, TestSingleplayerContext world) {
		String rib = "[trim={pattern:\"minecraft:rib\",material:\"minecraft:redstone\"}]";
		world.getServer().runCommand("item replace entity @p armor.head with iron_helmet");
		world.getServer().runCommand("item replace entity @p armor.chest with iron_chestplate" + rib);
		world.getServer().runCommand("item replace entity @p armor.legs with iron_leggings");
		world.getServer().runCommand("item replace entity @p armor.feet with iron_boots" + rib);
		world.getServer().runCommand("summon zombie 0.5 -60 4.5 {NoAI:1b,Silent:1b,equipment:{chest:{id:iron_chestplate}}}");
		context.waitTicks(10);
		expectTrims(context, "untouched", "none", "rib redstone", "none", "rib redstone");

		context.runOnClient(mc -> TweaksScreen.section = TweaksScreen.Section.TRIMS);
		context.setScreen(TweaksScreen::new);
		context.waitTicks(3);
		int w = context.computeOnClient(mc -> Math.min(96 + 250, mc.getWindow().getGuiScaledWidth() - 120)) - 8 - 104;
		int piece = (w - 16) / 5 + 4;
		int third = (w - 8) / 3 + 4;
		int patterns = 93; // top row of the pattern buttons, sorted as the game lists them
		// All pieces: the first pattern.
		click(context, 110, patterns + 5);
		String first = context.computeOnClient(mc -> Tweaks.trim(EquipmentSlot.HEAD).pattern.replace("minecraft:", "") + " gold");
		expectTrims(context, "first pattern on all", first, first, first, first);
		// Legs: the second pattern. Boots: no trim. Head: back to the real one.
		click(context, 110 + 3 * piece, 60);
		click(context, 110 + third, patterns + 5);
		String second = context.computeOnClient(mc -> Tweaks.trim(EquipmentSlot.LEGS).pattern.replace("minecraft:", "") + " gold");
		click(context, 110 + 4 * piece, 60);
		click(context, 110 + w / 2, 80);
		click(context, 110 + piece, 60);
		click(context, 110, 80);
		expectTrims(context, "own pick per piece", "none", first, second, "none");
		if (first.equals(second)) {
			throw new AssertionError("FAILED: both pattern buttons gave " + first);
		}
		// A color on the untrimmed helmet, with the first swatch: it needs a pattern to show.
		click(context, 110, patterns + 6 * 16 + 4 + 5);
		String material = context.computeOnClient(mc -> Tweaks.trim(EquipmentSlot.HEAD).material.replace("minecraft:", ""));
		expectTrims(context, "color", first.replace("gold", material), first, second, "none");
		context.takeScreenshot("tweaks-trims-screen");
		context.setScreen(() -> null);

		// Saved and read back.
		context.runOnClient(mc -> {
			Tweaks.get().trims.clear();
			Tweaks.load();
		});
		expectTrims(context, "read back", first.replace("gold", material), first, second, "none");

		// The real items and the zombie next to you stay as they were.
		String real = world.getServer().computeOnServer(server -> worn(server.getPlayerList().getPlayers().get(0)));
		String client = context.computeOnClient(mc -> worn(mc.player));
		String zombie = context.computeOnClient(mc -> {
			for (var entity : mc.level.entitiesForRendering()) {
				if (entity instanceof net.minecraft.world.entity.monster.zombie.Zombie z) {
					return trimOf(((HumanoidRenderState) mc.getEntityRenderDispatcher().getRenderer(z).createRenderState(z, 1f)).chestEquipment);
				}
			}
			return "no zombie";
		});
		String expected = "none, rib redstone, none, rib redstone";
		if (!real.equals(expected) || !client.equals(expected) || !zombie.equals("none")) {
			throw new AssertionError("FAILED: only the look may change (server " + real + "; client " + client + "; zombie " + zombie + ")");
		}

		context.runOnClient(mc -> {
			System.getProperties().put("osmium.tweaks.owner", "another mod");
		});
		expectTrims(context, "other mod applies the tweaks", "none", "rib redstone", "none", "rib redstone");
		context.runOnClient(mc -> Tweaks.claim());

		world.getServer().runCommand("kill @e[type=zombie]");
		context.runOnClient(mc -> {
			for (EquipmentSlot slot : Tweaks.ARMOR) {
				Tweaks.trim(slot).pattern = "minecraft:silence";
				Tweaks.trim(slot).material = "minecraft:gold";
			}
			mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
		});
		context.waitTicks(60); // the zombie and the advancement pop-ups are gone
		context.setScreen(TweaksScreen::new);
		context.waitTicks(3);
		context.takeScreenshot("tweaks-trims-silence");
		context.setScreen(() -> null);
		context.waitTicks(5);
		context.takeScreenshot("tweaks-trims-third-person");
		context.runOnClient(mc -> {
			mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
			Tweaks.resetAll();
		});
		expectTrims(context, "reset", "none", "rib redstone", "none", "rib redstone");
		System.out.println("[TweaksTest] PASS: armor trims show only on your own armor, only on your screen");
	}

	/** Checks the trims your armor is drawn with, head to feet. */
	private static void expectTrims(ClientGameTestContext context, String when, String... expected) {
		String drawn = context.computeOnClient(mc -> {
			HumanoidRenderState state = (HumanoidRenderState) mc.getEntityRenderDispatcher().getRenderer(mc.player).createRenderState(mc.player, 1f);
			return String.join(", ", trimOf(state.headEquipment), trimOf(state.chestEquipment), trimOf(state.legsEquipment),
					trimOf(state.feetEquipment));
		});
		if (!drawn.equals(String.join(", ", expected))) {
			throw new AssertionError("FAILED: trims, " + when + ": drawn " + drawn + ", expected " + String.join(", ", expected));
		}
	}

	private static String worn(LivingEntity entity) {
		return String.join(", ", Tweaks.ARMOR.stream().map(slot -> trimOf(entity.getItemBySlot(slot))).toList());
	}

	private static String trimOf(ItemStack stack) {
		var trim = stack.get(DataComponents.TRIM);
		return trim == null ? "none" : (trim.pattern().getRegisteredName() + " " + trim.material().getRegisteredName()).replace("minecraft:", "");
	}

	private static void click(ClientGameTestContext context, int x, int y) {
		drag(context, x, y, x);
	}

	// ---------------------------------------------------------------- hearts

	/** Picks heart colors and hardcore hearts with the mouse and reads the colors of the first heart off the screen. */
	private static void hearts(ClientGameTestContext context, TestSingleplayerContext world) {
		world.getServer().runCommand("gamemode survival @p");
		world.getServer().runCommand("effect give @p absorption infinite 0 true");
		context.waitTicks(30);
		expectHeart(context, "untouched", 0xFF1313, 0xFFC8C8, 0xD4AF37);

		context.runOnClient(mc -> TweaksScreen.section = TweaksScreen.Section.HEARTS);
		context.setScreen(TweaksScreen::new);
		context.waitTicks(3);
		click(context, 105 + 7 * 15 + 5, 108); // blue health
		click(context, 105 + 5 * 15 + 5, 143); // green absorption
		context.takeScreenshot("tweaks-hearts-screen");
		context.setScreen(() -> null);
		expectHeart(context, "colored", 0x5555FF, 0xD6D6FF, 0x55FF55);

		context.setScreen(TweaksScreen::new);
		context.waitTicks(3);
		click(context, 110, 78);
		context.setScreen(() -> null);
		expectHeart(context, "colored hardcore", 0x5555FF, 0x202060, 0x55FF55);
		context.runOnClient(mc -> {
			Tweaks.resetAll();
			Tweaks.get().hardcoreHearts = true;
			Tweaks.save();
			Tweaks.load();
		});
		expectHeart(context, "hardcore only, read back", 0xFF1313, 0x600707, 0xD4AF37);

		// Any color, and Normal takes it back.
		context.setScreen(TweaksScreen::new);
		context.waitTicks(3);
		context.runOnClient(mc -> Tweaks.get().hardcoreHearts = false);
		int half = (context.computeOnClient(mc -> Math.min(96 + 250, mc.getWindow().getGuiScaledWidth() - 120)) - 8 - 104 - 4) / 2;
		click(context, 110 + half + 4, 168);
		context.waitTicks(3);
		int[] at = context.computeOnClient(mc -> ((osmiumutils.common.ColorScreen) mc.gui.screen()).square(1, 1));
		int[] hue = context.computeOnClient(mc -> ((osmiumutils.common.ColorScreen) mc.gui.screen()).bar(5 / 6f));
		click(context, hue[0], hue[1]);
		click(context, at[0], at[1]);
		context.takeScreenshot("tweaks-hearts-any-color");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(3);
		int picked = context.computeOnClient(mc -> Tweaks.get().heartColor);
		if ((picked >> 16 & 255) < 250 || (picked >> 8 & 255) > 5 || (picked & 255) < 245
				|| !context.computeOnClient(mc -> mc.gui.screen() instanceof TweaksScreen)
				|| context.computeOnClient(mc -> Tweaks.get().absorptionColor) != Tweaks.REAL_COLOR) {
			throw new AssertionError("FAILED: any color gave " + Integer.toHexString(picked));
		}
		click(context, 110, 168);
		if (context.computeOnClient(mc -> Tweaks.get().heartColor) != Tweaks.REAL_COLOR) {
			throw new AssertionError("FAILED: Normal hearts did not take the color back");
		}

		context.setScreen(() -> null);
		context.runOnClient(mc -> {
			Tweaks.get().heartColor = 0x5555FF;
			System.getProperties().put("osmium.tweaks.owner", "another mod");
		});
		expectHeart(context, "other mod applies the tweaks", 0xFF1313, 0xFFC8C8, 0xD4AF37);
		context.runOnClient(mc -> Tweaks.claim());
		// Poison must still be readable.
		world.getServer().runCommand("effect give @p poison 60 0 true");
		context.waitTicks(3);
		int poisoned = heartPixel(context, "poison", 0, 4, 3);
		context.takeScreenshot("tweaks-hearts-poison");
		if ((poisoned & 0xFFFFFF) == 0x5555FF) {
			throw new AssertionError("FAILED: poisoned hearts lost their own color");
		}
		world.getServer().runCommand("effect clear @p");
		world.getServer().runCommand("gamemode creative @p");
		context.runOnClient(mc -> Tweaks.resetAll());
		context.waitTicks(5);
		System.out.println("[TweaksTest] PASS: heart colors and hardcore hearts");
	}

	/** Checks the middle and the shine (or hardcore eye) of the first heart, and the middle of the first absorption heart. */
	private static void expectHeart(ClientGameTestContext context, String when, int middle, int shine, int absorption) {
		context.waitTicks(3);
		context.runOnClient(mc -> mc.gui.hud.getChat().clearMessages(false)); // chat lines can cover the hearts
		context.waitTicks(1);
		int[] want = {middle, shine, absorption};
		int[] got = {heartPixel(context, when, 0, 4, 3), heartPixel(context, when, 0, 2, 2), heartPixel(context, when, 1, 4, 3)};
		for (int i = 0; i < want.length; i++) {
			for (int shift = 0; shift <= 16; shift += 8) {
				if (Math.abs((want[i] >> shift & 255) - (got[i] >> shift & 255)) > 12) {
					throw new AssertionError("FAILED: hearts, " + when + ": pixel " + i + " is " + Integer.toHexString(got[i]) + ", expected "
							+ Integer.toHexString(want[i]));
				}
			}
		}
	}

	/** The color on screen of a pixel of the first heart in this row (health is 0, absorption above it 1). */
	private static int heartPixel(ClientGameTestContext context, String when, int row, int px, int py) {
		Path shot = context.takeScreenshot("tweaks-hearts-" + when.replaceAll("[ ,]+", "-"));
		int[] at = context.computeOnClient(mc -> new int[] {mc.getWindow().getGuiScaledWidth() / 2 - 91 + px,
				mc.getWindow().getGuiScaledHeight() - 39 - row * 10 + py, mc.getWindow().getGuiScale()});
		try {
			return ImageIO.read(shot.toFile()).getRGB(at[0] * at[2] + at[2] / 2, at[1] * at[2] + at[2] / 2) & 0xFFFFFF;
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	// ---------------------------------------------------------------- screens

	private static void screens(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			Tweaks.get().mainHand.size = 0.4f;
			Tweaks.get().crosshair = Tweaks.Crosshair.CUSTOM.name();
			Tweaks.setHidden(Tweaks.Particle.CRIT, true);
			Tweaks.get().totemSize = 0.5f;
		});
		for (TweaksScreen.Section section : TweaksScreen.Section.values()) {
			context.runOnClient(mc -> TweaksScreen.section = section);
			context.setScreen(TweaksScreen::new);
			context.waitTicks(5);
			context.takeScreenshot("tweaks-screen-" + section.name().toLowerCase(java.util.Locale.ROOT));
		}
		context.setScreen(() -> null);
		context.runOnClient(mc -> TweaksScreen.section = TweaksScreen.Section.HELD);
	}
}
