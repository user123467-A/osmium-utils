package datainspect;

import osmiumutils.common.KeyButtons;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** One button per key of the Data Inspector. */
public class KeysScreen extends Screen {
	private static final int BUTTON_W = 220;
	private final Screen parent;
	private final KeyButtons keys = new KeyButtons();

	public KeysScreen(Screen parent) {
		super(Component.literal("Data Inspector keys"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		keys.clear();
		int x = (this.width - BUTTON_W) / 2;
		int y = 32;
		for (KeyMapping key : KeyButtons.of("Data Inspector")) {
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
		super.extractRenderState(g, mouseX, mouseY, delta);
		g.centeredText(this.font, getTitle().getString(), this.width / 2, 12, 0xFFFFAA00);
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
