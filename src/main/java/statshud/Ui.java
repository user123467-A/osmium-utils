package statshud;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

/** Shared look for the Pack Mixer, Create and Tweaks screens: colours, buttons, tabs and picture drawing. */
public final class Ui {
	public static final int WHITE = 0xFFFFFFFF;
	public static final int GRAY = 0xFFAAAAAA;
	public static final int DARK_GRAY = 0xFF707070;
	public static final int GOLD = 0xFFFFAA00;
	public static final int GREEN = 0xFF55FF55;
	public static final int RED = 0xFFFF5555;
	public static final int SIDEBAR = 0xE0101010;
	public static final int PANEL = 0xD0101010;
	public static final int BUTTON = 0xFF3A3A3A;
	public static final int BUTTON_HOVER = 0xFF5A5A5A;
	public static final int BUTTON_ACTIVE = 0xFF2E6B2E;
	public static final int BORDER = 0xFF707070;
	public static final int CELL_BG = 0xFF202020;

	private Ui() {
	}

	public static Font font() {
		return Minecraft.getInstance().font;
	}

	/** Something drawn and clicked by a screen itself. */
	public abstract static class Control {
		public int x;
		public int y;
		public int w;
		public int h;

		public Control(int x, int y, int w, int h) {
			this.x = x;
			this.y = y;
			this.w = w;
			this.h = h;
		}

		public boolean contains(double mx, double my) {
			return w > 0 && mx >= x && mx < x + w && my >= y && my < y + h;
		}

		public abstract void draw(GuiGraphicsExtractor g, boolean hovered);

		public void click(double mx, double my, int button) {
		}
	}

	public static final class Btn extends Control {
		final Supplier<String> text;
		final BooleanSupplier active;
		final Runnable action;

		public Btn(int x, int y, int w, int h, Supplier<String> text, BooleanSupplier active, Runnable action) {
			super(x, y, w, h);
			this.text = text;
			this.active = active;
			this.action = action;
		}

		public Btn(int x, int y, int w, int h, String text, Runnable action) {
			this(x, y, w, h, () -> text, () -> false, action);
		}

		@Override
		public void draw(GuiGraphicsExtractor g, boolean hovered) {
			box(g, x, y, w, h, active.getAsBoolean() ? BUTTON_ACTIVE : hovered ? BUTTON_HOVER : BUTTON);
			String t = fit(text.get(), w - 4);
			g.text(font(), t, x + (w - font().width(t)) / 2, y + (h - 8) / 2, WHITE, true);
		}

		@Override
		public void click(double mx, double my, int button) {
			action.run();
		}
	}

	public static final class Label extends Control {
		final Supplier<String> text;
		final int color;

		public Label(int x, int y, Supplier<String> text, int color) {
			super(x, y, 0, 0);
			this.text = text;
			this.color = color;
		}

		public Label(int x, int y, String text, int color) {
			this(x, y, () -> text, color);
		}

		@Override
		public void draw(GuiGraphicsExtractor g, boolean hovered) {
			g.text(font(), text.get(), x, y, color, true);
		}
	}

	// ------------------------------------------------------------------ tabs shared by the three screens

	public enum Tab {
		PVP("PVP"), ALL("ALL"), TWEAKS("TWEAKS"), CREATE("CREATE");

		public final String title;

		Tab(String title) {
			this.title = title;
		}
	}

	/** The tab you were on last, so the key opens where you left off. */
	public static Tab lastTab = Tab.PVP;

	public static Screen open(Tab tab) {
		lastTab = tab;
		return switch (tab) {
			case PVP, ALL -> new PackMixerScreen(tab);
			case TWEAKS -> new TweaksScreen();
			case CREATE -> new TextureEditorScreen();
		};
	}

	/** Small tab buttons starting at x; returns the x after the last one. */
	public static int tabs(java.util.List<? super Btn> out, int x, int y, Tab current) {
		for (Tab tab : Tab.values()) {
			int w = font().width(tab.title) + 8;
			out.add(new Btn(x, y, w, 12, () -> tab.title, () -> tab == current, () -> {
				if (tab != current) {
					Minecraft.getInstance().gui.setScreen(open(tab));
				}
			}));
			x += w + 2;
		}
		return x;
	}

	// ------------------------------------------------------------------ drawing

	public static void box(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		g.fill(x, y, x + w, y + h, BORDER);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, color);
	}

	public static String fit(String text, int maxWidth) {
		Font font = font();
		if (font.width(text) <= maxWidth) {
			return text;
		}
		return font.plainSubstrByWidth(text, Math.max(0, maxWidth - font.width("..."))) + "...";
	}

	/** A light checkerboard so see-through pixels look see-through. */
	public static void checker(GuiGraphicsExtractor g, int x, int y, int w, int h, int cell) {
		g.fill(x, y, x + w, y + h, 0xFF2A2A2A);
		for (int cy = 0; cy * cell < h; cy++) {
			for (int cx = 0; cx * cell < w; cx++) {
				if ((cx + cy) % 2 == 0) {
					g.fill(x + cx * cell, y + cy * cell, Math.min(x + w, x + (cx + 1) * cell), Math.min(y + h, y + (cy + 1) * cell),
							0xFF333333);
				}
			}
		}
	}

	/**
	 * Draws the first frame of a picture centred in a size x size box, pixel by pixel,
	 * at a whole-number scale so it looks like it does in the game.
	 */
	public static void picture(GuiGraphicsExtractor g, PackMixer.Img img, int frameH, int x, int y, int size) {
		if (img == null) {
			return; // still loading, or missing
		}
		int fh = frameH <= 0 ? img.h : frameH;
		int max = Math.max(img.w, fh);
		// Whole-number sizes only, so pixel art stays sharp: grow by 2x, 3x... or shrink by skipping pixels.
		int grow = max <= size ? Math.max(1, size / max) : 1;
		int step = max <= size ? 1 : (max + size - 1) / size;
		int drawW = img.w / step * grow;
		int drawH = fh / step * grow;
		int ox = x + (size - drawW) / 2;
		int oy = y + (size - drawH) / 2;
		for (int py = 0; py * step < fh; py++) {
			for (int px = 0; px * step < img.w; px++) {
				int c = img.get(px * step, py * step);
				if ((c >>> 24) != 0) {
					g.fill(ox + px * grow, oy + py * grow, ox + (px + 1) * grow, oy + (py + 1) * grow, c);
				}
			}
		}
	}
}
