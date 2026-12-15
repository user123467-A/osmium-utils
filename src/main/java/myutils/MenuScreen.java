package myutils;

import platform.Platform;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * The main menu. Each "myutils_menu" entrypoint is handed an adder and calls it once per
 * button: {@code add.accept(() -> "Section|Button text", action)}. Text before the first
 * '|' is the section heading; the label is re-read every frame, so it can show ON/OFF.
 * An action that opens another screen just calls setScreen; anything else leaves the menu open.
 */
public class MenuScreen extends Screen {
	private static final int GOLD = 0xFFFFAA00;
	private static final int GRAY = 0xFFAAAAAA;
	private static final int BUTTON_W = 128;
	private static final int BUTTON_H = 18;
	private static final int GAP = 2;
	private static final int HEADER = 12;
	private static final int COLUMN_GAP = 8;
	private static final int TOP = 22;

	record Entry(Supplier<String> label, Runnable action) {
		String section() {
			String t = label.get();
			int bar = t.indexOf('|');
			return bar < 0 ? "Other" : t.substring(0, bar);
		}

		String text() {
			String t = label.get();
			int bar = t.indexOf('|');
			return bar < 0 ? t : t.substring(bar + 1);
		}
	}

	private record Heading(String text, int x, int y) {
	}

	private final List<Heading> headings = new ArrayList<>();
	private final List<Map.Entry<Button, Entry>> buttons = new ArrayList<>();

	private Button commandsButton;
	/** How far the buttons are scrolled up, when even the narrowest layout is taller than the screen. */
	private int scroll;
	private int maxScroll;

	public MenuScreen() {
		super(Component.literal("Osmium Utils"));
	}

	/** Every button from every feature, in entrypoint order. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static List<Entry> entries() {
		List<Entry> out = new ArrayList<>();
		BiConsumer<Supplier<String>, Runnable> add = (label, action) -> out.add(new Entry(label, action));
		for (Consumer consumer : Platform.entrypoints("myutils_menu", Consumer.class)) {
			try {
				consumer.accept(add);
			} catch (RuntimeException e) {
				// One broken feature shouldn't hide the rest.
				e.printStackTrace();
			}
		}
		return out;
	}

	@Override
	protected void init() {
		headings.clear();
		buttons.clear();
		Map<String, List<Entry>> sections = new LinkedHashMap<>();
		for (Entry e : entries()) {
			sections.computeIfAbsent(e.section(), k -> new ArrayList<>()).add(e);
		}

		// Masonry: each section goes into the currently shortest column.
		// With many features installed (e.g. Osmium PvP Utils too), narrower buttons make more columns;
		// if even the narrowest are too tall for the screen, the wheel scrolls them.
		int bottom = this.height - 28; // keep clear of the Commands button
		int width = BUTTON_W;
		int height = 0;
		for (int w : new int[] { BUTTON_W, 112, 100 }) {
			width = w;
			height = place(sections, w, 0, bottom, false);
			if (height <= bottom - TOP) {
				break;
			}
		}
		maxScroll = Math.max(0, height - (bottom - TOP));
		scroll = Math.max(0, Math.min(scroll, maxScroll));
		place(sections, width, scroll, bottom, true);

		commandsButton = Button.builder(Component.literal("Commands"), b -> this.minecraft.gui.setScreen(new CommandsScreen(this)))
				.bounds(6, this.height - 24, 70, 18).build();
		addRenderableWidget(commandsButton);
	}

	/** Lays the sections out in balanced columns; returns the tallest column. Buttons outside TOP..bottom are hidden. */
	private int place(Map<String, List<Entry>> sections, int buttonW, int offset, int bottom, boolean add) {
		int columns = Math.max(1, Math.min(sections.size(), (this.width - 20 + COLUMN_GAP) / (buttonW + COLUMN_GAP)));
		int[] heights = new int[columns];
		int left = (this.width - (columns * buttonW + (columns - 1) * COLUMN_GAP)) / 2;
		for (var section : sections.entrySet()) {
			int col = 0;
			for (int i = 1; i < columns; i++) {
				if (heights[i] < heights[col]) {
					col = i;
				}
			}
			int x = left + col * (buttonW + COLUMN_GAP);
			int y = TOP + heights[col] - offset;
			if (add && y >= TOP && y + HEADER <= bottom) {
				headings.add(new Heading(section.getKey(), x, y));
			}
			y += HEADER;
			for (Entry e : section.getValue()) {
				if (add) {
					Button b = Button.builder(Component.literal(e.text()), btn -> {
						e.action().run();
						btn.setMessage(Component.literal(e.text()));
					}).bounds(x, y, buttonW, BUTTON_H).build();
					//? if >=26.4 {
					/*b.setVisible(y >= TOP && y + BUTTON_H <= bottom);
					*///?} else {
					b.visible = y >= TOP && y + BUTTON_H <= bottom;
					//?}
					addRenderableWidget(b);
					buttons.add(Map.entry(b, e));
				}
				y += BUTTON_H + GAP;
			}
			heights[col] = y + offset - TOP + 6;
		}
		int tallest = 0;
		for (int h : heights) {
			tallest = Math.max(tallest, h);
		}
		return tallest;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (maxScroll > 0) {
			int was = scroll;
			scroll = Math.max(0, Math.min(maxScroll, scroll - (int) Math.round(scrollY * 20)));
			if (scroll != was) {
				rebuildWidgets();
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	/** The bottom-left button that lists every command. */
	public Button commandsButton() {
		return commandsButton;
	}

	/** The button with this label under this section heading, or null. */
	public Button button(String section, String text) {
		for (var b : buttons) {
			if (b.getValue().section().equals(section) && b.getValue().text().equals(text)) {
				return b.getKey();
			}
		}
		return null;
	}

	/** Every button as "Section|Label", top to bottom per section. */
	public List<String> labels() {
		return buttons.stream().map(b -> b.getValue().section() + "|" + b.getValue().text()).toList();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		for (var b : buttons) {
			b.getKey().setMessage(Component.literal(b.getValue().text()));
		}
		super.extractRenderState(g, mouseX, mouseY, delta);
		g.centeredText(this.font, "Osmium Utils", this.width / 2, 8, GOLD);
		for (Heading h : headings) {
			g.text(this.font, h.text(), h.x() + 2, h.y() + 2, GRAY, true);
		}
		if (scroll < maxScroll) {
			g.centeredText(this.font, "Scroll for more", this.width / 2, this.height - 22, GRAY);
		}
		if (buttons.isEmpty()) {
			g.centeredText(this.font, "No features installed", this.width / 2, this.height / 2, GRAY);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
