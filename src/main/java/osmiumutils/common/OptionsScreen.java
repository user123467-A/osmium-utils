package osmiumutils.common;

import java.util.List;
import java.util.function.Supplier;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** A feature's settings: one button per option (label re-read after each click) and per key, saved right away. */
public class OptionsScreen extends Screen {
	private static final int BUTTON_W = 170;
	private static final int ROW = 22;
	private static final int TOP = 30;

	/** A button: its label, a tooltip, and what clicking does. */
	public record Option(Supplier<String> text, String tip, Runnable action) {
	}

	private final Screen parent;
	private final Supplier<List<Option>> options;
	private final Runnable save;
	private final KeyButtons keys = new KeyButtons();

	public OptionsScreen(String title, Screen parent, Supplier<List<Option>> options, Runnable save) {
		super(Component.literal(title));
		this.parent = parent;
		this.options = options;
		this.save = save;
	}

	@Override
	protected void init() {
		keys.clear();
		List<Option> list = options.get();
		List<KeyMapping> own = KeyButtons.of(getTitle().getString());
		int count = list.size() + own.size();
		int perColumn = Math.max(1, (this.height - TOP - 40) / ROW);
		int columns = (count + perColumn - 1) / perColumn;
		int left = this.width / 2 - (columns * (BUTTON_W + 8) - 8) / 2;
		for (int i = 0; i < list.size(); i++) {
			Option o = list.get(i);
			int x = left + i / perColumn * (BUTTON_W + 8);
			int y = TOP + i % perColumn * ROW;
			addRenderableWidget(Button.builder(Component.literal(o.text().get()), b -> {
				o.action().run();
				save.run();
				if (this.minecraft.gui.screen() == this) {
					b.setMessage(Component.literal(o.text().get()));
				}
			}).bounds(x, y, BUTTON_W, 20).tooltip(o.tip().isEmpty() ? null : Tooltip.create(Component.literal(o.tip()))).build());
		}
		for (int i = list.size(); i < count; i++) {
			addRenderableWidget(keys.add(own.get(i - list.size()), left + i / perColumn * (BUTTON_W + 8), TOP + i % perColumn * ROW, BUTTON_W, 20));
		}
		int rows = Math.min(count, perColumn);
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
				.bounds(this.width / 2 - BUTTON_W / 2, TOP + rows * ROW + 8, BUTTON_W, 20).build());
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
		g.centeredText(this.font, getTitle().getString(), this.width / 2, 10, 0xFFFFAA00);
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
