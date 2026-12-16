package statshud;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

/**
 * Shared look of the Packs & Tweaks window: osmium's blue-grey with an ice blue accent, flat panels with cut
 * corners floating over the game, and text tabs in the middle of the top bar.
 */
public final class Ui {
	public static final int WHITE = 0xFFEFF4F8;
	public static final int GRAY = 0xFFA7B4C2;
	public static final int DARK_GRAY = 0xFF74838F;
	/** Headings, the open tab, and anything picked. */
	public static final int ACCENT = 0xFF7CC7F2;
	public static final int OK = 0xFF7FE3C4;
	public static final int WARN = 0xFFFFC36B;
	public static final int RED = 0xFFFF7A7A;
	/** Dims the game behind the panels. */
	public static final int BACK = 0xC80A0E14;
	public static final int PANEL = 0xF0161D27;
	public static final int BUTTON = 0xFF263242;
	public static final int BUTTON_HOVER = 0xFF35465B;
	public static final int BUTTON_ACTIVE = 0xFF2C6A96;
	public static final int BORDER = 0xFF43566B;
	public static final int CELL_BG = 0xFF1E2835;
	/** Height of the bar with the tabs, and of the strip of buttons at the bottom. */
	public static final int HEADER = 20;
	public static final int FOOTER = 22;
	/** Space around the panels. */
	public static final int GAP = 5;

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
			g.text(font(), t, x + (w - font().width(t)) / 2, y + (h - 8) / 2, WHITE, false);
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
			g.text(font(), text.get(), x, y, color, false);
		}
	}

	// ------------------------------------------------------------------ tabs shared by the three screens

	public enum Tab {
		PVP("Gear"), ALL("Textures"), TWEAKS("Tweaks"), CREATE("Draw");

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

	/** The tabs, side by side in the middle of the top bar. */
	public static void tabs(java.util.List<? super Control> out, int screenW, Tab current) {
		int total = 0;
		for (Tab tab : Tab.values()) {
			total += font().width(tab.title) + 18;
		}
		int x = (screenW - total) / 2;
		for (Tab tab : Tab.values()) {
			int w = font().width(tab.title) + 18;
			out.add(new TabBtn(x, w, tab, tab == current));
			x += w;
		}
	}

	private static final class TabBtn extends Control {
		final Tab tab;
		final boolean on;

		TabBtn(int x, int w, Tab tab, boolean on) {
			super(x, 0, w, HEADER);
			this.tab = tab;
			this.on = on;
		}

		@Override
		public void draw(GuiGraphicsExtractor g, boolean hovered) {
			g.text(font(), tab.title, x + 9, 6, on ? WHITE : hovered ? ACCENT : GRAY, false);
			if (on) {
				g.fill(x + 5, HEADER - 2, x + w - 5, HEADER, ACCENT);
			}
		}

		@Override
		public void click(double mx, double my, int button) {
			if (!on) {
				Minecraft.getInstance().gui.setScreen(open(tab));
			}
		}
	}

	// ------------------------------------------------------------------ drawing

	/** A flat box with its corner pixels cut off. */
	public static void box(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		cut(g, x, y, w, h, 1, color);
	}

	/** The background of a part of the window. */
	public static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		cut(g, x, y, w, h, 2, PANEL);
	}

	private static void cut(GuiGraphicsExtractor g, int x, int y, int w, int h, int corner, int color) {
		for (int i = 0; i < corner; i++) {
			g.fill(x + corner - i, y + i, x + w - corner + i, y + i + 1, color);
			g.fill(x + corner - i, y + h - 1 - i, x + w - corner + i, y + h - i, color);
		}
		g.fill(x, y + corner, x + w, y + h - corner, color);
	}

	/** Small heading with an accent mark in front; the text starts 6 to the right of x. */
	public static void heading(GuiGraphicsExtractor g, String text, int x, int y) {
		g.fill(x, y, x + 2, y + 8, ACCENT);
		g.text(font(), text, x + 6, y, ACCENT, false);
	}

	/** A line of text in a box next to the mouse. */
	public static void tip(GuiGraphicsExtractor g, String text, int mouseX, int mouseY, int screenW) {
		int w = font().width(text);
		int x = Math.max(6, Math.min(mouseX + 8, screenW - w - 6));
		int y = mouseY < 30 ? mouseY + 12 : mouseY - 14;
		//? if <1.21.6 {
		/*var pose = g.pose();
		pose.pushPose();
		pose.translate(0, 0, 400); // in front of items
		*///?}
		box(g, x - 5, y - 4, w + 10, 16, BORDER);
		box(g, x - 4, y - 3, w + 8, 14, 0xFF0E141C);
		g.text(font(), text, x, y, WHITE, false);
		//? if <1.21.6 {
		/*pose.popPose();
		*///?}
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
		g.fill(x, y, x + w, y + h, 0xFF1A222D);
		for (int cy = 0; cy * cell < h; cy++) {
			for (int cx = 0; cx * cell < w; cx++) {
				if ((cx + cy) % 2 == 0) {
					g.fill(x + cx * cell, y + cy * cell, Math.min(x + w, x + (cx + 1) * cell), Math.min(y + h, y + (cy + 1) * cell),
							0xFF263140);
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
