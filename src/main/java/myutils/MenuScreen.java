package myutils;

import osmiumutils.common.Hud;
import osmiumutils.common.KeyButtons;

import platform.Platform;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * The main menu: groups on the left, and one row per feature of the open group with its key, Settings and ON/OFF.
 * Each "myutils_menu" entrypoint is handed an adder and calls it once per
 * button: {@code add.accept(() -> "Section|Button text", action)}. Text before the first
 * '|' is the feature's name; the label is re-read every frame, so it can show ON/OFF.
 * An action that opens another screen just calls setScreen; anything else leaves the menu open.
 */
public class MenuScreen extends Screen {
	private static final String TITLE = "Osmium Utils";
	private static final String MENU_KEY = "key.myutils.menu";
	private static final String OTHER = "Extras";
	/** Which features go in which group, in the order they're listed. A feature that isn't here (from another mod) goes under Extras. */
	private static final Map<String, List<String>> GROUPS = new LinkedHashMap<>();

	static {
		GROUPS.put("PvP", List.of("Damage Preview", "Crosshair Charge", "Hitboxes", "Mace Preview", "Heal Timing", "Totem Counter", "Potion Timers",
				"Potion Counter", "Arrow Counter", "Armor HUD", "Held Durability"));
		GROUPS.put("HUD", List.of("Stats HUD", "Inventory HUD", "Saturation", "Tab Info", "Coordinates", "FPS & Ping"));
		GROUPS.put("View", List.of("Packs & Tweaks", "Free Look", "Block Highlight"));
		GROUPS.put("Tools", List.of("Command Generator", "Image Text", "Data Inspector", "Skin Changer"));
	}

	private static final int GOLD = 0xFFFFAA00;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int GRAY = 0xFFAAAAAA;
	private static final int GROUP_W = 84;
	private static final int TOP = 24;
	private static final int ROW = 22;
	private static final int BUTTON_H = 18;
	private static final int KEY_W = 70;
	private static final int SETTINGS_W = 54;
	private static final int SWITCH_W = 32;
	private static final int GAP = 2;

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

		boolean isSwitch() {
			return text().equals("ON") || text().equals("OFF");
		}
	}

	private record Row(String name, int y, Entry toggle) {
	}

	/** The group that was open last, so the menu opens where you left off. */
	private static String open;

	private final List<Row> rows = new ArrayList<>();
	private final List<Map.Entry<Button, Entry>> buttons = new ArrayList<>();
	private final Map<String, Button> groupButtons = new LinkedHashMap<>();
	private final Map<String, Button> keyButtons = new LinkedHashMap<>();
	private final KeyButtons keys = new KeyButtons();

	private Button commandsButton;
	private int left;
	private int right;
	/** How many rows are scrolled past, when a group is taller than the screen. */
	private int scroll;
	private int maxScroll;

	public MenuScreen() {
		super(Component.literal(TITLE));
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

	/** Group to its features to their buttons, sorted; empty groups are left out. */
	private static Map<String, Map<String, List<Entry>>> sorted() {
		Map<String, List<Entry>> features = new LinkedHashMap<>();
		for (Entry e : entries()) {
			features.computeIfAbsent(e.section(), k -> new ArrayList<>()).add(e);
		}
		Map<String, Map<String, List<Entry>>> out = new LinkedHashMap<>();
		GROUPS.forEach((group, names) -> {
			Map<String, List<Entry>> in = new LinkedHashMap<>();
			for (String name : names) {
				List<Entry> found = features.remove(name);
				if (found != null) {
					in.put(name, found);
				}
			}
			if (!in.isEmpty()) {
				out.put(group, in);
			}
		});
		if (!features.isEmpty()) {
			out.put(OTHER, features);
		}
		return out;
	}

	@Override
	protected void init() {
		rows.clear();
		buttons.clear();
		groupButtons.clear();
		keyButtons.clear();
		keys.clear();
		Map<String, Map<String, List<Entry>>> groups = sorted();
		if (!groups.containsKey(open)) {
			open = groups.isEmpty() ? null : groups.keySet().iterator().next();
		}
		int width = Math.min(this.width - 12, 460);
		left = (this.width - width) / 2;
		right = left + width;

		int y = TOP;
		for (String group : groups.keySet()) {
			Button b = Button.builder(Component.literal(group).withStyle(s -> group.equals(open) ? s.withColor(0xFFAA00) : s), btn -> {
				open = group;
				scroll = 0;
				rebuildWidgets();
			}).bounds(left, y, GROUP_W, 20).build();
			addRenderableWidget(b);
			groupButtons.put(group, b);
			y += 22;
		}

		for (KeyMapping key : this.minecraft.options.keyMappings) {
			if (key.getName().equals(MENU_KEY)) {
				addRenderableWidget(keys.add(key, "Menu key: ", left, this.height - 46, GROUP_W, BUTTON_H));
			}
		}
		addRenderableWidget(Button.builder(Component.literal("Edit HUD"), b -> this.minecraft.gui.setScreen(new Hud.MoveScreen(this)))
				.bounds(left, this.height - 67, GROUP_W, BUTTON_H)
				.tooltip(Tooltip.create(Component.literal("Move and resize every box on your screen at once"))).build());
		commandsButton = Button.builder(Component.literal("Commands"), b -> this.minecraft.gui.setScreen(new CommandsScreen(this)))
				.bounds(left, this.height - 25, GROUP_W, BUTTON_H).build();
		addRenderableWidget(commandsButton);

		Map<String, List<Entry>> features = groups.getOrDefault(open, Map.of());
		int fit = Math.max(1, (this.height - 4 - TOP) / ROW);
		if (features.size() > fit) {
			fit = Math.max(1, (this.height - 16 - TOP) / ROW); // room for "Scroll for more"
		}
		maxScroll = Math.max(0, features.size() - fit);
		scroll = Math.max(0, Math.min(scroll, maxScroll));
		int i = 0;
		for (var feature : features.entrySet()) {
			int at = i++ - scroll;
			if (at >= 0 && at < fit) {
				addRow(feature.getKey(), feature.getValue(), TOP + at * ROW);
			}
		}
	}

	/** Name, then from the right: ON/OFF, Settings (or one wide button like Open), and the feature's main key. */
	private void addRow(String name, List<Entry> entries, int y) {
		Entry toggle = entries.stream().filter(Entry::isSwitch).findFirst().orElse(null);
		rows.add(new Row(name, y, toggle));
		int by = y + (ROW - 2 - BUTTON_H) / 2;
		int x = right - 2;
		if (toggle != null) {
			x -= SWITCH_W;
			addButton(toggle, x, by, SWITCH_W);
			x -= GAP;
		}
		List<Entry> rest = new ArrayList<>(entries);
		rest.remove(toggle);
		int room = right - 2 - SWITCH_W - GAP - SETTINGS_W;
		for (int i = rest.size() - 1; i >= 0; i--) {
			int w = Math.max(30, (x - room - i * GAP) / (i + 1));
			x -= w;
			addButton(rest.get(i), x, by, w);
			x -= GAP;
		}
		List<KeyMapping> own = KeyButtons.of(name);
		if (!own.isEmpty()) {
			Button key = keys.add(own.get(0), "", room - GAP - KEY_W, by, KEY_W, BUTTON_H);
			addRenderableWidget(key);
			keyButtons.put(name, key);
		}
	}

	private void addButton(Entry e, int x, int y, int w) {
		Button b = Button.builder(message(e), btn -> {
			e.action().run();
			btn.setMessage(message(e));
		}).bounds(x, y, w, BUTTON_H).build();
		addRenderableWidget(b);
		buttons.add(Map.entry(b, e));
	}

	private static Component message(Entry e) {
		String text = e.text();
		return Component.literal(text).withStyle(s -> text.equals("ON") ? s.withColor(0x55FF55) : text.equals("OFF") ? s.withColor(0xAAAAAA) : s);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (maxScroll > 0) {
			int was = scroll;
			scroll = Math.max(0, Math.min(maxScroll, scroll - (int) Math.signum(scrollY)));
			if (scroll != was) {
				rebuildWidgets();
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		return keys.click(event) || super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		return keys.press(event) || super.keyPressed(event);
	}

	/** The bottom-left button that lists every command. */
	public Button commandsButton() {
		return commandsButton;
	}

	/** The button with this label for this feature, or null if it isn't in view. */
	public Button button(String section, String text) {
		for (var b : buttons) {
			if (b.getValue().section().equals(section) && b.getValue().text().equals(text)) {
				return b.getKey();
			}
		}
		return null;
	}

	/** The button that sets this feature's main key, or null if it isn't in view. */
	public Button keyButton(String section) {
		return keyButtons.get(section);
	}

	/** The button of the group this feature is in, or null. */
	public Button groupButton(String section) {
		for (var group : sorted().entrySet()) {
			if (group.getValue().containsKey(section)) {
				return groupButtons.get(group.getKey());
			}
		}
		return null;
	}

	/** Every button of every group as "Section|Label", in menu order. */
	public List<String> labels() {
		List<String> out = new ArrayList<>();
		sorted().values().forEach(features -> features.values().forEach(
				entries -> entries.forEach(e -> out.add(e.section() + "|" + e.text()))));
		return out;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractBackground(g, mouseX, mouseY, delta);
		Button current = groupButtons.get(open);
		if (current != null) {
			g.fill(left + GROUP_W + 2, current.getY(), left + GROUP_W + 4, current.getY() + 20, GOLD);
		}
		for (Row row : rows) {
			g.fill(left + GROUP_W + 6, row.y(), right, row.y() + ROW - 2, 0x90000000);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		for (var b : buttons) {
			b.getKey().setMessage(message(b.getValue()));
		}
		super.extractRenderState(g, mouseX, mouseY, delta);
		g.centeredText(this.font, TITLE, this.width / 2, 9, GOLD);
		for (Row row : rows) {
			boolean off = row.toggle() != null && row.toggle().text().equals("OFF");
			g.text(this.font, row.name(), left + GROUP_W + 12, row.y() + 6, off ? GRAY : WHITE, true);
		}
		if (scroll < maxScroll) {
			g.centeredText(this.font, "Scroll for more", (left + GROUP_W + 6 + right) / 2, this.height - 13, GRAY);
		}
		if (groupButtons.isEmpty()) {
			g.centeredText(this.font, "No features installed", this.width / 2, this.height / 2, GRAY);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
