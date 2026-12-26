package statshud;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import osmiumutils.common.ColorScreen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.item.equipment.trim.TrimMaterial;
import net.minecraft.world.item.equipment.trim.TrimPattern;

/**
 * Tweaks screen: a side bar of sections and the settings of the picked one. The
 * world stays visible (no blur) so you can watch held items, fire and the
 * crosshair change while you drag.
 */
public class TweaksScreen extends Screen {
	private static final int WHITE = 0xFFFFFFFF;
	private static final int GRAY = 0xFFAAAAAA;
	private static final int DARK_GRAY = 0xFF707070;
	private static final int GOLD = 0xFFFFAA00;
	private static final int GREEN = 0xFF55FF55;
	private static final int SIDEBAR = 0xE0101010;
	private static final int PANEL = 0xB0101010;
	private static final int BUTTON = 0xFF3A3A3A;
	private static final int BUTTON_HOVER = 0xFF5A5A5A;
	private static final int BUTTON_ACTIVE = 0xFF2E6B2E;
	private static final int BORDER = 0xFF707070;
	private static final int SIDEBAR_W = 96;
	private static final int CELL = 6;

	public enum Section {
		HELD("Held items"), SHIELD("Shield"), FIRE("Fire"), PARTICLES("Particles"), CROSSHAIR("Crosshair"), HEARTS("Hearts"),
		SWING("Swing"), TRIMS("Armor trims");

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

	private static final int TRIMS_PER_PAGE = 18;
	/** The armor piece whose trim is being picked, null = all four. */
	private static EquipmentSlot trimSlot;
	private static int trimPage;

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
			s.box(g, x, y, w, h, active.getAsBoolean() ? BUTTON_ACTIVE : hovered ? BUTTON_HOVER : BUTTON);
			String t = s.fit(text.get(), w - 4);
			g.text(s.font, t, x + (w - s.font.width(t)) / 2, y + (h - 8) / 2, WHITE, true);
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
			g.text(s.font, text.get(), x, y, color, true);
		}
	}

	/** A dark box with a check mark, then its label. */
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
			s.box(g, x, y + 1, 10, 10, hovered ? BUTTON_HOVER : 0xFF202020);
			if (on.getAsBoolean()) {
				g.fill(x + 2, y + 3, x + 8, y + 9, 0xFF55FF55);
			}
			g.text(s.font, s.fit(label, w - 14), x + 14, y + 2, on.getAsBoolean() ? WHITE : GRAY, true);
		}

		@Override
		void click(TweaksScreen s, double mx, double my, int button) {
			flip.run();
			Tweaks.save();
		}
	}

	/** Label and value on top, a draggable bar below. */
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
			super(x, y, w, 20);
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
			g.text(s.font, label, x, y, GRAY, true);
			String value = format.apply(get.getAsDouble());
			g.text(s.font, value, x + w - s.font.width(value), y, GREEN, true);
			int barY = y + 13;
			g.fill(x, barY, x + w, barY + 2, 0xFF404040);
			double t = (get.getAsDouble() - min) / (max - min);
			int kx = x + (int) Math.round(Math.clamp(t, 0, 1) * (w - 1));
			g.fill(x, barY, kx, barY + 2, 0xFF2E9B2E);
			g.fill(kx - 2, barY - 3, kx + 3, barY + 5, hovered || s.dragging == this ? WHITE : 0xFFCCCCCC);
		}

		@Override
		void click(TweaksScreen s, double mx, double my, int button) {
			s.dragging = this;
			drag(mx);
		}

		int barWidth() {
			return w;
		}

		void drag(double mx) {
			double t = Math.clamp((mx - x) / (barWidth() - 1), 0, 1);
			double v = min + t * (max - min);
			v = Math.round(v / step) * step;
			set.accept(Math.clamp(v, min, max));
		}
	}

	/** One line high: the bar, then its value. */
	private static final class MiniSlider extends Slider {
		MiniSlider(int x, int y, int w, double min, double max, double step, DoubleSupplier get, DoubleConsumer set,
				DoubleFunction<String> format) {
			super(x, y, w, "", min, max, step, get, set, format);
		}

		@Override
		boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + 12;
		}

		@Override
		int barWidth() {
			return w - 30;
		}

		@Override
		void draw(GuiGraphicsExtractor g, TweaksScreen s, boolean hovered) {
			double v = get.getAsDouble();
			int barY = y + 5;
			int kx = x + (int) Math.round(Math.clamp((v - min) / (max - min), 0, 1) * (barWidth() - 1));
			g.fill(x, barY, x + barWidth(), barY + 2, 0xFF404040);
			g.fill(x, barY, kx, barY + 2, 0xFF2E9B2E);
			g.fill(kx - 1, barY - 3, kx + 2, barY + 5, hovered || s.dragging == this ? WHITE : 0xFFCCCCCC);
			String value = format.apply(v);
			g.text(s.font, value, x + w - s.font.width(value), y + 2, Math.abs(v - 1) < 0.001 ? GRAY : GREEN, true);
		}
	}

	/** A small preview of a crosshair shape you can pick. */
	private static final class ShapeBtn extends Control {
		final Tweaks.Crosshair shape;

		ShapeBtn(int x, int y, Tweaks.Crosshair shape) {
			super(x, y, 44, 34);
			this.shape = shape;
		}

		@Override
		void draw(GuiGraphicsExtractor g, TweaksScreen s, boolean hovered) {
			boolean on = Tweaks.crosshair() == shape;
			s.box(g, x, y, w, h, on ? BUTTON_ACTIVE : hovered ? BUTTON_HOVER : 0xFF202020);
			int cx = x + w / 2;
			if (shape == Tweaks.Crosshair.VANILLA) {
				g.fill(cx - 4, y + 11, cx + 5, y + 12, WHITE);
				g.fill(cx, y + 7, cx + 1, y + 16, WHITE);
			} else if (shape != Tweaks.Crosshair.HIDDEN) {
				boolean[] p = Tweaks.pixels(shape);
				int ox = cx - Tweaks.GRID / 2;
				int oy = y + 4;
				for (int i = 0; i < p.length; i++) {
					if (p[i]) {
						g.fill(ox + i % Tweaks.GRID, oy + i / Tweaks.GRID, ox + i % Tweaks.GRID + 1,
								oy + i / Tweaks.GRID + 1, WHITE);
					}
				}
			}
			String t = s.fit(shape.label, w - 2);
			g.text(s.font, t, cx - s.font.width(t) / 2, y + h - 10, on ? WHITE : GRAY, true);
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
			g.fill(x - 1, y - 1, x + w + 1, y + h + 1, BORDER);
			g.fill(x, y, x + w, y + h, 0xFF181818);
			boolean[] p = Tweaks.pixels(Tweaks.Crosshair.CUSTOM);
			int color = 0xFF000000 | Tweaks.get().crosshairColor;
			for (int i = 0; i < p.length; i++) {
				int cx = x + (i % Tweaks.GRID) * CELL;
				int cy = y + (i / Tweaks.GRID) * CELL;
				if (p[i]) {
					g.fill(cx, cy, cx + CELL, cy + CELL, color);
				} else if ((i % Tweaks.GRID + i / Tweaks.GRID) % 2 == 0) {
					g.fill(cx, cy, cx + CELL, cy + CELL, 0xFF222222);
				}
			}
			int mid = x + (Tweaks.GRID / 2) * CELL;
			g.outline(mid, y + (Tweaks.GRID / 2) * CELL, CELL, CELL, 0x80FF5555);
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

	private int panelRight() {
		return Math.min(SIDEBAR_W + 250, this.width - 120);
	}

	// ------------------------------------------------------------------ layout

	private void addTabs() {
		// Tabs across the top, shared with Pack Mixer and Create.
		Ui.tabs(tabButtons, 6, 3, Ui.Tab.TWEAKS);
	}

	@Override
	protected void init() {
		Tweaks.claim();
		controls.clear();
		grid = null;
		tabButtons.clear();
		Ui.lastTab = Ui.Tab.TWEAKS;
		addTabs();
		int y = 40;
		int step = Math.min(24, (this.height - 44 - y) / Section.values().length); // closer together in a small window
		for (Section s : Section.values()) {
			controls.add(new SideEntry(4, y, SIDEBAR_W - 8, Math.min(22, step), s));
			y += step;
		}
		controls.add(new Btn(4, this.height - 40, SIDEBAR_W - 8, 15, () -> "Reset all tweaks", () -> false, () -> {
			Tweaks.resetAll();
			rebuildWidgets();
		}));
		controls.add(new Btn(4, this.height - 21, SIDEBAR_W - 8, 15, () -> "Close", () -> false, this::onClose));

		int left = SIDEBAR_W + 8;
		int w = panelRight() - left - 8;
		int top = 40;
		controls.add(new Btn(panelRight() - 46, 21, 40, 13, () -> "Reset", () -> false, () -> {
			resetSection();
			rebuildWidgets();
		}));
		switch (section) {
			case HELD -> layoutHeld(left, top, w);
			case SHIELD -> layoutShield(left, top, w);
			case FIRE -> layoutFire(left, top, w);
			case PARTICLES -> layoutParticles(left, top, w);
			case CROSSHAIR -> layoutCrosshair(left, top, w);
			case HEARTS -> layoutHearts(left, top, w);
			case SWING -> layoutSwing(left, top, w);
			case TRIMS -> layoutTrims(left, top, w);
		}
	}

	private final class SideEntry extends Control {
		final Section s;

		SideEntry(int x, int y, int w, int h, Section s) {
			super(x, y, w, h);
			this.s = s;
		}

		@Override
		void draw(GuiGraphicsExtractor g, TweaksScreen screen, boolean hovered) {
			boolean on = section == s;
			if (on) {
				g.fill(x, y, x + w, y + h, 0xFF1E4A1E);
				g.fill(x, y, x + 2, y + h, 0xFF55FF55);
			} else if (hovered) {
				g.fill(x, y, x + w, y + h, 0x30FFFFFF);
			}
			g.text(font, s.title, x + 6, y + 3, on ? WHITE : 0xFFDDDDDD, true);
			g.text(font, fit(summary(s), w - 8), x + 6, y + 12, changed(s) ? GREEN : DARK_GRAY, false);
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
		y += 22;
		int half = (w - 8) / 2;
		controls.add(new Slider(x, y, half, "Left / right", -1, 1, 0.02, () -> h.x, v -> h.x = (float) v, TweaksScreen::num));
		controls.add(new Slider(x + half + 8, y, half, "Turn X", -180, 180, 5, () -> h.rotX, v -> h.rotX = (float) v,
				TweaksScreen::deg));
		y += 22;
		controls.add(new Slider(x, y, half, "Down / up", -1, 1, 0.02, () -> h.y, v -> h.y = (float) v, TweaksScreen::num));
		controls.add(new Slider(x + half + 8, y, half, "Turn Y", -180, 180, 5, () -> h.rotY, v -> h.rotY = (float) v,
				TweaksScreen::deg));
		y += 22;
		controls.add(new Slider(x, y, half, "Near / far", -1, 1, 0.02, () -> h.z, v -> h.z = (float) v, TweaksScreen::num));
		controls.add(new Slider(x + half + 8, y, half, "Turn Z", -180, 180, 5, () -> h.rotZ, v -> h.rotZ = (float) v,
				TweaksScreen::deg));
		y += 26;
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
		y += 28;
		controls.add(new Check(x, y, w, "Side shield", () -> s.sideShield, () -> s.sideShield = !s.sideShield));
		controls.add(new Label(x + 14, y + 13, () -> "Keeps it at the side, also when blocking", DARK_GRAY));
	}

	private void layoutFire(int x, int y, int w) {
		controls.add(new Label(x, y, () -> "The flames on your screen when you burn", GRAY));
		y += 16;
		Tweaks.Settings s = Tweaks.get();
		controls.add(new Slider(x, y, w, "Lower fire", 0, 1, 0.05, () -> s.fireLower, v -> s.fireLower = (float) v,
				v -> v == 0 ? "normal" : pct(v) + " lower"));
		y += 28;
		controls.add(new Check(x, y, w, "Hide fire completely", () -> s.hideFire, () -> s.hideFire = !s.hideFire));
		y += 20;
		controls.add(new Btn(x, y, 90, 15, () -> Tweaks.firePreview() ? "Burning..." : "Preview fire", Tweaks::firePreview,
				Tweaks::previewFire));
		controls.add(new Label(x + 96, y + 4, () -> "Only on your screen", DARK_GRAY));
	}

	private void layoutParticles(int x, int y, int w) {
		controls.add(new Label(x, y, () -> "Hide particles or change their size", GRAY));
		y += 12;
		Tweaks.Settings s = Tweaks.get();
		controls.add(new Slider(x, y, w, "Size of all particles", 0.1, 3, 0.05, () -> s.particleSize,
				v -> s.particleSize = (float) v, TweaksScreen::pct));
		y += 22;
		// Per kind: hide it, and its own size on top of the size of all.
		int sizeW = w < 220 ? 66 : 84;
		for (Tweaks.Particle p : Tweaks.Particle.values()) {
			controls.add(new Check(x, y, w - sizeW - 4, p.label, () -> Tweaks.hidden(p),
					() -> Tweaks.setHidden(p, !Tweaks.hidden(p))));
			controls.add(new MiniSlider(x + w - sizeW, y, sizeW, 0.1, 3, 0.1, () -> Tweaks.size(p),
					v -> Tweaks.setSize(p, (float) v), TweaksScreen::pct));
			y += 13;
		}
		y += 3;
		controls.add(new Slider(x, y, w, "Totem pop on screen", 0, 1, 0.05, () -> s.totemSize, v -> s.totemSize = (float) v,
				v -> v == 0 ? "hidden" : pct(v)));
	}

	private void layoutCrosshair(int x, int y, int w) {
		controls.add(new Label(x, y, () -> "Pick a shape or draw your own", GRAY));
		y += 14;
		Tweaks.Crosshair[] all = Tweaks.Crosshair.values();
		int perRow = Math.max(1, (w + 4) / 48);
		for (int i = 0; i < all.length; i++) {
			controls.add(new ShapeBtn(x + (i % perRow) * 48, y + (i / perRow) * 38, all[i]));
		}
		y += (all.length + perRow - 1) / perRow * 38 + 2;
		controls.add(new Label(x, y + 3, () -> "Colour", GRAY));
		for (int i = 0; i < COLORS.length; i++) {
			int rgb = COLORS[i];
			controls.add(new Swatch(x + 40 + i * 15, y + 1, rgb, () -> Tweaks.get().crosshairColor == rgb, () -> {
				Tweaks.get().crosshairColor = rgb;
				Tweaks.save();
			}));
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
			controls.add(new Label(x, y, () -> "Colour does not apply to Vanilla", DARK_GRAY));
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
		final BooleanSupplier picked;
		final Runnable pick;

		Swatch(int x, int y, int rgb, BooleanSupplier picked, Runnable pick) {
			super(x, y, 12, 12);
			this.rgb = rgb;
			this.picked = picked;
			this.pick = pick;
		}

		@Override
		void draw(GuiGraphicsExtractor g, TweaksScreen s, boolean hovered) {
			boolean on = picked.getAsBoolean();
			g.fill(x - 1, y - 1, x + w + 1, y + h + 1, on ? WHITE : hovered ? GRAY : 0xFF000000);
			g.fill(x, y, x + w, y + h, 0xFF000000 | rgb);
		}

		@Override
		void click(TweaksScreen s, double mx, double my, int button) {
			pick.run();
		}
	}

	/** A row of hearts as they look with the picked settings. */
	private static final class HeartsPreview extends Control {
		HeartsPreview(int x, int y) {
			super(x, y, 0, 0);
		}

		@Override
		void draw(GuiGraphicsExtractor g, TweaksScreen s, boolean hovered) {
			Hearts.preview(g, x, y, 18);
		}
	}

	private void layoutHearts(int x, int y, int w) {
		controls.add(new Label(x, y, () -> "The hearts above your hotbar", GRAY));
		controls.add(new HeartsPreview(x, y + 12));
		y += 33;
		Tweaks.Settings s = Tweaks.get();
		controls.add(new Check(x, y, w, "Hardcore hearts", () -> s.hardcoreHearts, () -> s.hardcoreHearts = !s.hardcoreHearts));
		y += 18;
		heartColor(x, y, "Health", () -> s.heartColor, v -> s.heartColor = v);
		y += 35;
		heartColor(x, y, "Absorption (golden apples)", () -> s.absorptionColor, v -> s.absorptionColor = v);
		y += 32;
		int half = (w - 4) / 2;
		controls.add(new Btn(x, y, half, 15, () -> "Normal colors", () -> s.heartColor == Tweaks.REAL_COLOR
				&& s.absorptionColor == Tweaks.REAL_COLOR, () -> {
					s.heartColor = Tweaks.REAL_COLOR;
					s.absorptionColor = Tweaks.REAL_COLOR;
					Tweaks.save();
				}));
		controls.add(new Btn(x + half + 4, y, w - half - 4, 15, () -> "Any color...", () -> false, () -> {
			Minecraft mc = Minecraft.getInstance();
			mc.gui.setScreen(new ColorScreen("Heart colors", this, List.of(
					heartEntry("Health", 0xFF1313, () -> s.heartColor, v -> s.heartColor = v),
					heartEntry("Absorption", 0xD4AF37, () -> s.absorptionColor, v -> s.absorptionColor = v)), Tweaks::save));
		}));
		y += 20;
		controls.add(new Label(x, y, () -> "Poison and wither keep their color", DARK_GRAY));
	}

	private void heartColor(int x, int y, String name, IntSupplier get, IntConsumer set) {
		controls.add(new Label(x, y, () -> name, GRAY));
		for (int i = 0; i < COLORS.length; i++) {
			int rgb = COLORS[i];
			controls.add(new Swatch(x + 1 + i * 15, y + 12, rgb, () -> get.getAsInt() == rgb, () -> {
				set.accept(rgb);
				Tweaks.save();
			}));
		}
	}

	/** The game's own color stands for an untouched heart, so just opening the color screen or its Reset changes nothing. */
	private static ColorScreen.Entry heartEntry(String name, int real, IntSupplier get, IntConsumer set) {
		return new ColorScreen.Entry(name, () -> 0xFF000000 | (get.getAsInt() == Tweaks.REAL_COLOR ? real : get.getAsInt()),
				c -> set.accept((c & 0xFFFFFF) == real ? Tweaks.REAL_COLOR : c & 0xFFFFFF), 0xFF000000 | real);
	}

	private void layoutSwing(int x, int y, int w) {
		controls.add(new Label(x, y, () -> "How fast your swing looks", GRAY));
		y += 16;
		Tweaks.Settings s = Tweaks.get();
		controls.add(new Slider(x, y, w, "Swing speed", 25, 300, 5, () -> s.swingSpeed, v -> s.swingSpeed = (int) v,
				v -> (int) v + "%"));
		y += 26;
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

	private void layoutTrims(int x, int y, int w) {
		controls.add(new Label(x, y, () -> "The trims you see on your own armor", GRAY));
		y += 13;
		String[] names = {"All", "Head", "Chest", "Legs", "Feet"};
		int bw = (w - 4 * 4) / names.length;
		for (int i = 0; i < names.length; i++) {
			String name = names[i];
			EquipmentSlot slot = i == 0 ? null : Tweaks.ARMOR.get(i - 1);
			controls.add(new Btn(x + i * (bw + 4), y, bw, 15, () -> name, () -> trimSlot == slot, () -> trimSlot = slot));
		}
		y += 22;
		int half = (w - 4) / 2;
		controls.add(new Btn(x, y, half, 14, () -> "Real trim", () -> patternPicked(Tweaks.REAL_TRIM),
				() -> pickPattern(Tweaks.REAL_TRIM)));
		controls.add(new Btn(x + half + 4, y, w - half - 4, 14, () -> "No trim", () -> patternPicked(Tweaks.NO_TRIM),
				() -> pickPattern(Tweaks.NO_TRIM)));
		y += 18;
		List<Holder.Reference<TrimPattern>> patterns = Tweaks.trimParts(Registries.TRIM_PATTERN);
		int pages = Math.max(1, (patterns.size() + TRIMS_PER_PAGE - 1) / TRIMS_PER_PAGE);
		trimPage = Math.min(trimPage, pages - 1);
		int first = trimPage * TRIMS_PER_PAGE;
		int shown = Math.min(TRIMS_PER_PAGE, patterns.size() - first);
		int third = (w - 8) / 3;
		for (int i = 0; i < shown; i++) {
			String id = patterns.get(first + i).getRegisteredName();
			controls.add(new Btn(x + i % 3 * (third + 4), y + i / 3 * 16, third, 14, () -> trimName(id), () -> patternPicked(id),
					() -> pickPattern(id)));
		}
		y += (shown + 2) / 3 * 16 + 4;
		if (pages > 1) { // only with a data pack that adds patterns
			controls.add(new Btn(x, y, w, 14, () -> "More patterns (" + (trimPage + 1) + "/" + pages + ")", () -> false, () -> {
				trimPage = (trimPage + 1) % pages;
				rebuildWidgets();
			}));
			y += 18;
		}
		List<Holder.Reference<TrimMaterial>> materials = Tweaks.trimParts(Registries.TRIM_MATERIAL);
		int perRow = Math.max(1, (w + 3) / 15);
		for (int i = 0; i < materials.size(); i++) {
			String id = materials.get(i).getRegisteredName();
			TextColor color = materials.get(i).value().description().getStyle().getColor();
			controls.add(new Swatch(x + 1 + i % perRow * 15, y + i / perRow * 15, color == null ? 0xAAAAAA : color.getValue(),
					() -> materialPicked(id), () -> pickMaterial(id)));
		}
		y += (materials.size() + perRow - 1) / perRow * 15 + 3;
		controls.add(new Label(x, y, () -> fit(pickedTrim(), w), DARK_GRAY));
	}

	private static List<EquipmentSlot> trimSlots() {
		return trimSlot == null ? Tweaks.ARMOR : List.of(trimSlot);
	}

	private static boolean patternPicked(String id) {
		return trimSlots().stream().allMatch(slot -> Tweaks.trim(slot).pattern.equals(id));
	}

	private static boolean materialPicked(String id) {
		return trimSlots().stream().allMatch(slot -> Tweaks.trim(slot).material.equals(id));
	}

	private static void pickPattern(String id) {
		trimSlots().forEach(slot -> Tweaks.trim(slot).pattern = id);
		Tweaks.save();
	}

	/** Pieces without a picked pattern get the one they really have, or the first, so the color shows. */
	private static void pickMaterial(String id) {
		for (EquipmentSlot slot : trimSlots()) {
			Tweaks.Trim trim = Tweaks.trim(slot);
			trim.material = id;
			if (trim.pattern.equals(Tweaks.REAL_TRIM) || trim.pattern.equals(Tweaks.NO_TRIM)) {
				Minecraft mc = Minecraft.getInstance();
				ArmorTrim real = mc.player == null ? null : mc.player.getItemBySlot(slot).get(DataComponents.TRIM);
				trim.pattern = real != null ? real.pattern().getRegisteredName()
						: Tweaks.trimParts(Registries.TRIM_PATTERN).get(0).getRegisteredName();
			}
		}
		Tweaks.save();
	}

	/** "Silence, Gold" for what is picked right now. */
	private static String pickedTrim() {
		Tweaks.Trim trim = Tweaks.trim(trimSlots().get(0));
		if (!patternPicked(trim.pattern) || !materialPicked(trim.material)) {
			return "Different per piece";
		}
		return switch (trim.pattern) {
			case Tweaks.REAL_TRIM -> "As it really is";
			case Tweaks.NO_TRIM -> "Trims hidden";
			default -> trimName(trim.pattern) + ", " + trimName(trim.material);
		};
	}

	/** "minecraft:wayfinder" -> "Wayfinder" */
	private static String trimName(String id) {
		String name = id.substring(Math.max(id.indexOf(':'), id.lastIndexOf('/')) + 1).replace('_', ' ');
		return name.isEmpty() ? id : name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
	}

	/** You in your armor next to the panel, since you can't see yourself in first person. */
	private void drawWearer(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		int x0 = panelRight() + 6;
		int x1 = this.width - 6;
		int y0 = 46;
		int y1 = this.height - 20;
		int size = Math.min((y1 - y0) * 2 / 5, (x1 - x0) * 3 / 5);
		//? if >=26.4 {
		/*net.minecraft.client.gui.screens.social.EntityPortraitWidget.extractEntityInInventoryFollowsMouse(g, x0, y0, x1, y1, size, 0.0625f, mc.player);
		*///?} else {
		InventoryScreen.extractEntityInInventoryFollowsMouse(g, x0, y0, x1, y1, size, 0.0625f, mouseX, mouseY, mc.player);
		//?}
		if (Tweaks.ARMOR.stream().noneMatch(slot -> mc.player.getItemBySlot(slot).is(ItemTags.TRIMMABLE_ARMOR))) {
			g.centeredText(this.font, "Put on armor to see it", (x0 + x1) / 2, y1 + 4, GRAY);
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
			case HEARTS -> {
				s.hardcoreHearts = d.hardcoreHearts;
				s.heartColor = d.heartColor;
				s.absorptionColor = d.absorptionColor;
			}
			case SWING -> s.swingSpeed = d.swingSpeed;
			case TRIMS -> s.trims.clear();
		}
		Tweaks.save();
	}

	private static boolean changed(Section section) {
		return !summary(section).equals(defaultSummary(section));
	}

	private static String defaultSummary(Section section) {
		return switch (section) {
			case HELD -> "Normal";
			case SHIELD, FIRE, HEARTS, SWING -> "Normal";
			case PARTICLES -> "All showing";
			case CROSSHAIR -> "Vanilla";
			case TRIMS -> "Real";
		};
	}

	/** One gray line under each side bar entry saying what is set. */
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
			case HEARTS -> {
				List<String> parts = new ArrayList<>();
				if (s.hardcoreHearts) {
					parts.add("Hardcore");
				}
				if (s.heartColor != Tweaks.REAL_COLOR || s.absorptionColor != Tweaks.REAL_COLOR) {
					parts.add("Colored");
				}
				yield parts.isEmpty() ? "Normal" : String.join(" · ", parts);
			}
			case SWING -> s.swingSpeed == 100 ? "Normal" : s.swingSpeed + "%";
			case TRIMS -> {
				long changed = s.trims.values().stream().filter(t -> !t.pattern.equals(Tweaks.REAL_TRIM)).count();
				yield changed == 0 ? "Real" : changed + (changed == 1 ? " piece" : " pieces");
			}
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
		int right = panelRight();
		g.fill(0, 0, SIDEBAR_W, this.height, SIDEBAR);
		g.fill(SIDEBAR_W, 0, right, this.height, PANEL);
		g.fill(SIDEBAR_W, 0, SIDEBAR_W + 1, this.height, 0xFF303030);
		g.fill(right, 0, right + 1, this.height, 0xFF303030);
		g.fill(0, 0, right, 18, 0xFF101010);
		g.text(this.font, "Tweaks", 6, 23, GOLD, true);
		g.text(this.font, section.title, SIDEBAR_W + 8, 23, GOLD, true);
		g.text(this.font, "Live: no Apply needed", right + 6, 23, GREEN, true);
		g.text(this.font, "Saved for next time", right + 6, 33, DARK_GRAY, true);
		for (Ui.Control tab : tabButtons) {
			tab.draw(g, tab.contains(mouseX, mouseY));
		}
		for (Control control : controls) {
			control.draw(g, this, control.contains(mouseX, mouseY));
		}
		if (section == Section.TRIMS) {
			drawWearer(g, mouseX, mouseY);
		}
	}

	void box(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		g.fill(x, y, x + w, y + h, BORDER);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, color);
	}

	String fit(String text, int maxWidth) {
		if (this.font.width(text) <= maxWidth) {
			return text;
		}
		return this.font.plainSubstrByWidth(text, Math.max(0, maxWidth - this.font.width("..."))) + "...";
	}
}
