package statshud;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.imageio.ImageIO;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;

/**
 * Hearts in another color: the heart texture of the resource packs in use, recolored and drawn pixel by pixel. Poison,
 * wither and frozen hearts keep their own look, since their color tells you something.
 */
public final class Hearts {
	/** A heart's pixels: {@code argb[y * size + x]}. */
	private record Icon(int size, int[] argb) {
	}

	/** Bigger textures are averaged down to this many pixels a side. */
	private static final int MOST = 18;
	private static final long CHECK_PACKS_MS = 500;

	private static final Map<String, Icon> CACHE = new HashMap<>();
	private static List<PackResources> packs = List.of();
	private static long packsChecked;

	private Hearts() {
	}

	/** Draws one of your hearts in its picked color. False if the game should draw it: no color picked, or another kind of heart. */
	public static boolean draw(GuiGraphicsExtractor g, String type, int x, int y, boolean hardcore, boolean blinking, boolean half) {
		Tweaks.Settings s = Tweaks.view();
		boolean absorption = type.equals("ABSORBING");
		int color = absorption ? s.absorptionColor : type.equals("NORMAL") ? s.heartColor : Tweaks.REAL_COLOR;
		if (color == Tweaks.REAL_COLOR) {
			return false;
		}
		String name = (absorption ? "absorbing_" : "") + (hardcore ? "hardcore_" : "") + (half ? "half" : "full");
		return draw(g, name + (blinking ? "_blinking" : ""), absorption ? "absorbing_full" : "full", color, x, y, 9);
	}

	/** Ten hearts in a row as they look with these settings, {@code size} pixels each: health, then two of absorption. */
	static void preview(GuiGraphicsExtractor g, int x, int y, int size) {
		Tweaks.Settings s = Tweaks.get();
		String kind = s.hardcoreHearts ? "hardcore_" : "";
		for (int i = 0; i < 10; i++) {
			int hx = x + i * size * 8 / 9;
			draw(g, s.hardcoreHearts ? "container_hardcore" : "container", null, Tweaks.REAL_COLOR, hx, y, size);
			if (i < 8) {
				draw(g, kind + (i == 7 ? "half" : "full"), "full", s.heartColor, hx, y, size);
			} else {
				draw(g, "absorbing_" + kind + "full", "absorbing_full", s.absorptionColor, hx, y, size);
			}
		}
	}

	/** Draws a heart texture, recolored so that {@code base} (the plain heart of its kind) gets this color. */
	private static boolean draw(GuiGraphicsExtractor g, String name, String base, int color, int x, int y, int size) {
		checkPacks();
		if (CACHE.size() > 200) {
			CACHE.clear(); // dragging through the color square makes a new one per color
		}
		Icon icon = CACHE.computeIfAbsent(name + color, key -> {
			Icon real = read(name);
			return color == Tweaks.REAL_COLOR || real.size() == 0 ? real : recolor(real, read(base), color);
		});
		int n = icon.size();
		if (n == 0) {
			return false;
		}
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(size / (float) n, size / (float) n);
		for (int row = 0; row < n; row++) {
			for (int from = 0, to; from < n; from = to) {
				int argb = icon.argb()[row * n + from];
				to = from + 1;
				while (to < n && icon.argb()[row * n + to] == argb) {
					to++;
				}
				if (argb >>> 24 != 0) {
					g.fill(from, row, to, row + 1, argb);
				}
			}
		}
		g.pose().popMatrix();
		return true;
	}

	/** Reloading the resource packs opens them again, which gives new objects. */
	private static void checkPacks() {
		long now = System.currentTimeMillis();
		if (now - packsChecked >= CHECK_PACKS_MS) {
			packsChecked = now;
			List<PackResources> open = Minecraft.getInstance().getResourceManager().listPacks().toList();
			if (!open.equals(packs)) {
				packs = open;
				CACHE.clear();
			}
		}
	}

	/**
	 * Keeps each pixel's brightness and whiteness compared to the plain heart: its shading stays darker, its shine and
	 * the blinking hearts stay paler.
	 */
	private static Icon recolor(Icon icon, Icon base, int color) {
		float brightness = 0;
		float whiteness = 0;
		int count = 0;
		for (int p : base.argb()) {
			if (p >>> 24 > 128 && brightness(p) > 0.3f) {
				brightness += brightness(p);
				whiteness += whiteness(p);
				count++;
			}
		}
		brightness = count == 0 ? 1 : brightness / count;
		whiteness = count == 0 ? 0 : whiteness / count;
		int[] out = new int[icon.argb().length];
		for (int i = 0; i < out.length; i++) {
			int p = icon.argb()[i];
			float light = Math.min(1, brightness(p) / brightness);
			float white = whiteness > 0.95f ? 0 : Math.max(0, (whiteness(p) - whiteness) / (1 - whiteness));
			int argb = p & 0xFF000000;
			for (int shift = 0; shift <= 16; shift += 8) {
				float c = (color >> shift & 255) / 255f;
				argb |= Math.round((c + (1 - c) * white) * light * 255) << shift;
			}
			out[i] = argb;
		}
		return new Icon(icon.size(), out);
	}

	private static float brightness(int p) {
		return Math.max(p >> 16 & 255, Math.max(p >> 8 & 255, p & 255)) / 255f;
	}

	private static float whiteness(int p) {
		int max = Math.max(p >> 16 & 255, Math.max(p >> 8 & 255, p & 255));
		return max == 0 ? 0 : Math.min(p >> 16 & 255, Math.min(p >> 8 & 255, p & 255)) / (float) max;
	}

	/** The top square of a heart texture (animated ones have more below). Size 0 if it can't be read. */
	private static Icon read(String name) {
		Optional<Resource> found = Minecraft.getInstance().getResourceManager()
				.getResource(Identifier.withDefaultNamespace("textures/gui/sprites/hud/heart/" + name + ".png"));
		BufferedImage image = null;
		if (found.isPresent()) {
			try (InputStream in = found.get().open()) {
				image = ImageIO.read(in);
			} catch (IOException e) {
				System.err.println("[hearts] could not read the " + name + " texture: " + e);
			}
		}
		if (image == null) {
			return new Icon(0, new int[0]);
		}
		int size = Math.min(image.getWidth(), image.getHeight());
		int n = Math.min(MOST, size);
		int[] argb = new int[n * n];
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				argb[y * n + x] = average(image, x * size / n, y * size / n, (x + 1) * size / n, (y + 1) * size / n);
			}
		}
		return new Icon(n, argb);
	}

	private static int average(BufferedImage image, int x0, int y0, int x1, int y1) {
		long a = 0;
		long r = 0;
		long g = 0;
		long b = 0;
		for (int y = y0; y < y1; y++) {
			for (int x = x0; x < x1; x++) {
				int p = image.getRGB(x, y);
				int alpha = p >>> 24;
				a += alpha;
				r += (long) alpha * (p >> 16 & 255);
				g += (long) alpha * (p >> 8 & 255);
				b += (long) alpha * (p & 255);
			}
		}
		return a == 0 ? 0 : (int) (a / ((long) (x1 - x0) * (y1 - y0)) << 24 | r / a << 16 | g / a << 8 | b / a);
	}
}
