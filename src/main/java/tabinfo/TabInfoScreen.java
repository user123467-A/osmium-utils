package tabinfo;

import osmiumutils.common.KeyButtons;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;

/**
 * Lists every player in the tab list with the pieces of their tab entry (rank,
 * name, after-name tag, score, game mode, ping). Clicking a piece, or a button in
 * the top row, shows or hides that kind of piece above everyone's head.
 */
public class TabInfoScreen extends Screen {
	private static final int WHITE = 0xFFFFFFFF;
	private static final int GRAY = 0xFFAAAAAA;
	private static final int DARK_GRAY = 0xFF606060;
	private static final int GOLD = 0xFFFFAA00;
	private static final int PANEL = 0xC0101010;
	private static final int BORDER = 0xFF707070;
	private static final int ON = 0xFF2E6B2E;
	private static final int ON_HOVER = 0xFF3E8B3E;
	private static final int OFF = 0xFF2A2A2A;
	private static final int OFF_HOVER = 0xFF4A4A4A;
	private static final int NEW_BORDER = 0xFFFFFF55;
	private static final int CHIP_H = 14;
	private static final int TOP = 58;

	private double scroll;
	private final KeyButtons keys = new KeyButtons();

	/** Something drawn on screen that can be clicked to flip the pick saved under key. */
	public record Chip(int x, int y, int w, String key, String text) {
		public boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + CHIP_H;
		}
	}

	/** A player's name on the left of their row. */
	public record Label(int x, int y, String text) {
	}

	public TabInfoScreen() {
		super(Component.literal("Tab Info"));
	}

	/** Its keys, top right. */
	@Override
	protected void init() {
		keys.clear();
		int x = this.width - 10;
		for (var key : KeyButtons.of("Tab Info").reversed()) {
			x -= 90;
			addRenderableWidget(keys.addShort(key, x, 5, 86, 16));
		}
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		return keys.press(event) || super.keyPressed(event);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** Top-row buttons, one per kind of piece that can show up in this world. */
	public List<Chip> buttons() {
		List<Chip> out = new ArrayList<>();
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return out;
		}
		int x = 10;
		int y = 30;
		for (TabInfo.Pick pick : TabInfo.picks(mc.level.getScoreboard())) {
			int w = this.font.width(pick.title()) + 10;
			if (x + w > this.width - 10) {
				x = 10;
				y += CHIP_H + 3;
			}
			out.add(new Chip(x, y, w, pick.key(), pick.title()));
			x += w + 4;
		}
		return out;
	}

	/** The players in the tab list, sorted by name. */
	static List<PlayerInfo> players(Minecraft mc) {
		if (mc.getConnection() == null) {
			return List.of();
		}
		List<PlayerInfo> list = new ArrayList<>(mc.getConnection().getListedOnlinePlayers());
		list.sort(Comparator.comparing(p -> p.getProfile().name().toLowerCase(java.util.Locale.ROOT)));
		return list;
	}

	/** Every player's pieces laid out as chips, wrapping long rows, shifted by the scroll. */
	public List<Chip> chips(List<Label> labels) {
		List<Chip> out = new ArrayList<>();
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return out;
		}
		int nameW = 0;
		List<PlayerInfo> players = players(mc);
		for (PlayerInfo info : players) {
			nameW = Math.max(nameW, this.font.width(info.getProfile().name()));
		}
		nameW = Math.min(nameW, 110);
		int left = 10 + nameW + 8;
		int y = TOP + 16 - (int) scroll;
		for (PlayerInfo info : players) {
			labels.add(new Label(10, y + 3, info.getProfile().name()));
			int x = left;
			for (TabInfo.Piece piece : TabInfo.pieces(info, mc.level.getScoreboard())) {
				int w = this.font.width(piece.text()) + 10;
				if (x + w > this.width - 10 && x > left) {
					x = left;
					y += CHIP_H + 2;
				}
				out.add(new Chip(x, y, w, piece.key(), piece.text()));
				x += w + 3;
			}
			y += CHIP_H + 6;
		}
		return out;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (keys.click(event)) {
			return true;
		}
		for (Chip chip : buttons()) {
			if (chip.contains(event.x(), event.y())) {
				TabInfoConfig.flip(chip.key());
				return true;
			}
		}
		if (event.y() >= TOP + 12) {
			for (Chip chip : chips(new ArrayList<>())) {
				if (chip.contains(event.x(), event.y())) {
					TabInfoConfig.flip(chip.key());
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	/** Everything listed has now been seen, so it loses the NEW mark next time. */
	@Override
	public void removed() {
		List<String> keys = new ArrayList<>();
		for (Chip chip : buttons()) {
			keys.add(chip.key());
		}
		for (Chip chip : chips(new ArrayList<>())) {
			keys.add(chip.key());
		}
		TabInfoConfig.markKnown(keys);
		super.removed();
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		scroll = Math.max(0, scroll - scrollY * 20);
		return true;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		g.fill(0, 0, this.width, this.height, PANEL);
		g.text(this.font, "Tab Info", 10, 10, GOLD, true);
		for (Chip chip : buttons()) {
			drawChip(g, chip, chip.text(), mouseX, mouseY);
		}
		g.text(this.font, "Players (" + players(Minecraft.getInstance()).size() + ")", 10, TOP, GOLD, true);
		String hint = "Click to show/hide on everyone. Green = on, yellow edge = new.";
		g.text(this.font, fit(hint, this.width - 90), 80, TOP, GRAY, true);
		g.fill(10, TOP + 11, this.width - 10, TOP + 12, 0xFF303030);

		List<Label> labels = new ArrayList<>();
		List<Chip> chips = chips(labels);
		int maxScroll = 0;
		if (!chips.isEmpty()) {
			maxScroll = Math.max(0, chips.getLast().y() + (int) scroll + CHIP_H + 10 - this.height);
		}
		if (scroll > maxScroll) {
			scroll = maxScroll;
		}
		g.enableScissor(0, TOP + 14, this.width, this.height);
		for (Label label : labels) {
			g.text(this.font, fit(label.text(), 110), label.x(), label.y(), GRAY, true);
		}
		for (Chip chip : chips) {
			boolean on = TabInfoConfig.shows(chip.key());
			drawChip(g, chip, on ? chip.text() : TabInfo.ChatFormattingCodes.strip(chip.text()), mouseX, mouseY);
		}
		g.disableScissor();
	}

	private void drawChip(GuiGraphicsExtractor g, Chip chip, String text, int mouseX, int mouseY) {
		boolean on = TabInfoConfig.shows(chip.key());
		boolean hover = chip.contains(mouseX, mouseY);
		g.fill(chip.x(), chip.y(), chip.x() + chip.w(), chip.y() + CHIP_H, TabInfoConfig.isNew(chip.key()) ? NEW_BORDER : BORDER);
		g.fill(chip.x() + 1, chip.y() + 1, chip.x() + chip.w() - 1, chip.y() + CHIP_H - 1, on ? (hover ? ON_HOVER : ON) : (hover ? OFF_HOVER : OFF));
		g.text(this.font, text, chip.x() + 5, chip.y() + 3, on ? WHITE : DARK_GRAY, true);
	}

	private String fit(String text, int maxWidth) {
		if (this.font.width(text) <= maxWidth) {
			return text;
		}
		return this.font.plainSubstrByWidth(text, Math.max(0, maxWidth - this.font.width("..."))) + "...";
	}
}
