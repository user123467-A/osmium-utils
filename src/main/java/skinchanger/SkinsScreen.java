package skinchanger;

import osmiumutils.common.FilePicker;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Your saved skins side by side: pick one and wear it, or add more (Add, or drop files on the window). */
public class SkinsScreen extends Screen {
	private static final int CARD_W = 56;
	private static final int CARD_H = 86;
	private static final int TOP = 24;
	private static final int BUTTON_W = 100;

	private final Screen parent;
	private List<Library.Skin> skins = List.of();
	private Library.Skin selected;
	private int scroll;
	private boolean sureToRemove;
	/** Wear was clicked once: the next click leaves the server. */
	private boolean sureToRejoin;
	private Button wear;

	public SkinsScreen(Screen parent) {
		super(Component.literal("Skins"));
		this.parent = parent;
		if (!SkinChanger.busy()) {
			SkinChanger.say("");
		}
	}

	private int columns() {
		return Math.max(1, (this.width - 16) / CARD_W);
	}

	private int rows() {
		return Math.max(1, (this.height - TOP - 62) / CARD_H);
	}

	private int left() {
		return (this.width - columns() * CARD_W) / 2;
	}

	@Override
	protected void init() {
		reload();
		int x = this.width / 2 - (3 * BUTTON_W + 8) / 2;
		int y = this.height - 46;
		button(x, y, "Add skin...", "Pick a skin file (PNG). You can also drop files on this window.", true, this::browse);
		button(x + BUTTON_W + 4, y, "Arms: " + (selected != null && selected.slim() ? "Slim" : "Wide"), "Slim arms are 3 pixels wide, wide ones 4",
				selected != null && !selected.old(), this::flipArms);
		button(x + 2 * (BUTTON_W + 4), y, sureToRemove ? "Really remove?" : "Remove", "Deletes this skin from the list", selected != null, this::remove);
		y += 22;
		button(x, y, "Rejoin server: " + (Settings.get().rejoin ? "ON" : "OFF"),
				"Others only see a new skin once you join again. ON: leaves the server and joins again by itself. Careful in a fight!", true, () -> {
					Settings.get().rejoin = !Settings.get().rejoin;
					Settings.get().save();
					sureToRejoin = false;
					SkinChanger.say("");
				});
		wear = button(x + BUTTON_W + 4, y, sureToRejoin ? "Yes, rejoin now" : SkinChanger.willRejoin(Minecraft.getInstance()) ? "Wear & rejoin" : "Wear",
				"Puts this skin on your Minecraft account", selected != null, this::wear);
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(x + 2 * (BUTTON_W + 4), y, BUTTON_W, 20).build());
	}

	private Button button(int x, int y, String text, String tip, boolean active, Runnable action) {
		Button button = Button.builder(Component.literal(text), b -> {
			action.run();
			if (this.minecraft.gui.screen() == this) {
				rebuildWidgets();
			}
		}).bounds(x, y, BUTTON_W, 20).tooltip(Tooltip.create(Component.literal(tip))).build();
		button.active = active;
		return addRenderableWidget(button);
	}

	private void reload() {
		skins = Library.list();
		Path file = selected == null ? null : selected.file();
		selected = skins.stream().filter(s -> s.file().equals(file)).findFirst().orElse(null);
		scroll(0);
	}

	private void scroll(int by) {
		int lastRow = (skins.size() + columns() - 1) / columns() - rows();
		scroll = Math.max(0, Math.min(lastRow, scroll + by));
	}

	private void browse() {
		Thread thread = new Thread(() -> {
			String picked = FilePicker.open("Pick a skin", "");
			if (picked != null) {
				Minecraft.getInstance().execute(() -> onFilesDrop(List.of(Path.of(picked))));
			}
		}, "Skin Changer file picker");
		thread.setDaemon(true);
		thread.start();
	}

	@Override
	public void onFilesDrop(List<Path> paths) {
		for (Path path : paths) {
			try {
				selected = Library.add(path);
				SkinChanger.say("Added " + selected.name());
			} catch (IOException e) {
				SkinChanger.say("§c" + e.getMessage());
			}
		}
		if (this.minecraft != null && this.minecraft.gui.screen() == this) {
			rebuildWidgets();
		}
	}

	/** Leaving the server takes a second click. */
	private void wear() {
		if (SkinChanger.willRejoin(Minecraft.getInstance()) && !sureToRejoin) {
			sureToRejoin = true;
			SkinChanger.say("§eThis disconnects you and joins again. Click again to do it.");
			return;
		}
		sureToRejoin = false;
		SkinChanger.wear(selected);
	}

	private void flipArms() {
		Settings.get().slim.put(selected.file().getFileName().toString(), !selected.slim());
		Settings.get().save();
	}

	private void remove() {
		if (!sureToRemove) {
			sureToRemove = true;
			return;
		}
		sureToRemove = false;
		try {
			Library.remove(selected);
			SkinChanger.say("Removed " + selected.name());
		} catch (IOException e) {
			SkinChanger.say("§cCouldn't remove it: " + e.getMessage());
		}
	}

	/** Middle of a skin's card, by its place in the list; null if it's scrolled away. */
	public int[] card(int index) {
		int row = index / columns() - scroll;
		return row < 0 || row >= rows() ? null
				: new int[] {left() + index % columns() * CARD_W + CARD_W / 2, TOP + row * CARD_H + CARD_H / 2};
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		for (int i = 0; i < skins.size(); i++) {
			int[] at = card(i);
			if (at != null && Math.abs(event.x() - at[0]) < CARD_W / 2 && Math.abs(event.y() - at[1]) < CARD_H / 2) {
				selected = skins.get(i);
				sureToRemove = false;
				if (sureToRejoin) {
					sureToRejoin = false;
					SkinChanger.say("");
				}
				rebuildWidgets();
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		scroll(scrollY > 0 ? -1 : 1);
		return true;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		wear.active = selected != null && !SkinChanger.busy();
		super.extractRenderState(g, mouseX, mouseY, delta);
		g.centeredText(this.font, "Skins", this.width / 2, 8, 0xFFFFAA00);
		if (skins.isEmpty()) {
			g.centeredText(this.font, "No skins yet: click Add, or drop skin files here", this.width / 2, this.height / 2 - 30, 0xFFAAAAAA);
		}
		for (int i = 0; i < skins.size(); i++) {
			int[] at = card(i);
			if (at != null) {
				Library.Skin skin = skins.get(i);
				int x = at[0] - CARD_W / 2;
				int y = at[1] - CARD_H / 2;
				g.fill(x + 1, y + 1, x + CARD_W - 1, y + CARD_H - 1, 0xA0101010);
				g.outline(x + 1, y + 1, CARD_W - 2, CARD_H - 2, skin == selected ? 0xFF55FF55 : 0xFF505050);
				draw(g, skin.front(), at[0] - Library.FRONT_W, y + 5);
				g.centeredText(this.font, this.font.plainSubstrByWidth(skin.name(), CARD_W - 6), at[0], y + CARD_H - 13, 0xFFFFFFFF);
			}
		}
		g.centeredText(this.font, SkinChanger.status(), this.width / 2, this.height - 58, 0xFFFFFFFF);
	}

	/** Two GUI pixels per skin pixel, same-colored neighbors in one go. */
	private static void draw(GuiGraphicsExtractor g, int[] front, int x, int y) {
		int w = Library.FRONT_W;
		for (int row = 0; row < Library.FRONT_H; row++) {
			for (int from = 0, to; from < w; from = to) {
				int argb = front[row * w + from];
				to = from + 1;
				while (to < w && front[row * w + to] == argb) {
					to++;
				}
				if (argb != 0) {
					g.fill(x + from * 2, y + row * 2, x + to * 2, y + row * 2 + 2, argb);
				}
			}
		}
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
