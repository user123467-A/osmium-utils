package statshud.test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.imageio.ImageIO;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.pack.PackFormat;
import net.minecraft.server.packs.resources.Resource;
import statshud.PackMixer;
import statshud.PackMixerScreen;
import statshud.TextureEditorScreen;
import statshud.Ui;

/**
 * Pack Mixer and Create, end to end: two test packs are put in the resourcepacks
 * folder, the red pack's sword is picked by clicking its cell, Apply builds the mix,
 * and the game's loaded texture must really be red. Then a stick is drawn on in the
 * editor (one pixel by a real mouse click), saved, applied and checked the same way.
 */
public class PackMixerTest implements FabricClientGameTest {
	private static final String SWORD = "minecraft:textures/item/diamond_sword.png";
	private static final String TOTEM = "minecraft:textures/item/totem_of_undying.png";
	private static final String STICK = "minecraft:textures/item/stick.png";
	private static final String APPLE = "minecraft:textures/item/apple.png";
	private static final String RED_ID = "file/Test Red PvP.zip";
	private static final String BLUE_ID = "file/Test Blue Pack";
	private static final int RED = 0xFFE01010;
	private static final int BLUE = 0xFF1030E0;
	private static final int GREEN = 0xFF10E010;

	@Override
	public void runTest(ClientGameTestContext context) {
		Path packs = context.computeOnClient(mc -> mc.getResourcePackDirectory());
		try {
			makePacks(packs);
		} catch (IOException e) {
			throw new AssertionError("FAILED: could not make test packs", e);
		}
		context.runOnClient(mc -> {
			PackMixer.get().picks.clear();
			PackMixer.get().presets.clear();
			PackMixer.save();
			PackMixerScreen.resetForTests();
			TextureEditorScreen.resetForTests();
		});
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(40);
			world.getServer().runCommand("time set noon");
			world.getServer().runCommand("item replace entity @p weapon.mainhand with diamond_sword");
			world.getServer().runCommand("item replace entity @p weapon.offhand with stick");
			world.getServer().runCommand("tp @p 0.5 -60 0.5 0 10");
			context.waitTicks(10);

			scan(context);
			pickAndApply(context);
			editAndApply(context);
			pickOverOwn(context);
			presets(context);
			enabledPackUnderneath(context);
			screenshots(context);
		} finally {
			cleanUp(context, packs);
		}
	}

	// ---------------------------------------------------------------- packs on disk

	private static void makePacks(Path dir) throws IOException {
		Files.createDirectories(dir);
		// A zip pack: red sword and red totem.
		Path zip = dir.resolve("Test Red PvP.zip");
		try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
			put(out, "pack.mcmeta", packMeta("Red test pack").getBytes());
			put(out, "assets/minecraft/textures/item/diamond_sword.png", png(RED));
			put(out, "assets/minecraft/textures/item/totem_of_undying.png", png(RED));
		}
		// A folder pack: blue sword and blue stick.
		Path folder = dir.resolve("Test Blue Pack");
		Files.createDirectories(folder.resolve("assets/minecraft/textures/item"));
		Files.writeString(folder.resolve("pack.mcmeta"), packMeta("Blue test pack"));
		Files.write(folder.resolve("assets/minecraft/textures/item/diamond_sword.png"), png(BLUE));
		Files.write(folder.resolve("assets/minecraft/textures/item/stick.png"), png(BLUE));
	}

	private static void put(ZipOutputStream out, String name, byte[] data) throws IOException {
		out.putNextEntry(new ZipEntry(name));
		out.write(data);
		out.closeEntry();
	}

	private static String packMeta(String description) {
		PackFormat f = SharedConstants.getCurrentVersion().packVersion(PackType.CLIENT_RESOURCES);
		return "{\"pack\":{\"description\":\"" + description + "\",\"min_format\":[" + f.major() + "," + f.minor()
				+ "],\"max_format\":[" + f.major() + "," + f.minor() + "]}}";
	}

	/** A 16x16 sword-ish diagonal in one colour on a see-through background. */
	private static byte[] png(int argb) throws IOException {
		BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		for (int i = 0; i < 16; i++) {
			for (int t = -1; t <= 1; t++) {
				int x = Math.clamp(i + t, 0, 15);
				image.setRGB(x, 15 - i, argb);
			}
		}
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		ImageIO.write(image, "png", bytes);
		return bytes.toByteArray();
	}

	// ---------------------------------------------------------------- scanning

	private static void scan(ClientGameTestContext context) {
		List<String> found = context.computeOnClient(mc -> {
			PackMixer.rescan();
			List<String> out = new ArrayList<>();
			for (PackMixer.Source s : PackMixer.sourcesFor(SWORD)) {
				out.add(s.id());
			}
			return out;
		});
		System.out.println("[PackMixerTest] packs with the diamond sword: " + found);
		if (!found.equals(List.of(PackMixer.VANILLA, "file/Test Blue Pack", RED_ID))) {
			throw new AssertionError("FAILED: scan should find vanilla, the blue folder pack and the red zip pack, got " + found);
		}
		boolean vanillaHasMany = context.computeOnClient(mc -> PackMixer.source(PackMixer.VANILLA).textures().size() > 1000);
		if (!vanillaHasMany) {
			throw new AssertionError("FAILED: vanilla textures were not listed");
		}
		System.out.println("[PackMixerTest] PASS: scans zip and folder packs and vanilla");
	}

	// ---------------------------------------------------------------- pick by clicking, apply, check the game

	private static void pickAndApply(ClientGameTestContext context) {
		context.runOnClient(mc -> PackMixerScreen.select("Diamond Sword"));
		context.setScreen(() -> new PackMixerScreen(Ui.Tab.PVP));
		context.waitTicks(5);
		int scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
		int width = context.computeOnClient(mc -> mc.getWindow().getGuiScaledWidth());
		int height = context.computeOnClient(mc -> mc.getWindow().getGuiScaledHeight());
		context.takeScreenshot("packmixer-pvp-before");
		System.out.println("[PackMixerTest] gui " + width + "x" + height + " scale " + scale);
		// Third cell (vanilla, blue, red), wherever the layout put it.
		int[] cell = context.computeOnClient(mc -> ((PackMixerScreen) mc.gui.screen()).cell(2));
		click(context, scale, cell[0] + 25, cell[1] + 25);
		String pick = context.computeOnClient(mc -> PackMixer.pick(SWORD));
		if (!pick.equals(RED_ID)) {
			throw new AssertionError("FAILED: clicking the red pack's cell should pick it, pick is " + pick);
		}
		System.out.println("[PackMixerTest] PASS: clicking a pack's cell picks it");
		context.takeScreenshot("packmixer-pvp-picked");

		// The Apply button, bottom right.
		click(context, scale, width - 34, height - 10);
		waitForTexture(context, SWORD, RED);
		System.out.println("[PackMixerTest] PASS: Apply builds the mix and the game loads the red sword");

		boolean onTop = context.computeOnClient(mc -> {
			List<String> selected = new ArrayList<>(mc.getResourcePackRepository().getSelectedIds());
			return selected.get(selected.size() - 1).equals(PackMixer.MIX_ID) && mc.options.resourcePacks.contains(PackMixer.MIX_ID);
		});
		if (!onTop) {
			throw new AssertionError("FAILED: the mix pack should be selected, on top, and saved in options");
		}
		int totem = loadedPixel(context, TOTEM);
		if (totem == RED) {
			throw new AssertionError("FAILED: only the picked texture should come from the red pack, the totem did too");
		}
		System.out.println("[PackMixerTest] PASS: mix is on top, unpicked textures stay vanilla");
		context.setScreen(() -> null);
		context.waitTicks(5);
		context.takeScreenshot("packmixer-red-sword-in-hand");
	}

	private static void click(ClientGameTestContext context, int scale, int x, int y) {
		context.getInput().setCursorPos(x * scale, y * scale);
		context.waitTicks(2);
		context.getInput().pressMouse(0);
		context.waitTicks(3);
	}

	/** Waits for the reload, then checks the loaded texture comes from the mix and has the colour. */
	private static void waitForTexture(ClientGameTestContext context, String texture, int color) {
		context.waitFor(mc -> {
			int c = loadedPixelNow(mc, texture);
			String source = source(mc, texture);
			return c == color && PackMixer.MIX_ID.equals(source) && mc.gui.overlay() == null; // reload finished
		}, 400);
		context.waitTicks(10);
	}

	private static int loadedPixel(ClientGameTestContext context, String texture) {
		return context.computeOnClient(mc -> loadedPixelNow(mc, texture));
	}

	/** The colour of the first solid pixel of the texture the game has loaded now. */
	private static int loadedPixelNow(Minecraft mc, String texture) {
		Resource resource = mc.getResourceManager().getResource(Identifier.parse(texture)).orElse(null);
		if (resource == null) {
			return 0;
		}
		try (InputStream in = resource.open()) {
			BufferedImage image = ImageIO.read(in);
			for (int y = 0; y < image.getHeight(); y++) {
				for (int x = 0; x < image.getWidth(); x++) {
					int c = image.getRGB(x, y);
					if ((c >>> 24) == 255) {
						return c;
					}
				}
			}
		} catch (IOException e) {
			return 0;
		}
		return 0;
	}

	private static String source(Minecraft mc, String texture) {
		return mc.getResourceManager().getResource(Identifier.parse(texture)).map(Resource::sourcePackId).orElse("");
	}

	// ---------------------------------------------------------------- the editor

	private static void editAndApply(ClientGameTestContext context) {
		context.setScreen(() -> {
			TextureEditorScreen editor = new TextureEditorScreen();
			editor.openTexture(STICK, PackMixer.VANILLA);
			return editor;
		});
		context.waitTicks(5);
		context.runOnClient(mc -> {
			TextureEditorScreen.tool = TextureEditorScreen.Tool.FILL;
			TextureEditorScreen.setColorForTests(GREEN);
		});
		// A real click on the canvas, top-left pixel, with Fill: fills the see-through background green.
		int scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
		int[] canvas = context.computeOnClient(mc -> ((TextureEditorScreen) mc.gui.screen()).canvasForTests());
		int cx = canvas[0];
		int top = canvas[1];
		int cell = canvas[2];
		context.takeScreenshot("create-before-click");
		click(context, scale, cx + cell / 2, top + cell / 2);
		int corner = context.computeOnClient(mc -> TextureEditorScreen.current().get(0, 0));
		if (corner != GREEN) {
			throw new AssertionError("FAILED: clicking the canvas with Fill should paint it, pixel 0,0 is "
					+ Integer.toHexString(corner));
		}
		System.out.println("[PackMixerTest] PASS: drawing on the canvas with the mouse works");
		context.takeScreenshot("create-editing-stick");

		// Save (Ctrl+S) and Apply.
		context.getInput().holdKey(InputConstants.KEY_LCONTROL);
		context.getInput().pressKey(InputConstants.KEY_S);
		context.getInput().releaseKey(InputConstants.KEY_LCONTROL);
		context.waitTicks(3);
		boolean saved = context.computeOnClient(mc -> Files.exists(PackMixer.ownFile(STICK)) && PackMixer.own().contains(STICK));
		if (!saved) {
			throw new AssertionError("FAILED: Ctrl+S should save the stick to your textures");
		}
		context.runOnClient(mc -> PackMixer.apply());
		waitForTexture(context, STICK, GREEN);
		if (loadedPixel(context, SWORD) != RED) {
			throw new AssertionError("FAILED: the red sword pick should stay after adding your own texture");
		}
		System.out.println("[PackMixerTest] PASS: your saved texture is in the game after Apply, picks kept");

		// Animation: two frames make a 16x32 strip with an .mcmeta.
		boolean animated = context.computeOnClient(mc -> {
			TextureEditorScreen editor = new TextureEditorScreen();
			editor.openTexture(APPLE, PackMixer.VANILLA);
			editor.addFrame();
			TextureEditorScreen.plot(0, 0, GREEN);
			editor.saveTexture();
			Path file = PackMixer.ownFile(APPLE);
			try {
				PackMixer.Img img = PackMixer.decode(Files.readAllBytes(file));
				return img.h == img.w * 2 && Files.exists(Path.of(file + ".mcmeta"));
			} catch (IOException e) {
				return false;
			}
		});
		if (!animated) {
			throw new AssertionError("FAILED: a texture with two frames should save as an animation");
		}
		System.out.println("[PackMixerTest] PASS: frames save as an animated texture");
	}

	// ---------------------------------------------------------------- presets

	private static void presets(ClientGameTestContext context) {
		boolean ok = context.computeOnClient(mc -> {
			PackMixer.savePreset("My PvP");
			PackMixer.setPick(SWORD, PackMixer.VANILLA);
			boolean cleared = PackMixer.pick(SWORD).equals(PackMixer.VANILLA);
			PackMixer.loadPreset("My PvP");
			PackMixer.load(); // read back from the file
			return cleared && PackMixer.pick(SWORD).equals(RED_ID) && PackMixer.get().presets.containsKey("My PvP");
		});
		if (!ok) {
			throw new AssertionError("FAILED: presets should save and load picks");
		}
		System.out.println("[PackMixerTest] PASS: presets save, load and are kept in the file");
	}

	// ---------------------------------------------------------------- screenshots of each screen

	private static void screenshots(ClientGameTestContext context) {
		context.setScreen(() -> new PackMixerScreen(Ui.Tab.ALL));
		context.waitTicks(5);
		context.takeScreenshot("packmixer-all");
		context.setScreen(() -> {
			TextureEditorScreen.resetForTests();
			return new TextureEditorScreen();
		});
		context.waitTicks(5);
		int empty = context.computeOnClient(mc -> ((TextureEditorScreen) mc.gui.screen()).browseResultsForTests().size());
		if (empty != 0) {
			throw new AssertionError("FAILED: Create should list nothing before you search, listed " + empty);
		}
		context.getInput().typeChars("diamond_sw");
		context.waitTicks(10);
		List<String> found = context.computeOnClient(mc -> List.copyOf(((TextureEditorScreen) mc.gui.screen()).browseResultsForTests()));
		System.out.println("[PackMixerTest] search diamond_sw: " + found);
		if (found.isEmpty() || !found.get(0).equals(SWORD) || found.size() > 60) {
			throw new AssertionError("FAILED: searching should find the diamond sword first, got " + found);
		}
		context.takeScreenshot("create-browser");
		int browseScale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
		int rowY = context.computeOnClient(mc -> ((TextureEditorScreen) mc.gui.screen()).browseTopForTests()) + 7;
		click(context, browseScale, 160, rowY);
		String opened = context.computeOnClient(mc -> String.valueOf(TextureEditorScreen.editing()));
		if (!opened.equals(SWORD)) {
			throw new AssertionError("FAILED: clicking a search result should open it, opened " + opened);
		}
		System.out.println("[PackMixerTest] PASS: Create lists nothing until you search, then finds and opens it");
		context.takeScreenshot("create-opened-from-search");
		int scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
		int height = context.computeOnClient(mc -> mc.getWindow().getGuiScaledHeight());
		context.setScreen(() -> new PackMixerScreen(Ui.Tab.PVP));
		context.waitTicks(5);
		click(context, scale, 95, height - 10); // Presets
		context.takeScreenshot("packmixer-presets");
		context.setScreen(() -> null);
	}

	// ---------------------------------------------------------------- your texture is a choice, with a name

	private static void pickOverOwn(ClientGameTestContext context) {
		// Name it in the editor's name box.
		context.setScreen(() -> {
			TextureEditorScreen editor = new TextureEditorScreen();
			editor.openTexture(STICK, PackMixer.OWN);
			return editor;
		});
		context.waitTicks(5);
		context.runOnClient(mc -> ((TextureEditorScreen) mc.gui.screen()).nameBoxForTests().setValue("Green stick"));
		String name = context.computeOnClient(mc -> PackMixer.sourceName(PackMixer.OWN, STICK));
		if (!name.equals("Green stick")) {
			throw new AssertionError("FAILED: your texture's name should be kept, got " + name);
		}
		System.out.println("[PackMixerTest] PASS: you can name your own texture");
		context.takeScreenshot("create-named");

		// Pick Vanilla for the stick in the mixer, apply: the game shows the plain stick again.
		context.setScreen(() -> null);
		context.runOnClient(mc -> {
			PackMixer.setPick(STICK, PackMixer.VANILLA);
			PackMixer.apply();
		});
		context.waitFor(mc -> PackMixer.MIX_ID.equals(source(mc, STICK)) && loadedPixelNow(mc, STICK) != GREEN
				&& mc.gui.overlay() == null, 400);
		context.waitTicks(10);
		System.out.println("[PackMixerTest] PASS: picking Vanilla over your own texture works after Apply");

		// And picking yours again brings it back.
		context.runOnClient(mc -> {
			PackMixer.setPick(STICK, PackMixer.OWN);
			PackMixer.apply();
		});
		waitForTexture(context, STICK, GREEN);
		System.out.println("[PackMixerTest] PASS: picking your own texture again brings it back");
	}

	// ---------------------------------------------------------------- a pack you already have enabled

	/** Like a player who has their own pack on in Main packs, then picks Vanilla for one item. */
	private static void enabledPackUnderneath(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			PackMixer.get().picks.clear();
			PackMixer.save();
			var repo = mc.getResourcePackRepository();
			List<String> selected = new ArrayList<>(repo.getSelectedIds());
			selected.remove(PackMixer.MIX_ID);
			selected.add(BLUE_ID);
			repo.setSelected(selected);
			PackMixer.apply();
		});
		context.waitFor(mc -> loadedPixelNow(mc, SWORD) == BLUE && mc.gui.overlay() == null, 400);
		context.waitTicks(10);

		context.runOnClient(mc -> PackMixerScreen.select("Diamond Sword"));
		context.setScreen(() -> new PackMixerScreen(Ui.Tab.PVP));
		context.waitTicks(10);
		String shown = context.computeOnClient(mc -> PackMixer.pick(SWORD));
		String explicit = context.computeOnClient(mc -> String.valueOf(PackMixer.explicitPick(SWORD)));
		if (!shown.equals(BLUE_ID) || !explicit.equals("null")) {
			throw new AssertionError("FAILED: with Test Blue Pack enabled the sword should show as from it, shows "
					+ shown + " (pick " + explicit + ")");
		}
		System.out.println("[PackMixerTest] PASS: an enabled pack's texture is shown as that pack, not as Vanilla");
		context.takeScreenshot("packmixer-enabled-pack");

		int scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
		int[] cell = context.computeOnClient(mc -> ((PackMixerScreen) mc.gui.screen()).cell(0));
		click(context, scale, cell[0] + 25, cell[1] + 25);
		String picked = context.computeOnClient(mc -> String.valueOf(PackMixer.explicitPick(SWORD)));
		boolean waiting = context.computeOnClient(mc -> PackMixer.unapplied());
		if (!picked.equals(PackMixer.VANILLA) || !waiting) {
			throw new AssertionError("FAILED: clicking Vanilla should pick it and wait for Apply, pick " + picked);
		}
		context.takeScreenshot("packmixer-vanilla-picked");
		// Close with Escape, no Apply click: closing builds it.
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitFor(mc -> mc.gui.screen() == null, 40);
		context.waitFor(mc -> PackMixer.MIX_ID.equals(source(mc, SWORD)) && mc.gui.overlay() == null, 400);
		context.waitTicks(10);
		int now = loadedPixel(context, SWORD);
		if (now == BLUE || now == RED) {
			throw new AssertionError("FAILED: after picking Vanilla and closing, the sword should be vanilla, colour "
					+ Integer.toHexString(now));
		}
		System.out.println("[PackMixerTest] PASS: picking Vanilla beats an enabled pack, and closing applies it");
		context.takeScreenshot("packmixer-vanilla-sword-in-hand");
	}

	// ---------------------------------------------------------------- clean up

	private static void cleanUp(ClientGameTestContext context, Path packs) {
		context.runOnClient(mc -> {
			PackMixer.get().picks.clear();
			PackMixer.get().presets.clear();
			PackMixer.save();
			try {
				PackMixer.deleteOwn(STICK);
				PackMixer.deleteOwn(APPLE);
			} catch (IOException e) {
				// already gone
			}
			var repo = mc.getResourcePackRepository();
			List<String> selected = new ArrayList<>(repo.getSelectedIds());
			selected.remove(PackMixer.MIX_ID);
			selected.remove(BLUE_ID);
			repo.setSelected(selected);
			mc.options.updateResourcePacks(repo);
			PackMixer.rescan(); // closes the test zip so it can be deleted
		});
		context.waitTicks(40);
		context.runOnClient(mc -> {
			for (var source : new ArrayList<>(PackMixer.sources())) {
				if (source.resources() != null && !source.id().equals(PackMixer.VANILLA)) {
					source.resources().close();
				}
			}
		});
		for (String name : new String[] {"Test Red PvP.zip", "Test Blue Pack", PackMixer.MIX_FOLDER}) {
			deleteAll(packs.resolve(name));
		}
	}

	private static void deleteAll(Path path) {
		if (!Files.exists(path)) {
			return;
		}
		try (Stream<Path> walk = Files.walk(path)) {
			for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
				Files.deleteIfExists(p);
			}
		} catch (IOException e) {
			System.out.println("[PackMixerTest] could not delete " + path + ": " + e);
		}
	}
}
