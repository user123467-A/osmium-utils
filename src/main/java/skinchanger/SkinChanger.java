package skinchanger;

import osmiumutils.common.KeyCategory;
import platform.Platform;
import skinchanger.mixin.MinecraftProfileAccessor;
import skinchanger.mixin.PlayerInfoAccessor;
import statshud.mixin.ScreenInvoker;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
//? if >=26.3 {
import com.mojang.authlib.services.ProfileResult;
//?} else {
/*import com.mojang.authlib.yggdrasil.ProfileResult;
*///?}
import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;

/**
 * Changes your account's skin without restarting the game. You see it right away; others see it when you join a
 * server, so on one you leave and join again (if that's on).
 */
public class SkinChanger {
	/** Gives the skin server a moment before the Minecraft server asks it for your skin. */
	private static final long BEFORE_REJOIN_MS = 1000;

	private static final int BUTTON_W = 50;
	private static final int BUTTON_H = 20;

	private static Screen pending;
	private static boolean rejoinNow;
	private static boolean busy;
	private static String status = "";
	/** Tests send to this local address with a made-up token instead. */
	private static String testUrl;

	public void onInitializeClient() {
		KeyMapping open = Platform.key(new KeyMapping("key.skinchanger.open", InputConstants.Type.KEYBOARD,
				InputConstants.UNKNOWN.getValue(), KeyCategory.get(), 1));
		Platform.command("skinchanger", () -> pending = new SkinsScreen(null));
		Platform.onTick(mc -> {
			while (open.consumeClick()) {
				mc.gui.setScreen(new SkinsScreen(null));
			}
			if (pending != null) {
				// After the chat screen that ran the command has closed.
				mc.gui.setScreen(pending);
				pending = null;
			}
			if (rejoinNow) {
				rejoinNow = false;
				rejoin(mc);
			}
		});
		Platform.onScreenInit(screen -> {
			// The Escape menu has no buttons when it's opened with F3 + Escape.
			if (screen instanceof TitleScreen || screen instanceof JoinMultiplayerScreen || screen instanceof PauseScreen && !screen.children().isEmpty()) {
				addButton(screen);
			}
		});
	}

	/** Top right, moved left past buttons other mods already put there. */
	private static void addButton(Screen screen) {
		int x = screen.width - BUTTON_W - 4;
		int y = screen instanceof JoinMultiplayerScreen ? 6 : 4;
		for (boolean moved = true; moved;) {
			moved = false;
			for (GuiEventListener child : screen.children()) {
				if (child instanceof AbstractWidget other && other.getX() < x + BUTTON_W && other.getX() + other.getWidth() > x
						&& other.getY() < y + BUTTON_H && other.getY() + other.getHeight() > y) {
					x = other.getX() - BUTTON_W - 4;
					moved = true;
				}
			}
		}
		((ScreenInvoker) screen).statshud$addRenderableWidget(Button.builder(Component.literal("Skins"),
				b -> Minecraft.getInstance().gui.setScreen(new SkinsScreen(screen)))
				.bounds(Math.max(4, x), y, BUTTON_W, BUTTON_H).tooltip(Tooltip.create(Component.literal("Change your skin (Osmium Utils)"))).build());
	}

	public static boolean busy() {
		return busy;
	}

	/** What happened last, for the screen. */
	public static String status() {
		return status;
	}

	static void say(String text) {
		status = text;
	}

	public static void useTestServer(int port) {
		testUrl = port == 0 ? null : "http://localhost:" + port + "/";
	}

	/** Puts this skin on your account, then rejoins the server you're on if that's wanted. */
	public static void wear(Library.Skin skin) {
		if (busy) {
			return;
		}
		busy = true;
		status = "Sending " + skin.name() + "...";
		Minecraft mc = Minecraft.getInstance();
		String token = mc.getUser().getAccessToken();
		Thread thread = new Thread(() -> {
			try {
				byte[] png = Files.readAllBytes(skin.file());
				Upload.Result now = testUrl != null ? Upload.send(testUrl, png, skin.slim(), "test") : Upload.send(png, skin.slim(), token);
				mc.execute(() -> {
					show(mc, now);
					status = "You're wearing " + skin.name() + (willRejoin(mc) ? ", rejoining..." : "");
				});
				Thread.sleep(BEFORE_REJOIN_MS);
				mc.execute(() -> {
					busy = false;
					rejoinNow = willRejoin(mc);
				});
			} catch (IOException e) {
				mc.execute(() -> {
					busy = false;
					status = "§c" + e.getMessage();
				});
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}, "Skin Changer upload");
		thread.setDaemon(true);
		thread.start();
	}

	/** Makes your own game use the new skin: on you right now, and in worlds you open later. */
	private static void show(Minecraft mc, Upload.Result now) {
		JsonObject textures = new JsonObject();
		JsonObject skin = new JsonObject();
		skin.addProperty("url", now.skin());
		if (now.slim()) {
			JsonObject metadata = new JsonObject();
			metadata.addProperty("model", "slim");
			skin.add("metadata", metadata);
		}
		textures.add("SKIN", skin);
		if (now.cape() != null) {
			JsonObject cape = new JsonObject();
			cape.addProperty("url", now.cape());
			textures.add("CAPE", cape);
		}
		UUID id = mc.getUser().getProfileId();
		JsonObject all = new JsonObject();
		all.addProperty("timestamp", System.currentTimeMillis());
		all.addProperty("profileId", id.toString().replace("-", ""));
		all.addProperty("profileName", mc.getUser().getName());
		all.add("textures", textures);
		Property property = new Property("textures", Base64.getEncoder().encodeToString(all.toString().getBytes(StandardCharsets.UTF_8)));
		//? if >=1.21.9 {
		GameProfile profile = new GameProfile(id, mc.getUser().getName(),
				new com.mojang.authlib.properties.PropertyMap(com.google.common.collect.ImmutableMultimap.of("textures", property)));
		//?} else {
		/*GameProfile profile = new GameProfile(id, mc.getUser().getName());
		profile.getProperties().put("textures", property);
		*///?}
		((MinecraftProfileAccessor) mc).skinchanger$setProfileFuture(CompletableFuture.completedFuture(new ProfileResult(profile)));
		PlayerInfo me = mc.player == null || mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
		if (me != null) {
			//? if >=1.21.9 {
			((PlayerInfoAccessor) me).skinchanger$setSkinLookup(mc.getSkinManager().createLookup(profile, false));
			//?} else {
			/*((PlayerInfoAccessor) me).skinchanger$setSkinLookup(mc.getSkinManager().lookupInsecure(profile));
			*///?}
		}
	}

	/** Realms can't be joined by address, and in your own world nobody else has to reload your skin. */
	static boolean willRejoin(Minecraft mc) {
		ServerData server = mc.getCurrentServer();
		return Settings.get().rejoin && mc.level != null && !mc.isLocalServer() && server != null && !server.isRealm();
	}

	private static void rejoin(Minecraft mc) {
		ServerData server = mc.getCurrentServer();
		if (mc.level == null || server == null) {
			return; // left in the meantime
		}
		//? if >=1.21.9 {
		mc.disconnectFromWorld(Component.literal("Changing skin"));
		//?} elif >=1.21.6 {
		/*net.minecraft.client.gui.screens.PauseScreen.disconnectFromWorld(mc, Component.literal("Changing skin"));
		*///?} else {
		/*mc.level.disconnect();
		mc.disconnect();
		*///?}
		ConnectScreen.startConnecting(new JoinMultiplayerScreen(new TitleScreen()), mc, ServerAddress.parseString(server.ip), server, false, null);
	}
}
