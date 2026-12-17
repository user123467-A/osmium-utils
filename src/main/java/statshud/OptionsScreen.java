package statshud;

import osmiumutils.common.KeyButtons;

import java.util.List;
import java.util.function.Supplier;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** A small column of option buttons with Done; Esc or Done goes back to the screen it came from. */
public class OptionsScreen extends Screen {
	public record Option(Supplier<String> label, Runnable action) {
	}

	private static final int BUTTON_W = 180;
	private final Screen parent;
	private final List<Option> options;
	private final KeyButtons keys = new KeyButtons();
	private final java.util.Map<Button, Option> buttons = new java.util.LinkedHashMap<>();

	public OptionsScreen(String title, Screen parent, List<Option> options) {
		super(Component.literal(title));
		this.parent = parent;
		this.options = options;
	}

	@Override
	protected void init() {
		buttons.clear();
		keys.clear();
		int x = (this.width - BUTTON_W) / 2;
		int y = 32;
		for (Option o : options) {
			Button b = Button.builder(Component.literal(o.label().get()), btn -> o.action().run())
					.bounds(x, y, BUTTON_W, 20).build();
			addRenderableWidget(b);
			buttons.put(b, o);
			y += 24;
		}
		for (var key : KeyButtons.of(getTitle().getString())) {
			addRenderableWidget(keys.add(key, x, y, BUTTON_W, 20));
			y += 24;
		}
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(x, y + 6, BUTTON_W, 20).build());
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
		buttons.forEach((b, o) -> b.setMessage(Component.literal(o.label().get())));
		super.extractRenderState(g, mouseX, mouseY, delta);
		g.centeredText(this.font, this.title.getString(), this.width / 2, 12, 0xFFFFAA00);
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
