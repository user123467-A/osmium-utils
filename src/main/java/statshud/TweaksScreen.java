package statshud;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/**
 * Tweaks tab: one panel on the left with a strip of sections and the settings of the picked one. The
 * world stays visible (no blur) so you can watch held items, fire and the crosshair change while you drag.
 */
public class TweaksScreen extends Screen {
	private static final int WHITE = Ui.WHITE;
	private static final int GRAY = Ui.GRAY;
	private static final int DARK_GRAY = Ui.DARK_GRAY;
	private static final int TOP = Ui.HEADER + Ui.GAP;
	private static final int STRIP = 18;
	private static final int ROW = 18;
	private static final int CELL = 6;

	public enum Section {
		HELD("Hands"), SHIELD("Shield"), FIRE("Fire"), PARTICLES("Particles"), CROSSHAIR("Crosshair"), SWING("Swing");

		public final String title;

		Section(String title) {
			this.title = title;
		}
	}

	/** Which settings the held item sliders change. */
	private enum Target {
		MAIN, OFF, ITEM
	}

	public static Section section = Section.HELD;
	private static Target target = Target.MAIN;

	private abstract static class Control {
		final int x;
		final int y;
		final int w;
		final int h;

		Control(int x, int y, int w, int h) {
			this.x = x;
			this.y = y;
			this.w = w;
			this.h = h;
		}

		boolean contains(double mx, double my) {
			return w > 0 && mx >= x && mx < x + w && my >= y && my < y + h;
		}

		abstract void draw(GuiGraphicsExtractor g, TweaksScreen s, boolean hovered);

		void click(TweaksScreen s, double mx, double my, int button) {
		}
	}

	private static final class Btn extends Control {
		final Supplier<String> text;
		final BooleanSupplier active;
		final Runnable action;

		Btn(int x, int y, int w, int h, Supplier<String> text, BooleanSupplier active, Runnable action) {
			super(x, y, w, h);
			this.text = text;
			this.active = active;
			this.action = action;
		}

		@Override
		void draw(GuiGraphicsExtractor g, TweaksScreen s, boolean hovered) {
			Ui.box(g, x, y, w, h, active.getAsBoolean() ? Ui.BUTTON_ACTIVE : hovered ? Ui.BUTTON_HOVER : Ui.BUTTON);
			String t = s.fit(text.get(), w - 4);
			g.text(s.font, t, x + (w - s.font.width(t)) / 2, y + (h - 8) / 2, WHITE, false);
		}

		@Override
		void click(TweaksScreen s, double mx, double my, int button) {
			action.run();
		}
	}

	private static final class Label extends Control {
		final Supplier<String> text;
		final int color;

		Label(int x, int y, Supplier<String> text, int color) {
			super(x, y, 0, 0);
			this.text = text;
			this.color = color;
		}

		@Override
		void draw(GuiGraphicsExtractor g, TweaksScreen s, boolean hovered) {
			g.text(s.font, text.get(), x, y, color, false);
		}
	}

	/** A small slide switch, then its label. */
	private static final class Check extends Control {
		final String label;
		final BooleanSupplier on;
		final Runnable flip;

		Check(int x, int y, int w, String label, BooleanSupplier on, Runnable flip) {
			super(x, y, w, 12);
			this.label = label;
			this.on = on;
			this.flip = flip;
		}

		@Override
		void draw(GuiGraphicsExtractor g, TweaksScreen s, boolean hovered) {
			boolean is = on.getAsBoolean();
			Ui.box(g, x, y + 1, 18, 9, is ? Ui.BUTTON_ACTIVE : hovered ? Ui.BUTTON_HOVER : Ui.BUTTON);
			Ui.box(g, is ? x + 10 : x + 1, y + 2, 7, 7, is ? Ui.ACCENT : Ui.DARK_GRAY);
			g.text(s.font, s.fit(label, w - 24), x + 23, y + 2, is ? WHITE : GRAY, false);
		}

		@Override
		void click(TweaksScreen s, double mx, double my, int button) {
			flip.run();
			Tweaks.save();
		}
	}

	/** A field you drag across to fill: label on the left, value on the right, both inside it. */
	private static class Slider extends Control {
		final String label;
		final double min;
		final double max;
		final double step;
		final DoubleSupplier get;
		final DoubleConsumer set;
		final DoubleFunction<String> format;

		Slider(int x, int y, int w, String label, double min, double max, double step, DoubleSupplier get,
				DoubleConsumer set, DoubleFunction<String> format) {
			this(x, y, w, 15, label, min, max, step, get, set, format);
		}

		Slider(int x, int y, int w, int h, String label, double min, double max, double step, DoubleSupplier get,
				DoubleConsumer set, DoubleFunction<String> format) {
			super(x, y, w, h);
			this.label = label;
			this.min = min;
			this.max = max;
			this.step = step;
			this.get = get;
			this.set = set;
			this.format = format;
		}

		@Override
		void draw(GuiGraphicsExtractor g, TweaksScreen s, boolean hovered) {
			Ui.box(g, x, y, w, h, hovered || s.dragging == this ? Ui.BUTTON_HOVER : Ui.BUTTON);
			double t = (get.getAsDouble() - min) / (max - min);
			int kx = x + 1 + (int) Math.round(Math.clamp(t, 0, 1) * (w - 4));
			g.fill(x + 1, y + 1, kx, y + h - 1, Ui.BUTTON_ACTIVE);
			g.fill(kx, y + 1, kx + 2, y + h - 1, Ui.ACCENT);
			int ty = y + (h - 8) / 2;
			g.text(s.font, label, x + 5, ty, WHITE, false);
			String value = format.apply(get.getAsDouble());
			g.text(s.font, value, x + w - 4 - s.font.width(value), ty, WHITE, false);
		}

		@Override
		void click(TweaksScreen s, double mx, double my, int button) {
			s.dragging = this;
			drag(mx);
		}

		void drag(double mx) {
			double t = Math.clamp((mx - x) / (w - 1), 0, 1);
			double v = min + t * (max - min);
			v = Math.round(v / step) * step;
			set.accept(Math.clamp(v, min, max));
		}
	}

	/** A small preview of a crosshair shape you can pick. */
	private static final class ShapeBtn extends Control {
		final Tweaks.Crosshair shape;

		ShapeBtn(int x, int y, Tweaks.Crosshair shape) {
			super(x, y, 28, 28);
			this.shape = shape;
		}

		@Override
		void draw(GuiGraphicsExtractor g, TweaksScreen s, boolean hovered) {
			boolean on = Tweaks.crosshair() == shape;
			Ui.box(g, x, y, w, h, on ? Ui.BUTTON_ACTIVE : hovered ? Ui.BUTTON_HOVER : Ui.CELL_BG);
			int cx = x + w / 2;
			int cy = y + h / 2;
			if (shape == Tweaks.Crosshair.VANILLA) {
				g.fill(cx - 4, cy, cx + 5, cy + 1, WHITE);
				g.fill(cx, cy - 4, cx + 1, cy + 5, WHITE);
			} else if (shape == Tweaks.Crosshair.HIDDEN) {
				g.text(s.font, "off", cx - s.font.width("off") / 2, cy - 4, DARK_GRAY, false);
			} else {
				boolean[] p = Tweaks.pixels(shape);
				int ox = cx - Tweaks.GRID / 2;
				int oy = cy - Tweaks.GRID / 2;
				boolean any = false;
				for (int i = 0; i < p.length; i++) {
					if (p[i]) {
						any = true;
						g.fill(ox + i % Tweaks.GRID, oy + i / Tweaks.GRID, ox + i % Tweaks.GRID + 1,
								oy + i / Tweaks.GRID + 1, WHITE);
					}
				}
				if (!any) {
					g.text(s.font, "...", cx - s.font.width("...") / 2, cy - 4, GRAY, false); // nothing drawn yet
				}
			}
			if (hovered) {
				s.tip = shape.label;
			}
		}

		@Override
		void click(TweaksScreen s, double mx, double my, int button) {
			Tweaks.Crosshair old = Tweaks.crosshair();
			if (shape == Tweaks.Crosshair.CUSTOM && Tweaks.get().customCrosshair.indexOf('1') < 0) {
				// Start your own from the shape you had, so there is something to edit.
				Tweaks.setCustom(Tweaks.pixels(old == Tweaks.Crosshair.VANILLA || old == Tweaks.Crosshair.HIDDEN
						? Tweaks.Crosshair.PLUS : old));
			}
			Tweaks.get().crosshair = shape.name();
			Tweaks.save();
			s.rebuildWidgets();
		}
	}

	/** Paint your own crosshair: left click paints, right click erases, drag to keep going. */
	private static final class Grid extends Control {
		Grid(int x, int y) {
			super(x, y, Tweaks.GRID * CELL, Tweaks.GRID * CELL);
		}

		@Override
		void draw(GuiGraphicsExtractor g, TweaksScreen s, boolean hovered) {
			g.fill(x - 1, y - 1, x + w + 1, y + h + 1, Ui.BORDER);
			g.fill(x, y, x + w, y + h, 0xFF10161E);
			boolean[] p = Tweaks.pixels(Tweaks.Crosshair.CUSTOM);
			int color = 0xFF000000 | Tweaks.get().crosshairColor;
			for (int i = 0; i < p.length; i++) {
				int cx = x + (i % Tweaks.GRID) * CELL;
				int cy = y + (i / Tweaks.GRID) * CELL;
				if (p[i]) {
					g.fill(cx, cy, cx + CELL, cy + CELL, color);
				} else if ((i % Tweaks.GRID + i / Tweaks.GRID) % 2 == 0) {
					g.fill(cx, cy, cx + CELL, cy + CELL, 0xFF18202B);
				}
			}
			int mid = x + (Tweaks.GRID / 2) * CELL;
			g.outline(mid, y + (Tweaks.GRID / 2) * CELL, CELL, CELL, 0x807CC7F2);
		}

		@Override
		void click(TweaksScreen s, double mx, double my, int button) {
			s.painting = button == 1 ? 0 : 1;
			paint(mx, my, s.painting == 1);
		}

		void paint(double mx, double my, boolean on) {
			int cx = (int) ((mx - x) / CELL);
			int cy = (int) ((my - y) / CELL);
			if (cx < 0 || cy < 0 || cx >= Tweaks.GRID || cy >= Tweaks.GRID) {
				return;
			}
			boolean[] p = Tweaks.pixels(Tweaks.Crosshair.CUSTOM);
			if (p[cy * Tweaks.GRID + cx] != on) {
				p[cy * Tweaks.GRID + cx] = on;
				Tweaks.setCustom(p);
			}
		}
	}

	private static final int[] COLORS = {0xFFFFFF, 0x000000, 0xFF5555, 0xFFAA00, 0xFFFF55, 0x55FF55, 0x55FFFF, 0x5555FF,
			0xFF55FF};

	private final List<Control> controls = new ArrayList<>();
	private final List<Ui.Control> tabButtons = new ArrayList<>();
	private Slider dragging;
	private Grid grid;
	/** Name of the shape under the mouse, drawn last. */
	private String tip;
	/** -1 = not painting, 0 = erasing, 1 = painting */
	private int painting = -1;

	public TweaksScreen() {
		super(Component.literal("Tweaks"));
	}

	/** Closing the window builds pack changes made in the other tabs. */
	@Override
	public void onClose() {
		if (PackMixer.unapplied()) {
			PackMixer.apply();
		}
		super.onClose();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** Width of the panel; the world next to it stays free. */
	private int panelW() {
		return Math.min(290, this.width - 110);
	}

	// ------------------------------------------------------------------ layout

	@Override
	protected void init() {
		Tweaks.claim();
		controls.clear();
		grid = null;
		tabButtons.clear();
		Ui.lastTab = Ui.Tab.TWEAKS;
		Ui.tabs(tabButtons, this.width, Ui.Tab.TWEAKS);

		// The sections, spread over the width of the panel.
		Section[] all = Section.values();
		int free = panelW() - 8;
		for (Section s : all) {
			free -= font.width(s.title);
		}
		int x = Ui.GAP + 4;
		for (int i = 0; i < all.length; i++) {
			int w = font.width(all[i].title) + free / all.length;
			controls.add(new SectionTab(x, TOP + 2, w, all[i]));
			x += w;
		}

		int left = Ui.GAP + 8;
		int w = panelW() - 16;
		int by = this.height - Ui.GAP - 19;
		int bw = (w - 8) / 3;
		controls.add(new Btn(left, by, bw, 14, () -> "Reset " + section.title, () -> false, () -> {
			resetSection();
			rebuildWidgets();
		}));
		controls.add(new Btn(left + bw + 4, by, bw, 14, () -> "Reset all", () -> false, () -> {
			Tweaks.resetAll();
			rebuildWidgets();
		}));
		controls.add(new Btn(left + 2 * (bw + 4), by, w - 2 * (bw + 4), 14, () -> "Close", () -> false, this::onClose));

		int top = TOP + STRIP + 6;
		switch (section) {
			case HELD -> layoutHeld(left, top, w);
			case SHIELD -> layoutShield(left, top, w);
			case FIRE -> layoutFire(left, top, w);
			case PARTICLES -> layoutParticles(left, top, w);
			case CROSSHAIR -> layoutCrosshair(left, top, w);
			case SWING -> layoutSwing(left, top, w);
		}
	}

	private final class SectionTab extends Control {
		final Section s;

		SectionTab(int x, int y, int w, Section s) {
			super(x, y, w, STRIP - 3);
			this.s = s;
		}

		@Override
		void draw(GuiGraphicsExtractor g, TweaksScreen screen, boolean hovered) {
			boolean on = section == s;
			if (on) {
				Ui.box(g, x, y, w, h, Ui.BUTTON_ACTIVE);
			}
			int tw = font.width(s.title);
			int tx = x + (w - tw) / 2;
			g.text(font, s.title, tx, y + 4, on || hovered ? WHITE : GRAY, false);
			if (changed(s)) {
				g.fill(tx + tw + 1, y + 3, tx + tw + 3, y + 5, Ui.ACCENT); // something in it isn't normal
			}
		}

		@Override
		void click(TweaksScreen screen, double mx, double my, int button) {
			section = s;
			rebuildWidgets();
		}
	}

	private void layoutHeld(int x, int y, int w) {
		controls.add(new Label(x, y, () -> "Size, place and turn of what you hold", GRAY));
		y += 13;
		ItemStack stack = heldStack();
		int bw = (w - 8) / 3;
		controls.add(new Btn(x, y, bw, 15, () -> "Main hand", () -> target == Target.MAIN, () -> {
			target = Target.MAIN;
			rebuildWidgets();
		}));
		controls.add(new Btn(x + bw + 4, y, bw, 15, () -> "Off hand", () -> target == Target.OFF, () -> {
			target = Target.OFF;
			rebuildWidgets();
		}));
		controls.add(new Btn(x + 2 * (bw + 4), y, w - 2 * (bw + 4), 15,
				() -> stack.isEmpty() ? "+ Item" : "+ " + stack.getHoverName().getString(), () -> target == Target.ITEM, () -> {
					if (stack.isEmpty()) {
						return;
					}
					Tweaks.Settings s = Tweaks.get();
					String id = Tweaks.itemId(stack);
					if (!s.items.containsKey(id)) {
						Tweaks.Held own = new Tweaks.Held();
						own.copyFrom(s.mainHand);
						s.items.put(id, own);
						Tweaks.save();
					}
					target = Target.ITEM;
					rebuildWidgets();
				}));
		y += 19;
		if (target == Target.ITEM && (stack.isEmpty() || !Tweaks.get().items.containsKey(Tweaks.itemId(stack)))) {
			target = Target.MAIN;
		}
		Tweaks.Held h = editing();
		String hint = switch (target) {
			case MAIN -> "Every item in your main hand";
			case OFF -> "Every item in your off hand";
			case ITEM -> "Only " + stack.getHoverName().getString() + ", in either hand";
		};
		controls.add(new Label(x, y, () -> hint, DARK_GRAY));
		y += 12;
		controls.add(new Slider(x, y, w, "Item size", 0.1, 2.5, 0.05, () -> h.size, v -> h.size = (float) v,
				TweaksScreen::pct));
		y += ROW;
		int half = (w - 8) / 2;
		controls.add(new Slider(x, y, half, "Left / right", -1, 1, 0.02, () -> h.x, v -> h.x = (float) v, TweaksScreen::num));
		controls.add(new Slider(x + half + 8, y, half, "Turn X", -180, 180, 5, () -> h.rotX, v -> h.rotX = (float) v,
				TweaksScreen::deg));
		y += ROW;
		controls.add(new Slider(x, y, half, "Down / up", -1, 1, 0.02, () -> h.y, v -> h.y = (float) v, TweaksScreen::num));
		controls.add(new Slider(x + half + 8, y, half, "Turn Y", -180, 180, 5, () -> h.rotY, v -> h.rotY = (float) v,
				TweaksScreen::deg));
		y += ROW;
		controls.add(new Slider(x, y, half, "Near / far", -1, 1, 0.02, () -> h.z, v -> h.z = (float) v, TweaksScreen::num));
		controls.add(new Slider(x + half + 8, y, half, "Turn Z", -180, 180, 5, () -> h.rotZ, v -> h.rotZ = (float) v,
				TweaksScreen::deg));
		y += ROW + 2;
		controls.add(new Btn(x, y, half, 15, () -> "Center", () -> false, () -> {
			h.reset();
			Tweaks.save();
		}));
		if (target == Target.ITEM) {
			controls.add(new Btn(x + half + 8, y, half, 15, () -> "Remove this item", () -> false, () -> {
				Tweaks.get().items.remove(Tweaks.itemId(stack));
				Tweaks.save();
				target = Target.MAIN;
				rebuildWidgets();
			}));
		}
		y += 22;
		if (!Tweaks.get().items.isEmpty()) {
			controls.add(new Label(x, y, () -> "Items with their own settings: " + Tweaks.get().items.size(), DARK_GRAY));
		}
	}

	private void layoutShield(int x, int y, int w) {
		controls.add(new Label(x, y, () -> "Where your shield sits on screen", GRAY));
		y += 16;
		Tweaks.Settings s = Tweaks.get();
		controls.add(new Slider(x, y, w, "Lower shield", 0, 1, 0.05, () -> s.shieldLower, v -> s.shieldLower = (float) v,
				v -> v == 0 ? "normal" : pct(v) + " lower"));
		y += 22;
		controls.add(new Check(x, y, w, "Side shield", () -> s.sideShield, () -> s.sideShield = !s.sideShield));
		controls.add(new Label(x + 23, y + 13, () -> "Keeps it at the side, also when blocking", DARK_GRAY));
	}

	private void layoutFire(int x, int y, int w) {
		controls.add(new Label(x, y, () -> "The flames on your screen when you burn", GRAY));
		y += 16;
		Tweaks.Settings s = Tweaks.get();
		controls.add(new Slider(x, y, w, "Lower fire", 0, 1, 0.05, () -> s.fireLower, v -> s.fireLower = (float) v,
				v -> v == 0 ? "normal" : pct(v) + " lower"));
		y += 22;
		controls.add(new Check(x, y, w, "Hide fire completely", () -> s.hideFire, () -> s.hideFire = !s.hideFire));
		y += 20;
		controls.add(new Btn(x, y, 90, 15, () -> Tweaks.firePreview() ? "Burning..." : "Preview fire", Tweaks::firePreview,
				Tweaks::previewFire));
		controls.add(new Label(x + 96, y + 4, () -> "Only on your screen", DARK_GRAY));
	}

	private void layoutParticles(int x, int y, int w) {
		controls.add(new Label(x, y, () -> "Switch particles off or change their size", GRAY));
		y += 12;
		Tweaks.Settings s = Tweaks.get();
		int half = (w - 4) / 2;
		controls.add(new Slider(x, y, half, "All", 0.1, 3, 0.05, () -> s.particleSize,
				v -> s.particleSize = (float) v, TweaksScreen::pct));
		controls.add(new Slider(x + half + 4, y, w - half - 4, "Totem pop", 0, 1, 0.05, () -> s.totemSize, v -> s.totemSize = (float) v,
				v -> v == 0 ? "hidden" : pct(v)));
		y += ROW;
		// Per kind: show it or not, and its own size on top of the size of all.
		int sizeW = 84;
		for (Tweaks.Particle p : Tweaks.Particle.values()) {
			controls.add(new Check(x, y, w - sizeW - 4, p.label, () -> !Tweaks.hidden(p),
					() -> Tweaks.setHidden(p, !Tweaks.hidden(p))));
			controls.add(new Slider(x + w - sizeW, y, sizeW, 11, "", 0.1, 3, 0.1, () -> Tweaks.size(p),
					v -> Tweaks.setSize(p, (float) v), TweaksScreen::pct));
			y += 13;
		}
	}

	/** For tests: the middle of slider i of the open section. */
	public int[] sliderForTests(int i) {
		for (Control control : controls) {
			if (control instanceof Slider && i-- == 0) {
				return new int[] {control.x + control.w / 2, control.y + control.h / 2};
			}
		}
		throw new IllegalArgumentException("no such slider");
	}

	private void layoutCrosshair(int x, int y, int w) {
		controls.add(new Label(x, y, () -> "Pick a shape or draw your own", GRAY));
		y += 14;
		Tweaks.Crosshair[] all = Tweaks.Crosshair.values();
		int perRow = Math.max(1, (w + 2) / 30);
		for (int i = 0; i < all.length; i++) {
			controls.add(new ShapeBtn(x + (i % perRow) * 30, y + (i / perRow) * 30, all[i]));
		}
		y += (all.length + perRow - 1) / perRow * 30 + 2;
		controls.add(new Label(x, y + 3, () -> "Color", GRAY));
		for (int i = 0; i < COLORS.length; i++) {
			int rgb = COLORS[i];
			controls.add(new Swatch(x + 40 + i * 15, y + 1, rgb));
		}
		y += 18;
		if (Tweaks.crosshair() == Tweaks.Crosshair.CUSTOM) {
			grid = new Grid(x, y);
			controls.add(grid);
			int bx = x + grid.w + 8;
			controls.add(new Label(bx, y, () -> "Left click paints", DARK_GRAY));
			controls.add(new Label(bx, y + 10, () -> "Right click erases", DARK_GRAY));
			controls.add(new Btn(bx, y + 26, 60, 15, () -> "Clear", () -> false,
					() -> Tweaks.setCustom(new boolean[Tweaks.GRID * Tweaks.GRID])));
			controls.add(new Btn(bx, y + 45, 60, 15, () -> "Mirror", () -> false, TweaksScreen::mirrorCustom));
		} else if (Tweaks.crosshair() == Tweaks.Crosshair.VANILLA) {
			controls.add(new Label(x, y, () -> "Color does not apply to Vanilla", DARK_GRAY));
		}
	}

	/** Copies the left half onto the right, so shapes come out even. */
	private static void mirrorCustom() {
		boolean[] p = Tweaks.pixels(Tweaks.Crosshair.CUSTOM);
		int n = Tweaks.GRID;
		for (int row = 0; row < n; row++) {
			for (int col = 0; col < n / 2; col++) {
				p[row * n + (n - 1 - col)] = p[row * n + col];
			}
		}
		Tweaks.setCustom(p);
	}

	private static final class Swatch extends Control {
		final int rgb;

		Swatch(int x, int y, int rgb) {
			super(x, y, 12, 12);
			this.rgb = rgb;
		}

		@Override
		void draw(GuiGraphicsExtractor g, TweaksScreen s, boolean hovered) {
			boolean on = Tweaks.get().crosshairColor == rgb;
			g.fill(x - 1, y - 1, x + w + 1, y + h + 1, on ? WHITE : hovered ? GRAY : 0xFF000000);
			g.fill(x, y, x + w, y + h, 0xFF000000 | rgb);
		}

		@Override
		void click(TweaksScreen s, double mx, double my, int button) {
			Tweaks.get().crosshairColor = rgb;
			Tweaks.save();
		}
	}

	private void layoutSwing(int x, int y, int w) {
		controls.add(new Label(x, y, () -> "How fast your swing looks", GRAY));
		y += 16;
		Tweaks.Settings s = Tweaks.get();
		controls.add(new Slider(x, y, w, "Swing speed", 25, 300, 5, () -> s.swingSpeed, v -> s.swingSpeed = (int) v,
				v -> (int) v + "%"));
		y += 20;
		int[] presets = {50, 75, 100, 150, 200};
		int bw = (w - 4 * 4) / presets.length;
		for (int i = 0; i < presets.length; i++) {
			int p = presets[i];
			controls.add(new Btn(x + i * (bw + 4), y, bw, 15, () -> p + "%", () -> s.swingSpeed == p, () -> {
				s.swingSpeed = p;
				Tweaks.save();
			}));
		}
		y += 22;
		controls.add(new Label(x, y, () -> "Only the look on your screen changes.", DARK_GRAY));
		controls.add(new Label(x, y + 10, () -> "You don't hit faster, and others see", DARK_GRAY));
		controls.add(new Label(x, y + 20, () -> "your normal swing.", DARK_GRAY));
		y += 36;
		controls.add(new Btn(x, y, 80, 15, () -> "Test swing", () -> false, TweaksScreen::testSwing));
	}

	public static void testSwing() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			ItemStack stack = mc.player.getMainHandItem();
			mc.player.swing(InteractionHand.MAIN_HAND, stack.getAttackAnimation(), false);
		}
	}

	// ------------------------------------------------------------------ state helpers

	private static ItemStack heldStack() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player == null ? ItemStack.EMPTY : mc.player.getMainHandItem();
	}

	private static Tweaks.Held editing() {
		Tweaks.Settings s = Tweaks.get();
		return switch (target) {
			case MAIN -> s.mainHand;
			case OFF -> s.offHand;
			case ITEM -> s.items.getOrDefault(Tweaks.itemId(heldStack()), s.mainHand);
		};
	}

	private void resetSection() {
		Tweaks.Settings s = Tweaks.get();
		Tweaks.Settings d = new Tweaks.Settings();
		switch (section) {
			case HELD -> {
				s.mainHand.reset();
				s.offHand.reset();
				s.items.clear();
				target = Target.MAIN;
			}
			case SHIELD -> {
				s.shieldLower = d.shieldLower;
				s.sideShield = d.sideShield;
			}
			case FIRE -> {
				s.fireLower = d.fireLower;
				s.hideFire = d.hideFire;
			}
			case PARTICLES -> {
				s.particles.clear();
				s.particleSize = d.particleSize;
				s.particleSizes.clear();
				s.totemSize = d.totemSize;
			}
			case CROSSHAIR -> {
				s.crosshair = d.crosshair;
				s.crosshairColor = d.crosshairColor;
			}
			case SWING -> s.swingSpeed = d.swingSpeed;
		}
		Tweaks.save();
	}

	private static boolean changed(Section section) {
		return !summary(section).equals(defaultSummary(section));
	}

	private static String defaultSummary(Section section) {
		return switch (section) {
			case HELD -> "Normal";
			case SHIELD, FIRE, SWING -> "Normal";
			case PARTICLES -> "All showing";
			case CROSSHAIR -> "Vanilla";
		};
	}

	/** What is set in a section, in a few words. */
	private static String summary(Section section) {
		Tweaks.Settings s = Tweaks.get();
		return switch (section) {
			case HELD -> {
				List<String> parts = new ArrayList<>();
				if (!s.mainHand.isDefault()) {
					parts.add("Main " + pct(s.mainHand.size));
				}
				if (!s.offHand.isDefault()) {
					parts.add("Off " + pct(s.offHand.size));
				}
				if (!s.items.isEmpty()) {
					parts.add(s.items.size() + " item" + (s.items.size() == 1 ? "" : "s"));
				}
				yield parts.isEmpty() ? "Normal" : String.join(" · ", parts);
			}
			case SHIELD -> {
				List<String> parts = new ArrayList<>();
				if (s.shieldLower > 0) {
					parts.add("Height");
				}
				if (s.sideShield) {
					parts.add("Side");
				}
				yield parts.isEmpty() ? "Normal" : String.join(" · ", parts);
			}
			case FIRE -> s.hideFire ? "Hidden" : s.fireLower > 0 ? "Low " + pct(s.fireLower) : "Normal";
			case PARTICLES -> {
				long hidden = s.particles.values().stream().filter(b -> b).count();
				List<String> parts = new ArrayList<>();
				if (hidden > 0) {
					parts.add(hidden + " hidden");
				}
				if (s.particleSize != 1f || !s.particleSizes.isEmpty()) {
					parts.add("Resized");
				}
				if (s.totemSize < 1) {
					parts.add("totem " + pct(s.totemSize));
				}
				yield parts.isEmpty() ? "All showing" : String.join(" · ", parts);
			}
			case CROSSHAIR -> Tweaks.crosshair().label;
			case SWING -> s.swingSpeed == 100 ? "Normal" : s.swingSpeed + "%";
		};
	}

	private static String pct(double v) {
		return Math.round(v * 100) + "%";
	}

	private static String deg(double v) {
		return Math.round(v) + "°";
	}

	private static String num(double v) {
		return String.format(Locale.ROOT, "%+.2f", v).replace("+0.00", "0").replace("-0.00", "0");
	}

	// ------------------------------------------------------------------ input

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x();
		double my = event.y();
		for (Ui.Control tab : List.copyOf(tabButtons)) {
			if (tab.contains(mx, my)) {
				tab.click(mx, my, event.button());
				return true;
			}
		}
		for (Control control : List.copyOf(controls)) {
			if (control.contains(mx, my)) {
				control.click(this, mx, my, event.button());
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (dragging != null) {
			dragging.drag(event.x());
			return true;
		}
		if (painting >= 0 && grid != null) {
			grid.paint(event.x(), event.y(), painting == 1);
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (dragging != null) {
			dragging = null;
			Tweaks.save();
		}
		painting = -1;
		return super.mouseReleased(event);
	}

	@Override
	public void removed() {
		Tweaks.save();
		super.removed();
	}

	// ------------------------------------------------------------------ drawing

	/** No blur and only a light panel, so the world shows what each setting does. */
	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		g.fill(0, 0, this.width, Ui.HEADER, Ui.PANEL);
		Ui.panel(g, Ui.GAP, TOP, panelW(), this.height - Ui.GAP - TOP);
		g.text(this.font, "Shows right away", Ui.GAP + panelW() + 8, TOP + 4, WHITE, true);
		for (Ui.Control tab : tabButtons) {
			tab.draw(g, tab.contains(mouseX, mouseY));
		}
		tip = null;
		for (Control control : controls) {
			control.draw(g, this, control.contains(mouseX, mouseY));
		}
		if (tip != null) {
			Ui.tip(g, tip, mouseX, mouseY, this.width);
		}
	}

	String fit(String text, int maxWidth) {
		return Ui.fit(text, maxWidth);
	}
}
