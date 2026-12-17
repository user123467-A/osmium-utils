package osmiumutils.common;

import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Picks any color for one or more settings: a shade square, a rainbow bar, quick colors, or a typed hex code. */
public class ColorScreen extends Screen {
	private static final int[] QUICK = {0xFFFFFFFF, 0xFFAAAAAA, 0xFF000000, 0xFFFF2020, 0xFFFF8800, 0xFFFFFF00, 0xFF80FF00, 0xFF00FF40,
			0xFF00FFFF, 0xFF3080FF, 0xFF9040FF, 0xFFFF00FF, 0xFFFF80C0};
	private static final int W = 208;
	private static final int SQUARE_Y = 52;
	private static final int SQUARE_H = 80;
	private static final int BAR_Y = SQUARE_Y + SQUARE_H + 4;
	private static final int BAR_H = 12;
	private static final int QUICK_Y = BAR_Y + BAR_H + 4;
	private static final int SWATCH = 16;
	private static final int HEX_Y = QUICK_Y + SWATCH + 4;

	/** A color setting (ARGB): its name, how to read and write it, and its original color. */
	public record Entry(String name, IntSupplier get, IntConsumer set, int original) {
	}

	private final Screen parent;
	private final List<Entry> entries;
	private final Runnable save;
	private int selected;
	private float hue;
	private float saturation;
	private float brightness;
	private EditBox hex;
	/** What the mouse is dragging: 0 nothing, 1 the square, 2 the rainbow bar. */
	private int dragging;
	private boolean updating;

	public ColorScreen(String title, Screen parent, List<Entry> entries, Runnable save) {
		super(Component.literal(title));
		this.parent = parent;
		this.entries = entries;
		this.save = save;
	}

	private int left() {
		return (this.width - W) / 2;
	}

	@Override
	protected void init() {
		int w = (W + 4) / entries.size() - 4;
		for (int i = 0; i < entries.size(); i++) {
			int index = i;
			Button b = Button.builder(Component.literal(entries.get(i).name()), x -> {
				selected = index;
				rebuildWidgets();
			}).bounds(left() + i * (w + 4), 26, w, 20).build();
			b.active = entries.size() > 1 && i != selected;
			addRenderableWidget(b);
		}
		hex = new EditBox(this.font, left(), HEX_Y, 70, 16, Component.literal("Hex color"));
		hex.setMaxLength(7);
		hex.setResponder(this::typed);
		addRenderableWidget(hex);
		addRenderableWidget(Button.builder(Component.literal("Reset"), b -> pick(entries.get(selected).original()))
				.bounds(left(), HEX_Y + 22, W / 2 - 2, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(left() + W / 2 + 2, HEX_Y + 22, W / 2 - 2, 20).build());
		pick(entries.get(selected).get().getAsInt());
	}

	private void typed(String text) {
		String digits = text.startsWith("#") ? text.substring(1) : text;
		if (!updating && digits.matches("[0-9a-fA-F]{6}")) {
			int color = 0xFF000000 | Integer.parseInt(digits, 16);
			split(color);
			entries.get(selected).set().accept(color);
		}
	}

	/** Uses this exact color. */
	private void pick(int color) {
		split(color);
		use(color);
	}

	private void split(int color) {
		float[] hsb = java.awt.Color.RGBtoHSB(color >> 16 & 255, color >> 8 & 255, color & 255, null);
		// Grays have no hue: leave the bar where it is.
		if (hsb[1] > 0 && hsb[2] > 0) {
			hue = hsb[0];
		}
		saturation = hsb[1];
		brightness = hsb[2];
	}

	private void use(int color) {
		entries.get(selected).set().accept(color);
		updating = true;
		hex.setValue(String.format(Locale.ROOT, "#%06X", color & 0xFFFFFF));
		updating = false;
	}

	private void drag(double x, double y) {
		float fx = (float) Math.max(0, Math.min(1, (x - left()) / (W - 1)));
		if (dragging == 2) {
			hue = Math.min(fx, 0.999f);
		} else {
			saturation = fx;
			brightness = 1 - (float) Math.max(0, Math.min(1, (y - SQUARE_Y) / (SQUARE_H - 1)));
		}
		use(java.awt.Color.HSBtoRGB(hue, saturation, brightness));
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.x() >= left() && event.x() < left() + W) {
			if (event.y() >= SQUARE_Y && event.y() < SQUARE_Y + SQUARE_H) {
				dragging = 1;
			} else if (event.y() >= BAR_Y && event.y() < BAR_Y + BAR_H) {
				dragging = 2;
			}
			if (dragging != 0) {
				drag(event.x(), event.y());
				return true;
			}
			int i = (int) (event.x() - left()) / SWATCH;
			if (event.y() >= QUICK_Y && event.y() < QUICK_Y + SWATCH && i < QUICK.length) {
				pick(QUICK[i]);
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (dragging == 0) {
			return super.mouseDragged(event, dx, dy);
		}
		drag(event.x(), event.y());
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (dragging != 0) {
			dragging = 0;
			save.run();
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		g.centeredText(this.font, getTitle().getString(), this.width / 2, 10, 0xFFFFAA00);
		int x = left();
		for (int i = 0; i < W; i++) {
			g.fillGradient(x + i, SQUARE_Y, x + i + 1, SQUARE_Y + SQUARE_H, java.awt.Color.HSBtoRGB(hue, i / (W - 1f), 1), 0xFF000000);
			g.fill(x + i, BAR_Y, x + i + 1, BAR_Y + BAR_H, java.awt.Color.HSBtoRGB(i / (float) W, 1, 1));
		}
		int px = x + Math.round(saturation * (W - 1));
		int py = SQUARE_Y + Math.round((1 - brightness) * (SQUARE_H - 1));
		g.outline(px - 3, py - 3, 7, 7, 0xFF000000);
		g.outline(px - 2, py - 2, 5, 5, 0xFFFFFFFF);
		int hx = x + Math.round(hue * (W - 1));
		g.outline(hx - 2, BAR_Y - 1, 5, BAR_H + 2, 0xFF000000);
		g.outline(hx - 1, BAR_Y, 3, BAR_H, 0xFFFFFFFF);
		for (int i = 0; i < QUICK.length; i++) {
			g.fill(x + i * SWATCH, QUICK_Y, x + i * SWATCH + SWATCH - 1, QUICK_Y + SWATCH - 1, 0xFF303030);
			g.fill(x + i * SWATCH + 1, QUICK_Y + 1, x + i * SWATCH + SWATCH - 2, QUICK_Y + SWATCH - 2, QUICK[i]);
		}
		g.fill(x + 74, HEX_Y, x + W, HEX_Y + 16, 0xFF303030);
		g.fill(x + 75, HEX_Y + 1, x + W - 1, HEX_Y + 15, entries.get(selected).get().getAsInt());
	}

	/** The spot in the shade square for this much color and brightness (0 to 1 each). */
	public int[] square(float saturation, float brightness) {
		return new int[] {left() + Math.round(saturation * (W - 1)), SQUARE_Y + Math.round((1 - brightness) * (SQUARE_H - 1))};
	}

	/** The spot in the rainbow bar for this hue (0 to 1). */
	public int[] bar(float hue) {
		return new int[] {left() + Math.round(hue * (W - 1)), BAR_Y + BAR_H / 2};
	}

	/** The middle of the hex box. */
	public int[] hexBox() {
		return new int[] {left() + 35, HEX_Y + 8};
	}

	@Override
	public void onClose() {
		save.run();
		this.minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
