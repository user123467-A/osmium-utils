package damagepreview;

import osmiumutils.common.KeyButtons;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Picks which lines the damage preview shows and how it finds a target. Changes apply and save right away. */
public class SettingsScreen extends Screen {
	private static final int GOLD = 0xFFFFAA00;
	private static final int GRAY = 0xFFAAAAAA;
	private static final int BUTTON_W = 170;
	private static final int ROW = 22;
	private static final int TOP = 34;

	/** An example target used to show what the preview will look like. */
	private static final DamageCalc.Result EXAMPLE = new DamageCalc.Result(6.4, 9.6, 3.1, 0.62f, false, 20, true, true, 20, 12.5);

	private final Screen parent;
	private final KeyButtons keys = new KeyButtons();

	public SettingsScreen(Screen parent) {
		super(Component.literal("Damage Preview"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		keys.clear();
		int left = this.width / 2 - BUTTON_W - 6;
		int right = this.width / 2 + 6;
		int top = TOP;

		int y = top;
		toggle(left, y, "Hit damage", "Damage of a normal full-charge hit", st -> st.showHit, (st, v) -> st.showHit = v);
		toggle(left, y += ROW, "Crit damage", "Damage of a full-charge critical hit", st -> st.showCrit, (st, v) -> st.showCrit = v);
		toggle(left, y += ROW, "Hits to kill", "How many of those hits it takes to kill them", st -> st.showHitsToKill,
				(st, v) -> st.showHitsToKill = v);
		toggle(left, y += ROW, "Regen worst case", "Players only: hits to kill if they heal from full saturation",
				st -> st.showRegen, (st, v) -> st.showRegen = v);
		toggle(left, y += ROW, "Swing charge", "Damage if you swung right now, while your swing is still charging",
				st -> st.showNow, (st, v) -> st.showNow = v);
		toggle(left, y += ROW, "Crit ready", "Says so when a hit right now would be a crit", st -> st.showCritReady,
				(st, v) -> st.showCritReady = v);
		toggle(left, y += ROW, "Health", "Their health plus absorption hearts", st -> st.showHp, (st, v) -> st.showHp = v);
		toggle(left, y += ROW, "Shield warning", "Warns when they hold a shield up toward you", st -> st.showShield,
				(st, v) -> st.showShield = v);

		y = top;
		toggle(right, y, "Damage preview", "Turns the whole thing on or off", st -> st.enabled,
				(st, v) -> st.enabled = v);
		cycle(right, y += ROW, st -> "Aim: " + st.aim.label,
				"How far from your crosshair someone can be and still get the preview",
				st -> st.aim = Settings.Aim.values()[(st.aim.ordinal() + 1) % Settings.Aim.values().length]);
		cycle(right, y += ROW, st -> "Show on: " + st.targets.label, "Who gets the preview",
				st -> st.targets = Settings.Targets.values()[(st.targets.ordinal() + 1) % Settings.Targets.values().length]);
		cycle(right, y += ROW, st -> "Keep after looking away: " + seconds(st.lingerSeconds),
				"How long it stays up after they leave your view", Settings::nextLinger);
		cycle(right, y += ROW, st -> "Text size: " + st.size.label, "Size of the text above their head",
				st -> st.size = Settings.Size.values()[(st.size.ordinal() + 1) % Settings.Size.values().length]);
		int half = (BUTTON_W - 4) / 2;
		y += ROW;
		int x = right;
		for (var key : KeyButtons.of("Damage Preview")) {
			addRenderableWidget(keys.addShort(key, x, y, half, 20));
			x += half + 4;
		}
		y += ROW;
		addRenderableWidget(Button.builder(Component.literal("Colors..."), b -> this.minecraft.gui.setScreen(new ColorsScreen(this)))
				.bounds(right, y, half, 20)
				.tooltip(Tooltip.create(Component.literal("The color of each line of text"))).build());
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(right + half + 4, y, half, 20).build());
	}

	private static String seconds(float s) {
		if (s <= 0) {
			return "off";
		}
		return (s == Math.floor(s) ? String.valueOf((int) s) : String.format(Locale.ROOT, "%.1f", s)) + "s";
	}

	private interface Setter {
		void set(Settings settings, boolean value);
	}

	private void toggle(int x, int y, String label, String tip, Function<Settings, Boolean> get, Setter set) {
		Function<Settings, String> text = st -> label + ": " + (get.apply(st) ? "ON" : "OFF");
		cycle(x, y, text, tip, st -> set.set(st, !get.apply(st)));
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
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		return keys.click(event) || super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		return keys.press(event) || super.keyPressed(event);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		g.centeredText(this.font, "Damage Preview", this.width / 2, 8, GOLD);
		g.centeredText(this.font, "What to show above their head", this.width / 2 - BUTTON_W / 2 - 6, 22, GRAY);
		g.centeredText(this.font, "Targeting", this.width / 2 + BUTTON_W / 2 + 6, 22, GRAY);

		// Example of what it will look like, with the current choices.
		int x = this.width / 2 + BUTTON_W / 2 + 6;
		int y = TOP + ROW * 6 + 32;
		g.centeredText(this.font, "Example (player, shield up):", x, y, GRAY);
		List<DamagePreview.Line> lines = DamagePreview.lines(EXAMPLE, Settings.get());
		if (lines.isEmpty()) {
			g.centeredText(this.font, "(nothing selected)", x, y + 12, GRAY);
		}
		for (int i = 0; i < lines.size(); i++) {
			g.centeredText(this.font, lines.get(i).text(), x, y + 12 + i * 10, lines.get(i).color());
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
