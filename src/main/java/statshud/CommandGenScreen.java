package statshud;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

/**
 * An in-game command generator: pick everything from lists and buttons, see the
 * command build up live, then copy it, run it, or put it in the chat box.
 */
public class CommandGenScreen extends Screen {
	private static final int WHITE = 0xFFFFFFFF;
	private static final int GRAY = 0xFFAAAAAA;
	private static final int GOLD = 0xFFFFAA00;
	private static final int GREEN = 0xFF55FF55;
	private static final int RED = 0xFFFF5555;
	private static final int PANEL = 0xD0101010;
	private static final int BUTTON = 0xFF3A3A3A;
	private static final int BUTTON_HOVER = 0xFF5A5A5A;
	private static final int BUTTON_ACTIVE = 0xFF2E6B2E;
	private static final int BORDER = 0xFF707070;
	private static final int CHAT_LIMIT = 256;
	private static final int ROW = 17;
	private static final int LABEL_W = 74;

	private enum Kind {
		ITEM("Pick an item"), ITEM_OR_NONE("Pick a held item"), MOB("Pick a mob"), EFFECT("Pick an effect"),
		ATTRIBUTE("Pick an attribute"), ENCHANT("Pick an enchantment");

		final String title;

		Kind(String title) {
			this.title = title;
		}
	}

	private record Entry(String id, String name) {
	}

	/** Something drawn and clicked by this screen itself (buttons, toggles, pickers, cycles). */
	private abstract static class Control {
		int x;
		int y;
		int w;
		int h;

		Control(int x, int y, int w, int h) {
			this.x = x;
			this.y = y;
			this.w = w;
			this.h = h;
		}

		boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}

		abstract void draw(GuiGraphicsExtractor g, CommandGenScreen s, boolean hovered);

		abstract void click(CommandGenScreen s);
	}

	private static final class Btn extends Control {
		final Supplier<String> text;
		final Runnable action;
		final BooleanSupplier active;

		Btn(int x, int y, int w, int h, Supplier<String> text, BooleanSupplier active, Runnable action) {
			super(x, y, w, h);
			this.text = text;
			this.active = active;
			this.action = action;
		}

		@Override
		void draw(GuiGraphicsExtractor g, CommandGenScreen s, boolean hovered) {
			s.box(g, x, y, w, h, active.getAsBoolean() ? BUTTON_ACTIVE : hovered ? BUTTON_HOVER : BUTTON);
			s.centered(g, text.get(), x + w / 2, y + (h - 8) / 2, WHITE);
		}

		@Override
		void click(CommandGenScreen s) {
			action.run();
		}
	}

	private static final class Label extends Control {
		final String text;
		final int color;

		Label(int x, int y, String text, int color) {
			super(x, y, 0, 0);
			this.text = text;
			this.color = color;
		}

		@Override
		void draw(GuiGraphicsExtractor g, CommandGenScreen s, boolean hovered) {
			g.text(s.font, text, x, y, color, true);
		}

		@Override
		void click(CommandGenScreen s) {
		}
	}

	/** A clickable colour square. */
	private static final class Swatch extends Control {
		final int rgb;
		final BooleanSupplier selected;
		final Runnable action;

		Swatch(int x, int y, int rgb, BooleanSupplier selected, Runnable action) {
			super(x, y, 12, 12);
			this.rgb = rgb;
			this.selected = selected;
			this.action = action;
		}

		@Override
		void draw(GuiGraphicsExtractor g, CommandGenScreen s, boolean hovered) {
			g.fill(x - 1, y - 1, x + w + 1, y + h + 1, selected.getAsBoolean() ? 0xFFFFFFFF : hovered ? 0xFFAAAAAA : 0xFF000000);
			g.fill(x, y, x + w, y + h, 0xFF000000 | rgb);
		}

		@Override
		void click(CommandGenScreen s) {
			action.run();
		}
	}

	/** A button whose label is drawn in a text style, so you see exactly how the text will look. */
	private static final class StyleBtn extends Control {
		final Supplier<Component> text;
		final Runnable action;

		StyleBtn(int x, int y, int w, int h, Supplier<Component> text, Runnable action) {
			super(x, y, w, h);
			this.text = text;
			this.action = action;
		}

		@Override
		void draw(GuiGraphicsExtractor g, CommandGenScreen s, boolean hovered) {
			s.box(g, x, y, w, h, hovered ? 0xFF4A4A4A : 0xFF2A2A2A);
			Component label = text.get();
			int width = s.font.width(label);
			g.text(s.font, label, x + Math.max(4, (w - width) / 2), y + (h - 8) / 2, WHITE, true);
			g.text(s.font, "\u270e", x + w - 10, y + (h - 8) / 2, GRAY, true);
		}

		@Override
		void click(CommandGenScreen s) {
			action.run();
		}
	}

	private final List<Control> controls = new ArrayList<>();
	private final List<EditBox> boxes = new ArrayList<>();
	private String status = "";
	private int statusColor = GRAY;

	// Style editor overlay
	private TextStyle styling;
	private String stylingTitle;
	private Supplier<String> stylingSample;
	private final List<Control> styleControls = new ArrayList<>();
	private EditBox hexBox;
	private EditBox hexBox2;
	private boolean settingHex;

	// Picker overlay
	private Kind pickerKind;
	private Consumer<String> pickerResult;
	private EditBox pickerSearch;
	private List<Entry> pickerEntries = List.of();
	private List<Entry> pickerShown = List.of();
	private int pickerScroll;

	public CommandGenScreen() {
		super(Component.literal("Command generator"));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// ------------------------------------------------------------------ layout

	@Override
	protected void init() {
		controls.clear();
		boxes.clear();
		closePicker();
		closeStyle();

		// Tabs
		int tabX = 8;
		for (CommandGen.Tab tab : CommandGen.Tab.values()) {
			int w = this.font.width(tab.title) + 16;
			controls.add(new Btn(tabX, 6, w, 16, () -> tab.title, () -> CommandGen.tab == tab, () -> {
				CommandGen.tab = tab;
				status = "";
				rebuildWidgets();
			}));
			tabX += w + 4;
		}

		int left = 10;
		int right = this.width / 2 + 6;
		int colW = this.width / 2 - 16;
		int top = 32;
		switch (CommandGen.tab) {
			case GIVE -> layoutGive(left, right, colW, top);
			case SUMMON -> layoutSummon(left, right, colW, top);
			case EFFECT -> layoutEffect(left, colW, top);
			case ATTRIBUTE -> layoutAttribute(left, colW, top);
		}

		// Bottom buttons
		int by = this.height - 22;
		controls.add(new Btn(10, by, 70, 16, () -> "Copy", () -> false, this::copy));
		controls.add(new Btn(84, by, 70, 16, () -> "Run", () -> false, this::run));
		controls.add(new Btn(158, by, 90, 16, () -> "Put in chat", () -> false, this::putInChat));
		controls.add(new Btn(252, by, 70, 16, () -> "Close", () -> false, this::onClose));
	}

	private void layoutGive(int left, int right, int colW, int y) {
		text(left, y, colW, "Give to", () -> CommandGen.giveTarget, v -> CommandGen.giveTarget = v, "@p, @a, or a name");
		pick(left, y += ROW, colW, "Item", Kind.ITEM, () -> CommandGen.item, v -> CommandGen.item = v);
		text(left, y += ROW, colW, "Count", () -> CommandGen.count, v -> CommandGen.count = v, "1");
		text(left, y += ROW, colW, "Name", () -> CommandGen.itemName, v -> CommandGen.itemName = v, "(leave empty for normal)");
		style(left, y += ROW, colW, "Name style", CommandGen.ITEM_NAME_STYLE,
				() -> CommandGen.itemName.isBlank() ? "Example name" : CommandGen.itemName);
		text(left, y += ROW, colW, "Lore", () -> CommandGen.lore, v -> CommandGen.lore = v, "line 1 | line 2");
		style(left, y += ROW, colW, "Lore style", CommandGen.LORE_STYLE,
				() -> CommandGen.lore.isBlank() ? "Example lore" : CommandGen.lore.split("\\|")[0].strip());
		toggle(left, y += ROW, colW, "Unbreakable", () -> CommandGen.unbreakable,
				() -> CommandGen.unbreakable = !CommandGen.unbreakable);

		// Enchantments
		int ry = y = 32;
		controls.add(new Label(right, ry + 4, "Enchantments", GOLD));
		ry += ROW;
		int pickW = colW - 36 - 40;
		pickButton(right, ry, pickW, Kind.ENCHANT, () -> CommandGen.newEnchant, v -> CommandGen.newEnchant = v);
		box(right + pickW + 4, ry, 32, () -> CommandGen.newEnchantLevel, v -> CommandGen.newEnchantLevel = v, "lvl");
		controls.add(new Btn(right + pickW + 40, ry, 36, 15, () -> "+ Add", () -> false, () -> {
			CommandGen.addEnchant();
			rebuildWidgets();
		}));
		for (CommandGen.Enchant e : List.copyOf(CommandGen.ENCHANTS)) {
			ry += 12;
			controls.add(new Label(right + 4, ry + 3, displayName(Kind.ENCHANT, e.id()) + " " + e.level(), WHITE));
			controls.add(new Btn(right + colW - 14, ry + 1, 12, 11, () -> "x", () -> false, () -> {
				CommandGen.ENCHANTS.remove(e);
				rebuildWidgets();
			}));
		}

		// Attribute modifiers
		ry += ROW + 4;
		controls.add(new Label(right, ry + 4, "Attribute modifiers", GOLD));
		ry += ROW;
		pickButton(right, ry, colW, Kind.ATTRIBUTE, () -> CommandGen.newModAttribute, v -> CommandGen.newModAttribute = v);
		ry += ROW;
		box(right, ry, 44, () -> CommandGen.newModAmount, v -> CommandGen.newModAmount = v, "amount");
		cycleButton(right + 48, ry, colW - 48, CommandGen.OPERATION_NAMES, () -> CommandGen.newModOperation,
				v -> CommandGen.newModOperation = v);
		ry += ROW;
		cycleButton(right, ry, colW - 40, prefix("when in ", CommandGen.SLOTS), () -> CommandGen.newModSlot,
				v -> CommandGen.newModSlot = v);
		controls.add(new Btn(right + colW - 36, ry, 36, 15, () -> "+ Add", () -> false, () -> {
			CommandGen.addModifier();
			rebuildWidgets();
		}));
		for (CommandGen.Modifier m : List.copyOf(CommandGen.MODIFIERS)) {
			ry += 12;
			String amount = (m.amount() >= 0 ? "+" : "") + trimNumber(m.amount())
					+ (m.operation() == 0 ? "" : m.operation() == 1 ? " x base" : " x total");
			controls.add(new Label(right + 4, ry + 3,
					amount + " " + displayName(Kind.ATTRIBUTE, m.attribute()) + " (" + CommandGen.SLOTS[m.slot()] + ")", WHITE));
			controls.add(new Btn(right + colW - 14, ry + 1, 12, 11, () -> "x", () -> false, () -> {
				CommandGen.MODIFIERS.remove(m);
				rebuildWidgets();
			}));
		}
	}

	private void layoutSummon(int left, int right, int colW, int y) {
		pick(left, y, colW, "Mob", Kind.MOB, () -> CommandGen.mob, v -> CommandGen.mob = v);
		text(left, y += ROW, colW, "Position", () -> CommandGen.position, v -> CommandGen.position = v, "~ ~ ~ (where you stand)");
		text(left, y += ROW, colW, "Name", () -> CommandGen.mobName, v -> CommandGen.mobName = v, "(optional)");
		style(left, y += ROW, colW, "Name style", CommandGen.MOB_NAME_STYLE,
				() -> CommandGen.mobName.isBlank() ? "Example name" : CommandGen.mobName);
		toggle(left, y += ROW, colW, "Show name", () -> CommandGen.showName, () -> CommandGen.showName = !CommandGen.showName);
		text(left, y += ROW, colW, "Health", () -> CommandGen.health, v -> CommandGen.health = v, "(normal) e.g. 100");
		pick(left, y += ROW, colW, "Holding", Kind.ITEM_OR_NONE, () -> CommandGen.mainhand, v -> CommandGen.mainhand = v);

		int ry = 32;
		controls.add(new Label(right, ry + 4, "Options", GOLD));
		toggle(right, ry += ROW, colW, "No AI (stands still)", () -> CommandGen.noAi, () -> CommandGen.noAi = !CommandGen.noAi);
		toggle(right, ry += ROW, colW, "Glowing", () -> CommandGen.glowing, () -> CommandGen.glowing = !CommandGen.glowing);
		toggle(right, ry += ROW, colW, "Never despawns", () -> CommandGen.persistent,
				() -> CommandGen.persistent = !CommandGen.persistent);
		toggle(right, ry += ROW, colW, "Silent", () -> CommandGen.silent, () -> CommandGen.silent = !CommandGen.silent);
		toggle(right, ry += ROW, colW, "Invulnerable", () -> CommandGen.invulnerable,
				() -> CommandGen.invulnerable = !CommandGen.invulnerable);
	}

	private void layoutEffect(int left, int colW, int y) {
		text(left, y, colW, "Target", () -> CommandGen.effectTarget, v -> CommandGen.effectTarget = v, "@p");
		pick(left, y += ROW, colW, "Effect", Kind.EFFECT, () -> CommandGen.effect, v -> CommandGen.effect = v);
		toggle(left, y += ROW, colW, "Remove it instead", () -> CommandGen.clearEffect,
				() -> CommandGen.clearEffect = !CommandGen.clearEffect);
		if (!CommandGen.clearEffect) {
			text(left, y += ROW, colW, "Seconds", () -> CommandGen.seconds, v -> CommandGen.seconds = v, "30");
			toggle(left, y += ROW, colW, "Forever", () -> CommandGen.infinite, () -> CommandGen.infinite = !CommandGen.infinite);
			text(left, y += ROW, colW, "Level", () -> CommandGen.effectLevel, v -> CommandGen.effectLevel = v, "1");
			toggle(left, y += ROW, colW, "Hide particles", () -> CommandGen.hideParticles,
					() -> CommandGen.hideParticles = !CommandGen.hideParticles);
		}
	}

	private void layoutAttribute(int left, int colW, int y) {
		text(left, y, colW, "Target", () -> CommandGen.attributeTarget, v -> CommandGen.attributeTarget = v, "@p");
		pick(left, y += ROW, colW, "Attribute", Kind.ATTRIBUTE, () -> CommandGen.attribute, v -> CommandGen.attribute = v);
		cycle(left, y += ROW, colW, "Action",
				new String[] {"set base value", "show base value", "reset to default", "show total value"},
				() -> CommandGen.attributeMode, v -> {
					CommandGen.attributeMode = v;
					rebuildWidgets();
				});
		if (CommandGen.attributeMode == 0) {
			text(left, y += ROW, colW, "Value", () -> CommandGen.attributeValue, v -> CommandGen.attributeValue = v, "1");
		}
	}

	// ------------------------------------------------------------------ form helpers

	private void label(int x, int y, String text) {
		controls.add(new Label(x, y + 4, text, GRAY));
	}

	private void text(int x, int y, int w, String label, Supplier<String> get, Consumer<String> set, String hint) {
		label(x, y, label);
		box(x + LABEL_W, y, w - LABEL_W, get, set, hint);
	}

	private void box(int x, int y, int w, Supplier<String> get, Consumer<String> set, String hint) {
		EditBox box = new EditBox(this.font, x, y, w, 15, Component.literal(hint));
		box.setMaxLength(512);
		box.setValue(get.get());
		box.setHint(Component.literal(hint).withStyle(s -> s.withColor(0x707070)));
		box.setResponder(set);
		addRenderableWidget(box);
		boxes.add(box);
	}

	private void pick(int x, int y, int w, String label, Kind kind, Supplier<String> get, Consumer<String> set) {
		label(x, y, label);
		pickButton(x + LABEL_W, y, w - LABEL_W, kind, get, set);
	}

	private void pickButton(int x, int y, int w, Kind kind, Supplier<String> get, Consumer<String> set) {
		controls.add(new Btn(x, y, w, 15, () -> {
			String id = get.get();
			String shown = id.isBlank() ? "(nothing)" : displayName(kind, id);
			return fit(shown + "  ▼", w - 6);
		}, () -> false, () -> openPicker(kind, set)));
	}

	private void cycle(int x, int y, int w, String label, String[] options, IntSupplier get, IntConsumer set) {
		label(x, y, label);
		cycleButton(x + LABEL_W, y, w - LABEL_W, options, get, set);
	}

	private void cycleButton(int x, int y, int w, String[] options, IntSupplier get, IntConsumer set) {
		controls.add(new Btn(x, y, w, 15, () -> fit("◀ " + options[get.getAsInt()] + " ▶", w - 6), () -> false,
				() -> set.accept((get.getAsInt() + 1) % options.length)));
	}

	private void toggle(int x, int y, int w, String label, BooleanSupplier get, Runnable flip) {
		controls.add(new Btn(x, y, w, 15, () -> (get.getAsBoolean() ? "[x] " : "[  ] ") + label, get, () -> {
			flip.run();
			if (CommandGen.tab == CommandGen.Tab.EFFECT) {
				rebuildWidgets(); // "Remove it instead" changes which fields are shown
			}
		}));
	}

	private void style(int x, int y, int w, String label, TextStyle style, Supplier<String> sample) {
		label(x, y, label);
		controls.add(new StyleBtn(x + LABEL_W, y, w - LABEL_W, 15, () -> style.preview(sample.get()),
				() -> openStyle(label, style, sample)));
	}

	private static String[] prefix(String prefix, String[] values) {
		String[] out = new String[values.length];
		for (int i = 0; i < values.length; i++) {
			out[i] = prefix + values[i];
		}
		return out;
	}

	// ------------------------------------------------------------------ actions

	private void copy() {
		String command = "/" + CommandGen.build();
		Minecraft.getInstance().keyboardHandler.setClipboard(command);
		setStatus("Copied " + command.length() + " characters. Paste with Ctrl+V.", GREEN);
	}

	private void run() {
		String command = CommandGen.build();
		if (command.length() + 1 > CHAT_LIMIT) {
			setStatus("Too long to run from chat (" + (command.length() + 1) + "/" + CHAT_LIMIT
					+ "). Copy it into a command block instead.", RED);
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		if (!canUse(command)) {
			setStatus("You don't have permission for /" + command.split(" ")[0] + " here. Copy it for someone who does.", RED);
			return;
		}
		mc.player.connection.sendCommand(command);
		setStatus("Sent.", GREEN);
	}

	/** The server only tells the client about commands it is allowed to use. */
	private static boolean canUse(String command) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.getConnection() == null) {
			return false;
		}
		//? if >=26.4 {
		/*// The command tree moved into a SuggestionBox whose dispatcher isn't public.
		try {
			var field = net.minecraft.commands.CommandBox.class.getDeclaredField("dispatcher");
			field.setAccessible(true);
			var dispatcher = (com.mojang.brigadier.CommandDispatcher<?>) field.get(mc.getConnection().commandSuggestions());
			return dispatcher.getRoot().getChild(command.split(" ")[0]) != null;
		} catch (ReflectiveOperationException e) {
			return true;
		}
		*///?} else {
		return mc.getConnection().getCommands().getRoot().getChild(command.split(" ")[0]) != null;
		//?}
	}

	private void putInChat() {
		String command = "/" + CommandGen.build();
		if (command.length() > CHAT_LIMIT) {
			setStatus("Too long for the chat box (" + command.length() + "/" + CHAT_LIMIT + "). Use Copy instead.", RED);
			return;
		}
		Minecraft.getInstance().gui.setScreen(new ChatScreen(command, false));
	}

	private void setStatus(String text, int color) {
		status = text;
		statusColor = color;
	}

	// ------------------------------------------------------------------ style editor

	/** x, y, width, height of the style editor panel. */
	private int[] stylePanel() {
		int w = Math.min(330, this.width - 20);
		int h = Math.min(190, this.height - 30);
		return new int[] {(this.width - w) / 2, (this.height - h) / 2, w, h};
	}

	private void openStyle(String title, TextStyle style, Supplier<String> sample) {
		styling = style;
		stylingTitle = title;
		stylingSample = sample;
		for (EditBox box : boxes) {
			box.visible = false;
		}
		styleControls.clear();
		int[] p = stylePanel();
		int x = p[0] + 8;
		int y = p[1] + 22;

		styleControls.add(new Label(x, y + 2, "Colour", GRAY));
		y = swatchRow(x + 52, y, () -> style.color, v -> style.color = v);
		hexBox = hexBox(x + 52, y, () -> style.color, v -> style.color = v);

		y += 22;
		styleControls.add(new Btn(x, y, 46, 15, () -> (style.gradient ? "[x]" : "[  ]") + " Fade", () -> style.gradient,
				() -> style.gradient = !style.gradient));
		y = swatchRow(x + 52, y + 1, () -> style.color2, v -> style.color2 = v);
		hexBox2 = hexBox(x + 52, y, () -> style.color2, v -> style.color2 = v);

		y += 24;
		String[] names = {"Bold", "Italic", "Underline", "Strike", "Magic"};
		int bw = (p[2] - 16 - 4 * 4) / 5;
		for (int i = 0; i < names.length; i++) {
			int flag = i;
			BooleanSupplier on = () -> switch (flag) {
				case 0 -> style.bold;
				case 1 -> style.italic;
				case 2 -> style.underlined;
				case 3 -> style.strikethrough;
				default -> style.obfuscated;
			};
			styleControls.add(new Btn(x + i * (bw + 4), y, bw, 15, () -> names[flag], on, () -> {
				switch (flag) {
					case 0 -> style.bold = !style.bold;
					case 1 -> style.italic = !style.italic;
					case 2 -> style.underlined = !style.underlined;
					case 3 -> style.strikethrough = !style.strikethrough;
					default -> style.obfuscated = !style.obfuscated;
				}
			}));
		}

		y += 19;
		styleControls.add(new Label(x, y + 4, "Font", GRAY));
		styleControls.add(new Btn(x + 52, y, p[2] - 68, 15,
				() -> "\u25c0 " + TextStyle.FONT_NAMES[style.font] + " \u25b6", () -> false,
				() -> style.font = (style.font + 1) % TextStyle.FONTS.length));

		styleControls.add(new Btn(p[0] + p[2] - 128, p[1] + p[3] - 20, 58, 15, () -> "Reset", () -> false,
				() -> {
					style.copyFrom(new TextStyle(style == CommandGen.LORE_STYLE ? "gray" : "white"));
					settingHex = true;
					hexBox.setValue("");
					hexBox2.setValue("");
					settingHex = false;
				}));
		styleControls.add(new Btn(p[0] + p[2] - 66, p[1] + p[3] - 20, 58, 15, () -> "Done", () -> false, this::closeStyle));
	}

	/** 16 named-colour swatches in two rows; returns the y for the next row. */
	private int swatchRow(int x, int y, Supplier<String> get, Consumer<String> set) {
		for (int i = 0; i < TextStyle.NAMED.length; i++) {
			String name = TextStyle.NAMED[i];
			int sx = x + (i % 8) * 15;
			int sy = y + (i / 8) * 15;
			styleControls.add(new Swatch(sx, sy, TextStyle.NAMED_RGB[i], () -> get.get().equals(name), () -> {
				set.accept(name);
				// A named colour was picked, so clear the matching hex box.
				settingHex = true;
				hexBox.setValue(TextStyle.isHex(styling.color) ? styling.color : "");
				hexBox2.setValue(TextStyle.isHex(styling.color2) ? styling.color2 : "");
				settingHex = false;
			}));
		}
		return y + 2 * 15 - 15;
	}

	/** A box for any colour as #RRGGBB, next to the swatches. */
	private EditBox hexBox(int x, int y, Supplier<String> get, Consumer<String> set) {
		EditBox box = new EditBox(this.font, x + 8 * 15 + 6, y, 64, 15, Component.literal("hex"));
		box.setMaxLength(7);
		box.setValue(TextStyle.isHex(get.get()) ? get.get() : "");
		box.setHint(Component.literal("#RRGGBB").withStyle(st -> st.withColor(0x707070)));
		box.setResponder(v -> {
			String hex = v.startsWith("#") ? v : "#" + v;
			if (!settingHex && TextStyle.isHex(hex)) {
				set.accept(hex.toUpperCase(Locale.ROOT));
			}
		});
		addRenderableWidget(box);
		return box;
	}

	private void closeStyle() {
		if (hexBox != null) {
			removeWidget(hexBox);
			removeWidget(hexBox2);
			hexBox = null;
			hexBox2 = null;
		}
		boolean wasOpen = styling != null;
		styling = null;
		styleControls.clear();
		for (EditBox box : boxes) {
			box.visible = true;
		}
		if (wasOpen) {
			rebuildWidgets(); // refresh the style buttons
		}
	}

	private void drawStyleEditor(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int[] p = stylePanel();
		g.fill(0, 0, this.width, this.height, 0x80000000);
		g.fill(p[0], p[1], p[0] + p[2], p[1] + p[3], 0xF0181818);
		g.fill(p[0], p[1], p[0] + p[2], p[1] + 1, BORDER);
		g.text(this.font, stylingTitle + "   Esc or Done to finish", p[0] + 8, p[1] + 7, GOLD, true);
		for (Control control : styleControls) {
			control.draw(g, this, control.w > 0 && control.contains(mouseX, mouseY));
		}
		// Preview on a dark and a light background, like chat and a tooltip.
		int py = p[1] + p[3] - 44;
		Component preview = styling.preview(stylingSample.get());
		g.text(this.font, "Preview:", p[0] + 8, py + 6, GRAY, true);
		g.fill(p[0] + 56, py, p[0] + p[2] - 8, py + 20, 0xFF000000);
		g.text(this.font, preview, p[0] + 62, py + 6, WHITE, true);
		g.text(this.font, fit(styling.summary(), p[2] - 150), p[0] + 8, p[1] + p[3] - 16, GRAY, true);
	}

	// ------------------------------------------------------------------ picker

	private void openPicker(Kind kind, Consumer<String> result) {
		pickerKind = kind;
		pickerResult = result;
		pickerEntries = entries(kind);
		pickerScroll = 0;
		for (EditBox box : boxes) {
			box.visible = false;
		}
		int[] p = pickerPanel();
		pickerSearch = new EditBox(this.font, p[0] + 6, p[1] + 18, p[2] - 12, 15, Component.literal("Search"));
		pickerSearch.setHint(Component.literal("Type to search...").withStyle(s -> s.withColor(0x707070)));
		pickerSearch.setResponder(v -> filterPicker());
		addRenderableWidget(pickerSearch);
		setFocused(pickerSearch);
		filterPicker();
	}

	private void closePicker() {
		if (pickerSearch != null) {
			removeWidget(pickerSearch);
			pickerSearch = null;
		}
		pickerKind = null;
		for (EditBox box : boxes) {
			box.visible = true;
		}
	}

	private void choose(Entry entry) {
		pickerResult.accept(entry.id());
		closePicker();
		rebuildWidgets();
	}

	private void filterPicker() {
		String query = pickerSearch == null ? "" : pickerSearch.getValue().toLowerCase(Locale.ROOT).strip();
		List<Entry> shown = new ArrayList<>();
		for (Entry entry : pickerEntries) {
			if (query.isEmpty() || entry.id().toLowerCase(Locale.ROOT).contains(query)
					|| entry.name().toLowerCase(Locale.ROOT).contains(query)) {
				shown.add(entry);
			}
		}
		// Best matches first: exact name, then names starting with the search, then the rest.
		shown.sort(Comparator.comparingInt((Entry e) -> {
			String name = e.name().toLowerCase(Locale.ROOT);
			String path = e.id().contains(":") ? e.id().substring(e.id().indexOf(':') + 1) : e.id();
			if (query.isEmpty()) {
				return 0;
			}
			if (name.equals(query) || path.equals(query.replace(' ', '_'))) {
				return 0;
			}
			return name.startsWith(query) || path.startsWith(query.replace(' ', '_')) ? 1 : 2;
		}));
		pickerShown = shown;
		pickerScroll = 0;
	}

	/** x, y, width, height of the picker panel. */
	private int[] pickerPanel() {
		int w = Math.min(320, this.width - 40);
		int h = this.height - 40;
		return new int[] {(this.width - w) / 2, 20, w, h};
	}

	private int pickerRowsTop() {
		return pickerPanel()[1] + 38;
	}

	private int pickerVisibleRows() {
		int[] p = pickerPanel();
		return Math.max(1, (p[1] + p[3] - 6 - pickerRowsTop()) / 11);
	}

	/** Everything that can be picked, with readable names, sorted by name. */
	private static List<Entry> entries(Kind kind) {
		List<Entry> list = new ArrayList<>();
		Minecraft mc = Minecraft.getInstance();
		switch (kind) {
			case ITEM, ITEM_OR_NONE -> {
				if (kind == Kind.ITEM_OR_NONE) {
					list.add(new Entry("", "(nothing)"));
				}
				for (Identifier id : BuiltInRegistries.ITEM.keySet()) {
					if (!id.getPath().equals("air")) {
						list.add(new Entry(id.toString(), displayName(Kind.ITEM, id.toString())));
					}
				}
			}
			case MOB -> BuiltInRegistries.ENTITY_TYPE.keySet()
					.forEach(id -> list.add(new Entry(id.toString(), displayName(kind, id.toString()))));
			case EFFECT -> BuiltInRegistries.MOB_EFFECT.keySet()
					.forEach(id -> list.add(new Entry(id.toString(), displayName(kind, id.toString()))));
			case ATTRIBUTE -> BuiltInRegistries.ATTRIBUTE.keySet()
					.forEach(id -> list.add(new Entry(id.toString(), displayName(kind, id.toString()))));
			case ENCHANT -> {
				// Enchantments come from the server, so custom ones from datapacks show up too.
				if (mc.level != null) {
					mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).keySet()
							.forEach(id -> list.add(new Entry(id.toString(), displayName(kind, id.toString()))));
				}
			}
		}
		list.sort(Comparator.comparing((Entry e) -> !e.id().isEmpty()).thenComparing(e -> e.name().toLowerCase(Locale.ROOT)));
		return list;
	}

	/** A readable name for a registry id, falling back to the id itself. */
	static String displayName(Kind kind, String id) {
		Identifier key = Identifier.tryParse(id);
		if (key == null) {
			return id;
		}
		try {
			return switch (kind) {
				case ITEM, ITEM_OR_NONE -> BuiltInRegistries.ITEM.getOptional(key)
						.map(i -> Component.translatable(i.getDescriptionId()).getString()).orElse(id);
				case MOB -> BuiltInRegistries.ENTITY_TYPE.getOptional(key).map(t -> t.getDescription().getString()).orElse(id);
				case EFFECT -> BuiltInRegistries.MOB_EFFECT.getOptional(key).map(e -> e.getDisplayName().getString()).orElse(id);
				case ATTRIBUTE -> BuiltInRegistries.ATTRIBUTE.getOptional(key)
						.map(a -> Component.translatable(a.getDescriptionId()).getString()).orElse(id);
				case ENCHANT -> {
					Minecraft mc = Minecraft.getInstance();
					yield mc.level == null ? id
							: mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOptional(key)
									.map(e -> e.description().getString()).orElse(id);
				}
			};
		} catch (RuntimeException e) {
			return id;
		}
	}

	// ------------------------------------------------------------------ input

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x();
		double my = event.y();
		if (styling != null) {
			int[] p = stylePanel();
			for (EditBox box : new EditBox[] {hexBox, hexBox2}) {
				if (box.isMouseOver(mx, my)) {
					setFocused(box);
					return true;
				}
			}
			for (Control control : List.copyOf(styleControls)) {
				if (control.w > 0 && control.contains(mx, my)) {
					setFocused(null);
					control.click(this);
					return true;
				}
			}
			if (mx < p[0] || mx > p[0] + p[2] || my < p[1] || my > p[1] + p[3]) {
				closeStyle();
			}
			return true;
		}
		if (pickerKind != null) {
			int[] p = pickerPanel();
			if (pickerSearch.isMouseOver(mx, my)) {
				setFocused(pickerSearch);
				return true;
			}
			if (mx < p[0] || mx > p[0] + p[2] || my < p[1] || my > p[1] + p[3]) {
				closePicker();
				return true;
			}
			int index = (int) ((my - pickerRowsTop()) / 11);
			if (my >= pickerRowsTop() && index < pickerVisibleRows() && pickerScroll + index < pickerShown.size()) {
				choose(pickerShown.get(pickerScroll + index));
			}
			return true;
		}
		for (Control control : List.copyOf(controls)) {
			if (control.w > 0 && control.contains(mx, my)) {
				setFocused(null);
				control.click(this);
				return true;
			}
		}
		for (EditBox box : boxes) {
			if (box.isMouseOver(mx, my)) {
				setFocused(box);
				return true;
			}
		}
		setFocused(null);
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (pickerKind != null) {
			pickerScroll = Math.clamp(pickerScroll - (int) Math.signum(scrollY) * 3, 0,
					Math.max(0, pickerShown.size() - pickerVisibleRows()));
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (styling != null && event.key() == InputConstants.KEY_ESCAPE) {
			closeStyle();
			return true;
		}
		if (pickerKind != null) {
			if (event.key() == InputConstants.KEY_ESCAPE) { // Escape closes the picker, not the whole screen
				closePicker();
				return true;
			}
			if ((event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)
					&& !pickerShown.isEmpty()) { // Enter picks the best match
				choose(pickerShown.get(0));
				return true;
			}
		}
		return super.keyPressed(event);
	}

	// ------------------------------------------------------------------ drawing

	/** Everything except the text boxes is drawn here, so the text boxes draw on top. */
	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractBackground(g, mouseX, mouseY, delta);
		g.fill(4, 2, this.width - 4, this.height - 2, PANEL);
		g.fill(this.width / 2, 30, this.width / 2 + 1, this.height - 66, 0x40FFFFFF);

		boolean picking = pickerKind != null || styling != null;
		for (Control control : controls) {
			control.draw(g, this, !picking && control.w > 0 && control.contains(mouseX, mouseY));
		}

		// Live preview of the command
		String command = "/" + CommandGen.build();
		int py = this.height - 62;
		g.fill(8, py - 3, this.width - 8, this.height - 26, 0xFF000000);
		boolean tooLong = command.length() > CHAT_LIMIT;
		g.text(this.font, "Command (" + command.length() + " characters" + (tooLong ? ", too long for chat - use Copy" : "")
				+ "):", 12, py, tooLong ? GOLD : GRAY, true);
		List<FormattedCharSequence> lines = this.font.split(Component.literal(command), this.width - 24);
		for (int i = 0; i < Math.min(2, lines.size()); i++) {
			g.text(this.font, lines.get(i), 12, py + 11 + i * 10, WHITE, true);
		}
		if (lines.size() > 2) {
			g.text(this.font, "... (" + (lines.size() - 2) + " more lines)", 12, py + 31, GRAY, true);
		}
		if (!status.isEmpty()) {
			g.text(this.font, fit(status, this.width - 340), 330, this.height - 18, statusColor, true);
		}

		if (pickerKind != null) {
			drawPicker(g, mouseX, mouseY);
		}
		if (styling != null) {
			drawStyleEditor(g, mouseX, mouseY);
		}
	}

	private void drawPicker(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int[] p = pickerPanel();
		g.fill(0, 0, this.width, this.height, 0x80000000);
		g.fill(p[0], p[1], p[0] + p[2], p[1] + p[3], 0xF0181818);
		g.fill(p[0], p[1], p[0] + p[2], p[1] + 1, BORDER);
		g.text(this.font, pickerKind.title + "  (" + pickerShown.size() + ")   Esc to cancel", p[0] + 6, p[1] + 5, GOLD, true);
		int top = pickerRowsTop();
		int rows = pickerVisibleRows();
		for (int i = 0; i < rows && pickerScroll + i < pickerShown.size(); i++) {
			Entry entry = pickerShown.get(pickerScroll + i);
			int y = top + i * 11;
			boolean hovered = mouseX >= p[0] && mouseX < p[0] + p[2] && mouseY >= y && mouseY < y + 11;
			if (hovered) {
				g.fill(p[0] + 2, y - 1, p[0] + p[2] - 2, y + 10, 0x40FFFFFF);
			}
			g.text(this.font, fit(entry.name(), p[2] / 2), p[0] + 8, y, WHITE, true);
			g.text(this.font, fit(entry.id(), p[2] / 2 - 16), p[0] + p[2] / 2 + 8, y, GRAY, true);
		}
		if (pickerShown.isEmpty()) {
			g.text(this.font, "Nothing matches", p[0] + 8, top, GRAY, true);
		}
	}

	void box(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		g.fill(x, y, x + w, y + h, BORDER);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, color);
	}

	void centered(GuiGraphicsExtractor g, String text, int cx, int y, int color) {
		g.text(this.font, text, cx - this.font.width(text) / 2, y, color, true);
	}

	private String fit(String text, int maxWidth) {
		if (this.font.width(text) <= maxWidth) {
			return text;
		}
		return this.font.plainSubstrByWidth(text, Math.max(0, maxWidth - this.font.width("..."))) + "...";
	}

	private static String trimNumber(double value) {
		return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
	}
}
