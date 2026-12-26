package statshud.test;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;

import javax.imageio.ImageIO;

import com.mojang.blaze3d.platform.InputConstants;
import com.sun.net.httpserver.HttpServer;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import skinchanger.Library;
import skinchanger.Settings;
import skinchanger.SkinChanger;
import skinchanger.SkinsScreen;
import statshud.mixin.ScreenInvoker;

/**
 * Skin Changer, against a fake skin server on this PC (the real one is never contacted): what is sent, errors, your own
 * game showing the new skin, and leaving and joining a real dedicated server again.
 */
public class SkinChangerTest implements FabricClientGameTest {
	/** A skin that has been on Minecraft's texture server for years (Notch's). */
	private static final String TEXTURE = "292009a4925b58f02c77dadc3ecef07ea4c7472f64e0fdc32ce5522489362680";

	private static volatile int answer = 200;
	private static volatile String token = "";
	private static volatile byte[] sent = {};
	private static volatile int requests;

	@Override
	public void runTest(ClientGameTestContext context) {
		HttpServer web = null;
		try {
			web = start();
			int port = web.getAddress().getPort();
			context.runOnClient(mc -> SkinChanger.useTestServer(port));
			TestKeys.bind(context);
			clear();
			serverList(context);
			list(context);
			errors(context);
			ownWorld(context);
			rejoin(context);
		} catch (IOException e) {
			throw new AssertionError(e);
		} finally {
			context.runOnClient(mc -> SkinChanger.useTestServer(0));
			if (web != null) {
				web.stop(0);
			}
		}
	}

	private static HttpServer start() throws IOException {
		HttpServer web = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
		web.createContext("/", http -> {
			token = http.getRequestHeaders().getFirst("Authorization");
			sent = http.getRequestBody().readAllBytes();
			requests++;
			boolean slim = new String(sent, StandardCharsets.ISO_8859_1).contains("\r\nslim\r\n");
			byte[] body = (answer != 200 ? "{}" : "{\"id\":\"0\",\"name\":\"x\",\"skins\":[{\"id\":\"1\",\"state\":\"INACTIVE\",\"url\":\"no\",\"variant\":\"CLASSIC\"},"
					+ "{\"id\":\"2\",\"state\":\"ACTIVE\",\"url\":\"http://textures.minecraft.net/texture/" + TEXTURE + "\",\"variant\":\""
					+ (slim ? "SLIM" : "CLASSIC") + "\"}],\"capes\":[]}").getBytes(StandardCharsets.UTF_8);
			http.sendResponseHeaders(answer, body.length);
			http.getResponseBody().write(body);
			http.close();
		});
		web.start();
		return web;
	}

	private static void clear() throws IOException {
		for (Library.Skin skin : Library.list()) {
			Library.remove(skin);
		}
	}

	/** A skin with a flat color per body part; slim ones have an empty fourth arm column. */
	private static Path skin(String name, int color, boolean slim, int height) throws IOException {
		BufferedImage image = new BufferedImage(64, height, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < 64; x++) {
				boolean outer = x >= 32 && y < 16 || y >= 32 && y < 48 || y >= 48 && (x < 16 || x >= 48);
				if (!outer && !(slim && y >= 20 && y < 32 && x >= 54 && x < 56)) {
					image.setRGB(x, y, y < 16 ? 0xFFE0AC69 : x >= 40 || y >= 32 && x >= 32 ? 0xFFC68642 : color);
				}
			}
		}
		Path file = Files.createTempDirectory("skins").resolve(name + ".png");
		ImageIO.write(image, "png", file.toFile());
		return file;
	}

	/** Another mod's button in the corner of the server list (ServerHop's favourite star) must stay free. */
	private static void serverList(ClientGameTestContext context) {
		Identifier early = Identifier.fromNamespaceAndPath("osmiumutils", "test_star");
		ScreenEvents.AFTER_INIT.addPhaseOrdering(early, Event.DEFAULT_PHASE);
		ScreenEvents.AFTER_INIT.register(early, (mc, screen, width, height) -> {
			if (screen instanceof JoinMultiplayerScreen) {
				((ScreenInvoker) screen).statshud$addRenderableWidget(Button.builder(Component.literal("★"), b -> { }).bounds(width - 26, 6, 20, 20).build());
			}
		});
		context.setScreen(() -> new JoinMultiplayerScreen(new TitleScreen()));
		context.waitTicks(5);
		context.takeScreenshot("skins-server-list");
		Button star = button(context, "★");
		Button skins = button(context, "Skins");
		System.out.println("[SkinChangerTest] star at " + star.getX() + ", Skins at " + skins.getX() + " to " + (skins.getX() + skins.getWidth()));
		if (skins.getX() + skins.getWidth() > star.getX()) {
			throw new AssertionError("FAILED: Skins covers the star");
		}
		System.out.println("[SkinChangerTest] PASS: next to other mods' buttons");
	}

	private static Button button(ClientGameTestContext context, String text) {
		return context.computeOnClient(mc -> mc.gui.screen().children().stream()
				.filter(c -> c instanceof Button b && b.getMessage().getString().equals(text)).map(c -> (Button) c).findFirst().orElseThrow());
	}

	/** The Skins button on the title screen, dropping files, picking one and flipping its arms. */
	private static void list(ClientGameTestContext context) throws IOException {
		context.setScreen(TitleScreen::new);
		context.waitTicks(5);
		context.takeScreenshot("skins-title-button");
		context.clickScreenButton("Skins");
		context.waitTicks(3);
		Path bad = Files.createTempDirectory("skins").resolve("picture.png");
		ImageIO.write(new BufferedImage(20, 20, BufferedImage.TYPE_INT_ARGB), "png", bad.toFile());
		List<Path> files = List.of(skin("Blue", 0xFF3355CC, false, 64), skin("Red slim", 0xFFCC3333, true, 64), skin("Old", 0xFF33AA55, false, 32), bad);
		context.runOnClient(mc -> mc.gui.screen().onFilesDrop(files));
		context.waitTicks(3);
		List<Library.Skin> skins = Library.list();
		System.out.println("[SkinChangerTest] skins: " + skins.stream().map(s -> s.name() + (s.slim() ? " slim" : "")).toList());
		if (skins.size() != 3 || !skins.get(0).name().equals("Blue") || skins.get(0).slim() || !skins.get(2).slim() || !skins.get(1).old()) {
			throw new AssertionError("FAILED: three skins should be listed, only the red one slim");
		}
		pick(context, 0);
		context.clickScreenButton("Arms: Wide");
		context.waitTicks(2);
		if (!Library.list().get(0).slim()) {
			throw new AssertionError("FAILED: the arms button did nothing");
		}
		context.clickScreenButton("Arms: Slim");
		context.waitTicks(2);
		context.takeScreenshot("skins-screen");
		System.out.println("[SkinChangerTest] PASS: skins are listed and picked");
	}

	private static void pick(ClientGameTestContext context, int index) {
		int[] at = context.computeOnClient(mc -> {
			int[] card = ((SkinsScreen) mc.gui.screen()).card(index);
			int scale = mc.getWindow().getGuiScale();
			return new int[] {card[0] * scale, card[1] * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTick();
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
	}

	private static String profile(ClientGameTestContext context) {
		return context.computeOnClient(mc -> mc.getGameProfile().properties().get("textures").stream()
				.map(p -> new String(Base64.getDecoder().decode(p.value()), StandardCharsets.UTF_8)).findFirst().orElse(""));
	}

	private static void errors(ClientGameTestContext context) {
		String before = profile(context);
		for (int code : new int[] {401, 429, 400, 500}) {
			answer = code;
			context.clickScreenButton("Wear");
			context.waitFor(mc -> !SkinChanger.busy());
			String status = context.computeOnClient(mc -> SkinChanger.status());
			System.out.println("[SkinChangerTest] " + code + ": " + status);
			if (!status.startsWith("§c") || !profile(context).equals(before)) {
				throw new AssertionError("FAILED: a refused skin must say so and change nothing");
			}
		}
		context.takeScreenshot("skins-error");
		answer = 200;
		System.out.println("[SkinChangerTest] PASS: errors");
	}

	/** In your own world: the right file is sent and you wear the new skin at once, without leaving. */
	private static void ownWorld(ClientGameTestContext context) throws IOException {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(20);
			String old = context.computeOnClient(mc -> mc.player.getSkin().body().texturePath().toString());
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(5);
			context.takeScreenshot("skins-escape-menu");
			context.clickScreenButton("Skins");
			context.waitTicks(2);
			context.clickScreenButton("Done");
			context.waitTicks(2);
			if (!context.computeOnClient(mc -> mc.gui.screen() instanceof PauseScreen)) {
				throw new AssertionError("FAILED: Done should go back to the Escape menu");
			}
			context.setScreen(() -> null);
			context.waitTicks(2);
			context.getInput().pressKey(InputConstants.KEY_MINUS);
			context.waitTicks(3);
			pick(context, 2);
			int count = requests;
			context.clickScreenButton("Wear");
			context.waitFor(mc -> !SkinChanger.busy());
			context.waitTicks(5);
			byte[] file = Files.readAllBytes(Library.list().get(2).file());
			String form = new String(sent, StandardCharsets.ISO_8859_1);
			if (requests != count + 1 || !"Bearer test".equals(token) || !form.contains("name=\"variant\"\r\n\r\nslim\r\n")
					|| !form.contains("\r\n\r\n" + new String(file, StandardCharsets.ISO_8859_1) + "\r\n--")) {
				throw new AssertionError("FAILED: the skin server got something else (" + requests + ", " + token + ")");
			}
			String now = profile(context);
			if (!now.contains(TEXTURE) || !now.contains("\"model\":\"slim\"") || context.computeOnClient(mc -> mc.level == null)) {
				throw new AssertionError("FAILED: your own profile has " + now);
			}
			if (online()) {
				context.waitTicks(60);
				String skin = context.computeOnClient(mc -> mc.player.getSkin().body().texturePath().toString());
				System.out.println("[SkinChangerTest] skin was " + old + ", now " + skin);
				if (skin.equals(old)) {
					throw new AssertionError("FAILED: you still wear " + old);
				}
				context.setScreen(() -> null);
				context.runOnClient(mc -> mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT));
				context.waitTicks(5);
				context.takeScreenshot("skins-worn");
				context.runOnClient(mc -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
			}
			context.setScreen(() -> null);
		}
		System.out.println("[SkinChangerTest] PASS: worn at once in your own world");
	}

	private static boolean online() {
		try {
			return InetAddress.getByName("textures.minecraft.net") != null;
		} catch (UnknownHostException e) {
			System.out.println("[SkinChangerTest] no internet: not checking the downloaded texture");
			return false;
		}
	}

	/** On a server: with Rejoin off you stay, with it on a second click makes you leave and join again. */
	private static void rejoin(ClientGameTestContext context) {
		try (TestDedicatedServerContext server = context.worldBuilder().createServer(); TestDedicatedServerConnection connection = server.connect()) {
			context.waitTicks(20);
			context.runOnClient(mc -> Settings.get().rejoin = false);
			int first = joined(server);
			wear(context, "Wear");
			context.waitTicks(60);
			if (joined(server) != first) {
				throw new AssertionError("FAILED: rejoined although it's off");
			}
			context.clickScreenButton("Rejoin server: OFF");
			context.waitTicks(2);
			context.takeScreenshot("skins-on-server");
			// The first click only warns.
			int count = requests;
			wear(context, "Wear & rejoin");
			context.waitTicks(40);
			context.takeScreenshot("skins-rejoin-warning");
			if (requests != count || joined(server) != first) {
				throw new AssertionError("FAILED: one click was enough to rejoin");
			}
			wear(context, "Yes, rejoin now");
			context.waitFor(mc -> mc.level == null || mc.player == null || mc.player.tickCount < 20, 200);
			context.waitFor(mc -> mc.level != null && mc.player != null && mc.gui.screen() == null, 400);
			context.waitTicks(20);
			int second = joined(server);
			System.out.println("[SkinChangerTest] server's player " + first + ", after rejoining " + second);
			if (second == first || second == 0) {
				throw new AssertionError("FAILED: did not join the server again");
			}
			context.takeScreenshot("skins-rejoined");
		}
		System.out.println("[SkinChangerTest] PASS: rejoins the server");
	}

	private static void wear(ClientGameTestContext context, String button) {
		if (!context.computeOnClient(mc -> mc.gui.screen() instanceof SkinsScreen)) {
			context.setScreen(() -> new SkinsScreen(null));
			context.waitTicks(2);
			pick(context, 0);
		}
		context.clickScreenButton(button);
	}

	/** The server's object for the only player (a new one per join), 0 if nobody is on. */
	private static int joined(TestDedicatedServerContext server) {
		return server.computeOnServer(s -> s.getPlayerList().getPlayers().isEmpty() ? 0
				: System.identityHashCode(s.getPlayerList().getPlayers().get(0).connection));
	}
}
