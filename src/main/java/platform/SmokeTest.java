package platform;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.server.MinecraftServer;

/**
 * Development-only check for loaders and versions without in-game tests (left out of release jars).
 * Started with -Dosmiumutils.smoketest=<name> (the runSmoke task): joins a test world, turns every feature on, opens
 * every screen, takes a screenshot of each into screenshots/, logs SMOKETEST PASS / FAIL and quits.
 * Anything that crashes the game shows up as a crash report instead.
 */
public final class SmokeTest {
	private static final String NAME = System.getProperty("osmiumutils.smoketest", "smoke");
	private static final List<String> FAILED = new ArrayList<>();
	private static final Map<String, Runnable> MENU = new LinkedHashMap<>();
	private static final List<Step> STEPS = new ArrayList<>();
	private static int ticks;
	private static int next;
	private static boolean joining;
	private static com.sun.net.httpserver.HttpServer skinServer;

	private record Step(String name, Runnable action) {
	}

	private SmokeTest() {
	}

	public static void start() {
		log("started");
		step("setup", SmokeTest::setup);
		step("world", () -> {
		});
		step("menu", () -> open(new myutils.MenuScreen()));
		step("commands", () -> open(new myutils.CommandsScreen(null)));
		step("command-generator", () -> open(new statshud.CommandGenScreen()));
		step("pack-mixer", () -> open(statshud.Ui.open(statshud.Ui.Tab.PVP)));
		step("tweaks", () -> open(statshud.Ui.open(statshud.Ui.Tab.TWEAKS)));
		step("tweaks-particles", () -> {
			statshud.TweaksScreen.section = statshud.TweaksScreen.Section.PARTICLES;
			open(statshud.Ui.open(statshud.Ui.Tab.TWEAKS));
		});
		// Iron armor with the Silence trim in gold, and in diamond on the legs; the boots' real trim is hidden.
		step("tweaks-trims", () -> {
			for (String piece : new String[] {"head iron_helmet", "chest iron_chestplate", "legs iron_leggings", "feet iron_boots"}) {
				command("item replace entity @a armor." + piece.replace(" ", " with "));
			}
			command("item replace entity @a armor.feet with iron_boots[trim={pattern:\"minecraft:rib\",material:\"minecraft:redstone\"}]");
			statshud.Tweaks.resetAll();
			for (var slot : statshud.Tweaks.ARMOR) {
				statshud.Tweaks.trim(slot).pattern = "minecraft:silence";
			}
			statshud.Tweaks.trim(net.minecraft.world.entity.EquipmentSlot.LEGS).material = "minecraft:diamond";
			statshud.Tweaks.trim(net.minecraft.world.entity.EquipmentSlot.FEET).pattern = statshud.Tweaks.NO_TRIM;
			statshud.TweaksScreen.section = statshud.TweaksScreen.Section.TRIMS;
			open(statshud.Ui.open(statshud.Ui.Tab.TWEAKS));
		});
		// Blue health and green absorption hearts, both hardcore: in the preview, then on the HUD.
		step("tweaks-hearts", () -> {
			command("gamemode survival @a");
			command("effect give @a absorption 600 1 true");
			statshud.Tweaks.resetAll();
			statshud.Tweaks.claim();
			statshud.Tweaks.get().hardcoreHearts = true;
			statshud.Tweaks.get().heartColor = 0x5555FF;
			statshud.Tweaks.get().absorptionColor = 0x55FF55;
			statshud.TweaksScreen.section = statshud.TweaksScreen.Section.HEARTS;
			open(statshud.Ui.open(statshud.Ui.Tab.TWEAKS));
		});
		step("tweaks-hearts-hud", () -> open(null));
		step("tweaks-hearts-done", statshud.Tweaks::resetAll);
		// Wears a skin through a fake skin server, which must end up in your profile.
		step("skin-changer", () -> {
			try {
				var web = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("localhost", 0), 0);
				web.createContext("/", http -> {
					http.getRequestBody().readAllBytes();
					byte[] answer = "{\"skins\":[{\"state\":\"ACTIVE\",\"url\":\"http://textures.minecraft.net/texture/0\",\"variant\":\"SLIM\"}]}".getBytes();
					http.sendResponseHeaders(200, answer.length);
					http.getResponseBody().write(answer);
					http.close();
				});
				web.start();
				skinServer = web;
				skinchanger.SkinChanger.useTestServer(web.getAddress().getPort());
				java.nio.file.Path file = java.nio.file.Files.createTempFile("skin", ".png");
				var image = new java.awt.image.BufferedImage(64, 64, java.awt.image.BufferedImage.TYPE_INT_ARGB);
				for (int i = 0; i < 64 * 48; i++) {
					image.setRGB(i % 64, i / 64, 0xFF000000 | i * 2654435);
				}
				javax.imageio.ImageIO.write(image, "png", file.toFile());
				var skin = skinchanger.Library.add(file);
				open(new skinchanger.SkinsScreen(null));
				skinchanger.SkinChanger.wear(skin);
			} catch (java.io.IOException e) {
				throw new java.io.UncheckedIOException(e);
			}
		});
		step("skin-changer-worn", () -> {
			skinServer.stop(0); // or its thread keeps the game from closing
			if (!Minecraft.getInstance().getGameProfile().toString().contains("textures") || !skinchanger.SkinChanger.status().startsWith("You're wearing")) {
				throw new IllegalStateException("skin changer: " + skinchanger.SkinChanger.status() + ", " + Minecraft.getInstance().getGameProfile());
			}
			skinchanger.SkinChanger.useTestServer(0);
		});
		step("skin-changer-button", () -> open(new net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen(new TitleScreen())));
		step("skin-changer-escape", () -> open(new net.minecraft.client.gui.screens.PauseScreen(true)));
		step("texture-editor", () -> open(statshud.Ui.open(statshud.Ui.Tab.CREATE)));
		step("damage-preview-settings", () -> menu("Damage Preview|Settings"));
		step("tab-info-settings", () -> menu("Tab Info|Settings"));
		step("stats-hud-settings", () -> menu("Stats HUD|Settings"));
		step("fps-ping-settings", () -> {
			fpsping.FpsPing.setEnabled(true);
			menu("FPS & Ping|Settings");
		});
		step("coordinates-settings", () -> {
			coords.Coords.setEnabled(true);
			coords.Settings.get().otherDimension = true;
			menu("Coordinates|Settings");
		});
		step("free-look-settings", () -> menu("Free Look|Settings"));
		// Starts free look with its key, then turns the mouse: the camera goes around, the player stays.
		step("free-look-start", () -> {
			open(null);
			freelook.Settings.get().toggle = true;
			for (var key : Minecraft.getInstance().options.keyMappings) {
				if (key.getName().equals("key.freelook.look")) {
					var code = com.mojang.blaze3d.platform.InputConstants.getKey("key.keyboard.period");
					key.setKey(code);
					net.minecraft.client.KeyMapping.resetMapping();
					net.minecraft.client.KeyMapping.click(code);
				}
			}
		});
		step("free-look", () -> {
			var player = Minecraft.getInstance().player;
			float yaw = player.getYRot();
			player.turn(900, 100);
			if (!freelook.FreeLook.active() || player.getYRot() != yaw) {
				throw new IllegalStateException("free look: active " + freelook.FreeLook.active() + ", player turned from " + yaw + " to " + player.getYRot());
			}
		});
		step("free-look-end", () -> {
			freelook.Settings.get().toggle = false;
		});
		step("saturation-settings", () -> {
			open(null);
			menu("Saturation|Settings");
		});
		// 11 hunger, 6.5 saturation and steak in hand: blue outlines with the see-through preview to their left.
		step("saturation", () -> {
			open(null);
			command("item replace entity @a weapon.mainhand with cooked_beef 5");
			MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
			server.execute(() -> {
				var food = server.getPlayerList().getPlayers().get(0).getFoodData();
				food.setFoodLevel(11);
				food.setSaturation(6.5f);
			});
			saturation.Saturation.forceFlash = 1;
			saturation.Settings.get().color = 0xFF3080FF;
		});
		step("saturation-tooltip", () -> open(new Screen(net.minecraft.network.chat.Component.literal("Saturation")) {
			@Override
			public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
				super.extractRenderState(g, mouseX, mouseY, delta);
				g.setTooltipForNextFrame(this.font, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COOKED_CHICKEN), 40, 60);
			}
		}));
		step("saturation-done", () -> {
			open(null);
			saturation.Saturation.forceFlash = -1;
			saturation.Settings.set(new saturation.Settings());
			command("item replace entity @a weapon.mainhand with diamond_sword");
		});
		step("data-inspect-settings", () -> menu("Data Inspector|Settings"));
		step("data-inspect-viewer", () -> {
			// Item and entity data must encode on every version; the overlay then shows the locked husk.
			var player = Minecraft.getInstance().player;
			var held = player.getMainHandItem();
			String snbt = datainspect.DataInspect.itemSnbt(held, datainspect.Settings.Show.FULL);
			String give = datainspect.DataInspect.giveCommand(held);
			if (snbt == null || give == null || !snbt.contains("minecraft:diamond_sword")) {
				throw new IllegalStateException("item data: " + snbt + " / " + give);
			}
			log("item data: " + snbt + " give: " + give);
			net.minecraft.world.entity.Entity husk = player; // if the husk isn't found (normal worlds), read yourself
			for (var e : player.level().getEntities(player, player.getBoundingBox().inflate(64),
					e -> net.minecraft.world.entity.EntityType.getKey(e.getType()).getPath().equals("husk"))) {
				husk = e;
			}
			var tag = datainspect.DataInspect.entityTag(husk);
			if (tag == null || !tag.toString().contains("\"" + net.minecraft.world.entity.EntityType.getKey(husk.getType()) + "\"")) {
				throw new IllegalStateException("entity data: " + tag);
			}
			log("entity data of " + husk.getType() + ": " + tag.toString().length() + " characters");
			datainspect.DataInspect.lock(husk);
			datainspect.Settings.get().entityOverlay = true;
			open(new datainspect.ViewerScreen(null, "Diamond Sword", snbt, held.copy()));
		});
		step("image-text", () -> {
			// A small picture as tooltip and book: both items must turn into /give commands on every version.
			java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB);
			for (int y = 0; y < 16; y++) {
				for (int x = 0; x < 16; x++) {
					img.setRGB(x, y, x < 4 && y < 4 ? 0 : 0xFF000000 | (x * 16) << 16 | (y * 16) << 8 | 0x80);
				}
			}
			try {
			java.nio.file.Path file = java.nio.file.Files.createTempFile("smoke", ".png");
			javax.imageio.ImageIO.write(img, "png", file.toFile());
			imagetext.Settings s = new imagetext.Settings();
			s.imagePath = file.toString();
			s.width = 24;
			imagetext.Settings.set(s);
			var grid = imagetext.Pixels.tooltipGrid(imagetext.Pixels.load(file), s);
			String give = imagetext.ImageText.giveCommand(imagetext.ImageText.tooltipItem(grid, s));
			String book = imagetext.ImageText.giveCommand(imagetext.ImageText.book("Smoke", "me",
					imagetext.Pixels.bookPages(imagetext.Pixels.bookGrid(imagetext.Pixels.load(file), s))));
			if (give == null || book == null || !give.contains("lore") || !book.contains("written_book_content")) {
				throw new IllegalStateException("image text: " + give + " / " + book);
			}
			log("image text: " + grid.cols() + "x" + grid.rows() + ", tooltip command " + give.length() + ", book command " + book.length());
			open(new imagetext.ImageTextScreen(null));
			} catch (java.io.IOException e) {
				throw new java.io.UncheckedIOException(e);
			}
		});
		step("book-editor", () -> {
			imagetext.Settings.get().bookPagesText = new java.util.ArrayList<>(java.util.List.of("&cRed &lbold&r and &#3366FFblue"));
			open(new imagetext.BookEditorScreen(null));
		});
		step("inventory-locks", () -> {
			// Lock the sword, so the red lock overlay shows in the screenshot.
			var player = Minecraft.getInstance().player;
			for (var slot : player.inventoryMenu.slots) {
				if (slot.getItem().is(net.minecraft.world.item.Items.DIAMOND_SWORD)) {
					statshud.Locks.resetMode();
					statshud.Locks.setMode(statshud.Locks.Mode.LOCK);
					statshud.Locks.applyMode(slot);
					statshud.Locks.resetMode();
				}
			}
			open(new InventoryScreen(player));
		});
		step("fire-particles", () -> {
			open(null);
			statshud.Tweaks.previewFire();
			command("execute at @p run particle minecraft:flame ~ ~1 ~2 0.3 0.3 0.3 0 40");
		});
		step("damage-preview", () -> {
			command("execute as @p at @s facing entity @e[type=husk,limit=1,sort=nearest] eyes run tp @s ~ ~ ~ ~ ~");
		});
		step("tab-info-on-self", () -> {
			tabinfo.TabInfo.forceTarget(Minecraft.getInstance().player);
			Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
		});
		// OSMIUM_SMOKE_ONLY=saturation runs just the steps whose name starts with that (and the setup).
		String only = System.getenv("OSMIUM_SMOKE_ONLY");
		if (only != null && !only.isBlank()) {
			STEPS.removeIf(s -> !s.name().startsWith(only) && !s.name().equals("setup") && !s.name().equals("world"));
		}
		Platform.onTick(SmokeTest::tick);
	}

	private static void setup() {
		Minecraft mc = Minecraft.getInstance();
		for (Consumer<BiConsumer<Supplier<String>, Runnable>> menu : menus()) {
			menu.accept((label, action) -> MENU.put(label.get(), action));
		}
		log("menu buttons: " + MENU.keySet());
		// Keep running (no pause menu in the screenshots) when the window isn't in front.
		mc.options.pauseOnLostFocus = false;
		command("time set day");
		command("gamemode survival @a");
		command("execute as @p at @s run tp @s ~ ~ ~ 0 0");
		command("execute at @p run summon husk ~ ~ ~4 {NoAI:1b}");
		command("execute at @p run summon villager ~2 ~ ~5 {NoAI:1b}");
		command("item replace entity @a weapon.mainhand with diamond_sword");
		command("item replace entity @a armor.chest with diamond_chestplate");
		command("item replace entity @a weapon.offhand with fishing_rod");
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static List<Consumer<BiConsumer<Supplier<String>, Runnable>>> menus() {
		return (List) Platform.entrypoints("myutils_menu", Consumer.class);
	}

	private static int waiting;

	private static void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null) {
			// Join from the title screen, or from whatever first screen the game opened (e.g. after
			// another version rewrote options.txt) once loading is done.
			if (!joining && mc.gui.overlay() == null && (mc.gui.screen() instanceof TitleScreen || ++waiting > 100)) {
				log("joining from " + (mc.gui.screen() == null ? "no screen" : mc.gui.screen().getClass().getName()));
				joining = true;
				joinWorld(mc);
			}
			return;
		}
		ticks++;
		// Each step: run at its start, screenshot 15 ticks later, next step 25 ticks after the start.
		int at = 60 + next * 25;
		if (next < STEPS.size() && ticks == at) {
			Step s = STEPS.get(next);
			try {
				s.action().run();
				log("ok: " + s.name());
			} catch (Throwable t) {
				FAILED.add(s.name());
				log("FAIL: " + s.name() + ": " + t);
				t.printStackTrace();
			}
		} else if (next < STEPS.size() && ticks == at + 15) {
			screenshot(mc, STEPS.get(next).name());
			next++;
		} else if (next == STEPS.size() && ticks == at + 10) {
			log(FAILED.isEmpty() ? "SMOKETEST PASS" : "SMOKETEST FAIL " + FAILED);
			mc.stop();
		}
	}

	// Opens the "smoke" world, creating a flat creative-commands world the first time.
	private static void joinWorld(Minecraft mc) {
		String id = "smoke-" + NAME;
		if (mc.getLevelSource().levelExists(id)) {
			mc.createWorldOpenFlows().openWorld(id, () -> mc.gui.setScreen(new TitleScreen()));
			return;
		}
		//? if >=26.1 {
		LevelSettings settings = new LevelSettings(id, GameType.SURVIVAL,
				new LevelSettings.DifficultySettings(Difficulty.EASY, false, false), true, WorldDataConfiguration.DEFAULT);
		//?} elif >=1.21.11 {
		/*LevelSettings settings = new LevelSettings(id, GameType.SURVIVAL, false, Difficulty.EASY, true,
				new net.minecraft.world.level.gamerules.GameRules(WorldDataConfiguration.DEFAULT.enabledFeatures()), WorldDataConfiguration.DEFAULT);
		*///?} elif >=1.21.2 {
		/*LevelSettings settings = new LevelSettings(id, GameType.SURVIVAL, false, Difficulty.EASY, true,
				new net.minecraft.world.level.GameRules(WorldDataConfiguration.DEFAULT.enabledFeatures()), WorldDataConfiguration.DEFAULT);
		*///?} else {
		/*LevelSettings settings = new LevelSettings(id, GameType.SURVIVAL, false, Difficulty.EASY, true,
				new net.minecraft.world.level.GameRules(), WorldDataConfiguration.DEFAULT);
		*///?}
		mc.createWorldOpenFlows().createFreshLevel(id, settings, SelectWorldScreen.TEST_OPTIONS,
				WorldPresets::createTestWorldDimensions, new TitleScreen());
	}

	private static void step(String name, Runnable action) {
		STEPS.add(new Step(name, action));
	}

	private static void open(Screen screen) {
		Minecraft.getInstance().gui.setScreen(screen);
	}

	private static void menu(String label) {
		Runnable action = MENU.get(label);
		if (action == null) {
			throw new IllegalStateException("no menu button " + label);
		}
		action.run();
	}

	private static void command(String command) {
		MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
		server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
	}

	private static void screenshot(Minecraft mc, String step) {
		//? if >=26.2 {
		var target = mc.gameRenderer.mainRenderTarget();
		//?} else {
		/*var target = mc.getMainRenderTarget();
		*///?}
		//? if >=1.21.6 {
		Screenshot.grab(mc.gameDirectory, NAME + "-" + step + ".png", target, 1, message -> {
		});
		//?} else {
		/*Screenshot.grab(mc.gameDirectory, NAME + "-" + step + ".png", target, message -> {
		});
		*///?}
	}

	private static void log(String message) {
		System.out.println("[OsmiumSmoke " + NAME + "] " + message);
	}
}
