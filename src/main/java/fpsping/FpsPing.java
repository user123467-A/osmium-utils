package fpsping;

import osmiumutils.common.Hud;
import osmiumutils.common.KeyCategory;

import platform.Platform;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.resources.Identifier;

/** FPS & Ping: your frame rate and your ping to the server, in a box you can move. */
public class FpsPing {
	private static final int PAD = 2;
	private static final int GAP = 8;

	public void onInitializeClient() {
		KeyMapping toggle = Platform.key(new KeyMapping("key.fpsping.toggle", InputConstants.Type.KEYBOARD,
				InputConstants.UNKNOWN.getValue(), KeyCategory.get(), 1));
		Platform.onTick(mc -> {
			while (toggle.consumeClick()) {
				setEnabled(!enabled());
			}
		});
		Hud.add("FPS & Ping", FpsPing::enabled, () -> Settings.get().hud, FpsPing::spot, FpsPing::preview, () -> Settings.get().save());
		Platform.hud(Identifier.fromNamespaceAndPath("osmiumutils", "fpsping"), (g, delta) -> {
			Minecraft mc = Minecraft.getInstance();
			// F3 shows the same numbers in the same corner.
			if (!enabled() || mc.player == null || mc.gui.hud.isHidden() || mc.debugEntries.isOverlayVisible()
					|| Hud.editing()) {
				return;
			}
			Hud.draw(g, Settings.get().hud, FpsPing::spot, content(texts(mc)));
		});
	}

	public static boolean enabled() {
		return Settings.get().enabled;
	}

	public static void setEnabled(boolean on) {
		Settings.get().enabled = on;
		Settings.get().save();
	}

	/** Default spot: top-left corner. */
	static int[] spot(int sw, int sh, int w, int h) {
		return new int[] {2, 2};
	}

	/** "120 FPS" and "35 ms", whichever are on. */
	public static List<String> texts(Minecraft mc) {
		Settings s = Settings.get();
		List<String> out = new ArrayList<>();
		if (s.fps) {
			out.add(mc.getFps() + " FPS");
		}
		if (s.ping) {
			int ping = ping(mc);
			out.add((ping < 0 ? "-" : ping) + " ms");
		}
		return out;
	}

	/** Your ping as the server reports it in the tab list, or -1 if it doesn't. */
	public static int ping(Minecraft mc) {
		if (mc.player == null || mc.getConnection() == null) {
			return -1;
		}
		PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
		return info == null ? -1 : info.getLatency();
	}

	static Hud.Content preview() {
		List<String> now = texts(Minecraft.getInstance());
		return content(now.isEmpty() ? List.of("120 FPS", "35 ms") : now);
	}

	static Hud.Content content(List<String> texts) {
		Settings s = Settings.get();
		Font font = Minecraft.getInstance().font;
		boolean row = s.layout == Settings.Layout.ROW;
		int sum = 0;
		int widest = 0;
		for (String t : texts) {
			sum += font.width(t) + GAP;
			widest = Math.max(widest, font.width(t));
		}
		int width = texts.isEmpty() ? 0 : (row ? sum - GAP : widest) + PAD * 2;
		int height = (row ? 9 : texts.size() * 10 - 1) + PAD * 2 - 1;
		return new Hud.Content() {
			@Override
			public int width() {
				return width;
			}

			@Override
			public int height() {
				return height;
			}

			@Override
			public void draw(GuiGraphicsExtractor g) {
				if (s.background) {
					g.fill(0, 0, width, height, 0x90000000);
				}
				int x = PAD;
				int y = PAD;
				for (String t : texts) {
					g.text(font, t, x, y, t.endsWith("FPS") ? s.fpsColor : s.pingColor, true);
					if (row) {
						x += font.width(t) + GAP;
					} else {
						y += 10;
					}
				}
			}
		};
	}
}
