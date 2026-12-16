package datainspect;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Data Inspector options. Changes apply and save right away. */
public class SettingsScreen extends Screen {
	private static final int GOLD = 0xFFFFAA00;
	private static final int GRAY = 0xFFAAAAAA;
	private static final int BUTTON_W = 170;
	private static final int ROW = 21;
	private static final int TOP = 34;
	private static final String EXAMPLE = "{id:\"minecraft:stick\",count:1b,components:{\"minecraft:enchantment_glint_override\":true}}";

	private final Screen parent;

	public SettingsScreen(Screen parent) {
		super(Component.literal("Data Inspector"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		int left = this.width / 2 - BUTTON_W - 6;
		int right = this.width / 2 + 6;

		int y = TOP;
		toggle(left, y, "Item data in tooltips", "Show the item's data under its tooltip", st -> st.itemTooltip, (st, v) -> st.itemTooltip = v);
		toggle(left, y += ROW, "Only while Shift", "Show it only while you hold Shift", st -> st.shiftOnly, (st, v) -> st.shiftOnly = v);
		toggle(left, y += ROW, "Hint line", "Without Shift, a gray line reminds you of the keys", st -> st.hint, (st, v) -> st.hint = v);
		cycle(left, y += ROW, st -> "Layout: " + (st.multiLine ? "Multi-line" : "Single line"),
				"Indented over many lines, or compact like the game writes it", st -> st.multiLine = !st.multiLine);
		cycle(left, y += ROW, st -> "Indent: " + st.indent + " spaces", "Spaces per level in multi-line layout",
				st -> st.indent = st.indent >= 4 ? 1 : st.indent + 1);
		cycle(left, y += ROW, st -> "Show: " + st.show.label, "Everything (id, count, components) or only what differs from a plain item",
				st -> st.show = Settings.Show.values()[(st.show.ordinal() + 1) % Settings.Show.values().length]);
		cycle(left, y += ROW, st -> "Max lines: " + limit(st.maxLines), "Longer data is cut in the tooltip (copying always gets all of it)",
				st -> st.maxLines = Settings.next(Settings.MAX_LINES, st.maxLines));
		cycle(left, y += ROW, st -> "Line width: " + limit(st.maxWidth), "Longer rows wrap at this many characters",
				st -> st.maxWidth = Settings.next(Settings.MAX_WIDTH, st.maxWidth));
		cycle(left, y += ROW, st -> "Max characters: " + limit(st.maxChars), "Cut the tooltip after this many characters",
				st -> st.maxChars = Settings.next(Settings.MAX_CHARS, st.maxChars));

		y = TOP;
		toggle(right, y, "Ctrl+Shift+C copies", "Copy the data of the item under your mouse", st -> st.copy, (st, v) -> st.copy = v);
		cycle(right, y += ROW, st -> "Copy as: " + st.copyAs.label,
				"SNBT, a /give command that makes the same item, or the item with its components (for /give, /item, /clear)",
				st -> st.copyAs = Settings.CopyAs.values()[(st.copyAs.ordinal() + 1) % Settings.CopyAs.values().length]);
		toggle(right, y += ROW, "Copy message", "Say so above the hotbar and in the tooltip after copying", st -> st.copyMessage,
				(st, v) -> st.copyMessage = v);
		toggle(right, y += ROW, "Copy sound", "Play a small sound after copying (only you hear it)", st -> st.copySound,
				(st, v) -> st.copySound = v);
		toggle(right, y += ROW, "Entity overlay", "Show the data of the entity you look at (or lock) on the right of the screen",
				st -> st.entityOverlay, (st, v) -> st.entityOverlay = v);
		cycle(right, y += ROW, st -> "Overlay lines: " + st.overlayLines, "How many rows the entity overlay shows",
				st -> st.overlayLines = Settings.next(Settings.OVERLAY_LINES, st.overlayLines));
		cycle(right, y += ROW, st -> "Colors: " + st.theme.label, "Color set; any #RRGGBB can be set in config/datainspect.json",
				st -> st.useTheme(Settings.Theme.values()[(st.theme.ordinal() + 1) % Settings.Theme.values().length]));

		int half = (BUTTON_W - 4) / 2;
		addRenderableWidget(Button.builder(Component.literal("Keys..."), b -> this.minecraft.gui.setScreen(new KeysScreen(this)))
				.bounds(right, y + ROW + 6, half, 20)
				.tooltip(Tooltip.create(Component.literal("Set a key for each part"))).build());
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(right + half + 4, y + ROW + 6, half, 20).build());
	}

	private static String limit(int value) {
		return value <= 0 ? "no limit" : String.valueOf(value);
	}

	private interface Setter {
		void set(Settings settings, boolean value);
	}

	private void toggle(int x, int y, String label, String tip, Function<Settings, Boolean> get, Setter set) {
		cycle(x, y, st -> label + ": " + (get.apply(st) ? "ON" : "OFF"), tip, st -> set.set(st, !get.apply(st)));
	}

	private void cycle(int x, int y, Function<Settings, String> text, String tip, Consumer<Settings> change) {
		addRenderableWidget(Button.builder(Component.literal(text.apply(Settings.get())), b -> {
			Settings st = Settings.get();
			change.accept(st);
			st.save();
			b.setMessage(Component.literal(text.apply(st)));
		}).bounds(x, y, BUTTON_W, 20).tooltip(Tooltip.create(Component.literal(tip))).build());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		g.centeredText(this.font, "Data Inspector", this.width / 2, 8, GOLD);
		g.centeredText(this.font, "Item tooltips", this.width / 2 - BUTTON_W / 2 - 6, 22, GRAY);
		g.centeredText(this.font, "Copying, entities, colors", this.width / 2 + BUTTON_W / 2 + 6, 22, GRAY);

		// Example in the current colors, under the right column.
		Settings s = Settings.get();
		int x = this.width / 2 + 6;
		int y = TOP + ROW * 8 + 12;
		List<Snbt.Line> lines = Snbt.format(EXAMPLE, new Snbt.Layout(false, s.indent, 30, 4, 0));
		for (Snbt.Line line : lines) {
			if (y + 10 > this.height) {
				break;
			}
			int lx = x;
			for (Snbt.Seg seg : line.segs()) {
				g.text(this.font, seg.text(), lx, y, 0xFF000000 | s.color(seg.kind()), true);
				lx += this.font.width(seg.text());
			}
			y += 10;
		}
	}

	@Override
	public void onClose() {
		Settings.get().save();
		this.minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
