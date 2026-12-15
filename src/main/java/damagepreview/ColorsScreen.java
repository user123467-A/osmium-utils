package damagepreview;

import java.util.List;
import java.util.function.ToIntFunction;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** A color for each kind of text above their head: click a swatch to pick it. */
public class ColorsScreen extends Screen {
	/** The 16 chat colors. */
	public static final int[] PALETTE = {0xFFFFFFFF, 0xFFAAAAAA, 0xFF555555, 0xFF000000, 0xFFFF5555, 0xFFAA0000, 0xFFFFAA00, 0xFFFFFF55,
			0xFF55FF55, 0xFF00AA00, 0xFF55FFFF, 0xFF00AAAA, 0xFF5555FF, 0xFF0000AA, 0xFFFF55FF, 0xFFAA00AA};
	private static final int SWATCH = 10;
	private static final int ROW = 14;
	private static final int TOP = 34;
	private static final int LABEL_W = 150;

	/** One color setting: its name, an example of the text, and how to read and write it. */
	public record Entry(String name, String example, ToIntFunction<Settings> get, Setter set) {
	}

	public interface Setter {
		void set(Settings settings, int color);
	}

	public static final List<Entry> ENTRIES = List.of(
			new Entry("Hit", "Hit 6.4  4 hits", st -> st.hitColor, (st, c) -> st.hitColor = c),
			new Entry("Crit", "Crit 9.6  3 hits", st -> st.critColor, (st, c) -> st.critColor = c),
			new Entry("Health", "HP 20.0", st -> st.hpColor, (st, c) -> st.hpColor = c),
			new Entry("Shield warning", "Shield up - hit blocked", st -> st.shieldColor, (st, c) -> st.shieldColor = c),
			new Entry("Swing charge", "Now 3.1 (62% charged)", st -> st.nowColor, (st, c) -> st.nowColor = c),
			new Entry("Crit ready", "Crit ready", st -> st.critReadyColor, (st, c) -> st.critReadyColor = c));

	private final Screen parent;

	public ColorsScreen(Screen parent) {
		super(Component.literal("Damage Preview: colors"));
		this.parent = parent;
	}

	private int left() {
		return this.width / 2 - (LABEL_W + PALETTE.length * (SWATCH + 2)) / 2;
	}

	@Override
	protected void init() {
		int y = TOP + ENTRIES.size() * ROW + 8;
		addRenderableWidget(Button.builder(Component.literal("Reset colors"), b -> {
			Settings fresh = new Settings();
			for (Entry e : ENTRIES) {
				e.set().set(Settings.get(), e.get().applyAsInt(fresh));
			}
			Settings.get().save();
		}).bounds(this.width / 2 - 124, y, 120, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(this.width / 2 + 4, y, 120, 20).build());
	}

	/** Screen position of a swatch: {x, y}. */
	public int[] swatch(int entry, int color) {
		return new int[] {left() + LABEL_W + color * (SWATCH + 2), TOP + entry * ROW};
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		for (int i = 0; i < ENTRIES.size(); i++) {
			for (int c = 0; c < PALETTE.length; c++) {
				int[] at = swatch(i, c);
				if (event.x() >= at[0] && event.x() < at[0] + SWATCH && event.y() >= at[1] && event.y() < at[1] + SWATCH) {
					ENTRIES.get(i).set().set(Settings.get(), PALETTE[c]);
					Settings.get().save();
					return true;
				}
			}
		}
		return false;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		g.centeredText(this.font, getTitle().getString(), this.width / 2, 10, 0xFFFFAA00);
		Settings st = Settings.get();
		for (int i = 0; i < ENTRIES.size(); i++) {
			Entry e = ENTRIES.get(i);
			int color = e.get().applyAsInt(st);
			int y = TOP + i * ROW;
			g.text(this.font, e.example(), left(), y + 1, color, true);
			for (int c = 0; c < PALETTE.length; c++) {
				int[] at = swatch(i, c);
				boolean chosen = PALETTE[c] == color;
				g.fill(at[0] - 1, at[1] - 1, at[0] + SWATCH + 1, at[1] + SWATCH + 1, chosen ? 0xFFFFFFFF : 0xFF303030);
				g.fill(at[0], at[1], at[0] + SWATCH, at[1] + SWATCH, PALETTE[c]);
			}
			if (mouseY >= y && mouseY < y + SWATCH && mouseX >= left() && mouseX < left() + LABEL_W) {
				g.setTooltipForNextFrame(this.font, Component.literal(e.name()), mouseX, mouseY);
			}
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
