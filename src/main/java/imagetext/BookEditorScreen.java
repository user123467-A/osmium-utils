package imagetext;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

/**
 * Write a signed book with colored and styled text: "&" codes in the page text (see {@link Codes}),
 * a live preview of the page, then Give (creative) or Copy the /give command. The draft is saved.
 */
public class BookEditorScreen extends Screen {
	private static final int GOLD = 0xFFFFAA00;
	private static final int GRAY = 0xFFAAAAAA;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int PANEL_W = 220;
	private static final int TOP = 24;
	/** Most pages a written book may have. */
	public static final int MAX_PAGES = 100;

	private final Screen parent;
	private MultiLineEditBox pageBox;
	private int page;
	private String status = "";
	private int statusY;

	public BookEditorScreen(Screen parent) {
		super(Component.literal("Book Editor"));
		this.parent = parent;
	}

	private static List<String> pages() {
		return Settings.get().bookPagesText;
	}

	@Override
	protected void init() {
		Settings s = Settings.get();
		if (s.bookAuthor.isBlank()) {
			s.bookAuthor = ImageText.playerName();
		}
		page = Math.max(0, Math.min(page, pages().size() - 1));
		int x = 10;
		int y = TOP;

		EditBox title = new EditBox(this.font, x, y, PANEL_W / 2 - 2, 16, Component.literal("Title"));
		title.setMaxLength(32);
		title.setValue(s.bookTitle);
		title.setHint(Component.literal("title"));
		title.setResponder(v -> Settings.get().bookTitle = v);
		addRenderableWidget(title);
		EditBox author = new EditBox(this.font, x + PANEL_W / 2 + 2, y, PANEL_W / 2 - 2, 16, Component.literal("Author"));
		author.setMaxLength(64);
		author.setValue(s.bookAuthor);
		author.setHint(Component.literal("author"));
		author.setResponder(v -> Settings.get().bookAuthor = v);
		addRenderableWidget(author);

		y += 22;
		int helpH = this.font.split(Component.literal(Codes.HELP), PANEL_W).size() * 9;
		int boxH = Math.max(50, Math.min(150, this.height - y - (24 + helpH + 4 + 44 + 14)));
		pageBox = pageBox(x, y, PANEL_W, boxH);
		pageBox.setCharacterLimit(Short.MAX_VALUE);
		pageBox.setValue(pages().get(page));
		pageBox.setValueListener(v -> pages().set(page, v));
		addRenderableWidget(pageBox);

		y += boxH + 4;
		addRenderableWidget(Button.builder(Component.literal("<"), b -> goTo(page - 1)).bounds(x, y, 20, 20).build());
		addRenderableWidget(Button.builder(Component.literal(">"), b -> goTo(page + 1)).bounds(x + 90, y, 20, 20).build());
		addRenderableWidget(Button.builder(Component.literal("+ Page"), b -> addPage()).bounds(x + 114, y, 52, 20)
				.tooltip(Tooltip.create(Component.literal("New page after this one"))).build());
		addRenderableWidget(Button.builder(Component.literal("- Page"), b -> removePage()).bounds(x + 168, y, 52, 20)
				.tooltip(Tooltip.create(Component.literal("Delete this page"))).build());

		y += 24 + helpH + 4;
		addRenderableWidget(Button.builder(Component.literal("Give to me"), b -> ImageText.give(book(), this::setStatus))
				.bounds(x, y, PANEL_W / 2 - 2, 20).tooltip(Tooltip.create(Component.literal("Creative mode: puts the book in your inventory"))).build());
		addRenderableWidget(Button.builder(Component.literal("Copy /give"), b -> ImageText.copy(book(), this::setStatus))
				.bounds(x + PANEL_W / 2 + 2, y, PANEL_W / 2 - 2, 20)
				.tooltip(Tooltip.create(Component.literal("Copies a /give command for the book (paste into a command block if it's long)"))).build());
		y += 22;
		addRenderableWidget(Button.builder(Component.literal("Clear book"), b -> clear()).bounds(x, y, PANEL_W / 2 - 2, 20)
				.tooltip(Tooltip.create(Component.literal("Start over with one empty page"))).build());
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(x + PANEL_W / 2 + 2, y, PANEL_W / 2 - 2, 20).build());
		statusY = y + 24;
	}

	private MultiLineEditBox pageBox(int x, int y, int w, int h) {
		Component hint = Component.literal("Write here. &c red, &l bold, &#FF8800 orange...");
		//? if >=1.21.6 {
		return MultiLineEditBox.builder().setX(x).setY(y).setPlaceholder(hint).build(this.font, w, h, Component.literal("Page"));
		//?} else {
		/*return new MultiLineEditBox(this.font, x, y, w, h, hint, Component.literal("Page"));
		*///?}
	}

	private void goTo(int index) {
		page = Math.max(0, Math.min(pages().size() - 1, index));
		Settings.get().save();
		rebuildWidgets();
	}

	private void addPage() {
		if (pages().size() >= MAX_PAGES) {
			status = "§cA book holds at most " + MAX_PAGES + " pages";
			return;
		}
		pages().add(page + 1, "");
		goTo(page + 1);
	}

	private void removePage() {
		if (pages().size() <= 1) {
			pages().set(0, "");
		} else {
			pages().remove(page);
		}
		goTo(page);
	}

	private void clear() {
		Settings.get().bookPagesText = new ArrayList<>(List.of(""));
		page = 0;
		status = "";
		goTo(0);
	}

	public int page() {
		return page;
	}

	public String status() {
		return status;
	}

	private void setStatus(String text) {
		status = text;
	}

	/** The finished book. */
	public static ItemStack book() {
		Settings s = Settings.get();
		List<Component> pages = new ArrayList<>();
		for (String text : s.bookPagesText) {
			pages.add(Codes.parse(text));
		}
		return ImageText.book(s.bookTitle, s.bookAuthor, pages);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		g.centeredText(this.font, "Book Editor", this.width / 2, 8, GOLD);
		int x = 10;
		int navY = pageBox.getY() + pageBox.getHeight() + 4;
		g.centeredText(this.font, (page + 1) + " / " + pages().size(), x + 55, navY + 6, WHITE);
		int helpY = navY + 23;
		for (FormattedCharSequence line : this.font.split(Component.literal("§7" + Codes.HELP), PANEL_W)) {
			g.text(this.font, line, x, helpY, GRAY, true);
			helpY += 9;
		}
		int sy = statusY;
		for (FormattedCharSequence line : this.font.split(Component.literal(status), PANEL_W)) {
			g.text(this.font, line, x, sy, WHITE, true);
			sy += 10;
		}

		// The page as it will look in the book.
		int px = x + PANEL_W + 16;
		int pageW = Pixels.PAGE_WIDTH + 16;
		int pageH = Pixels.PAGE_LINES * Pixels.BOOK_LINE + 26;
		int availW = this.width - px - 10;
		int availH = this.height - TOP - 8;
		float scale = Math.max(0.5f, Math.min(2f, Math.min((float) availW / pageW, (float) availH / pageH)));
		ImageTextScreen.push(g, px, TOP, scale);
		g.fill(0, 0, pageW, pageH, 0xFFF3EBD5);
		g.outline(0, 0, pageW, pageH, 0xFF8B6B3D);
		String count = "Page " + (page + 1) + " of " + pages().size();
		g.text(this.font, count, pageW - 8 - this.font.width(count), 6, 0xFF000000, false);
		int ly = 18;
		int shown = 0;
		for (FormattedCharSequence line : this.font.split(Codes.parse(pages().get(page)), Pixels.PAGE_WIDTH)) {
			if (shown++ >= Pixels.PAGE_LINES) {
				break;
			}
			g.text(this.font, line, 8, ly, 0xFF000000, false);
			ly += Pixels.BOOK_LINE;
		}
		ImageTextScreen.pop(g);
		if (shown > Pixels.PAGE_LINES) {
			g.text(this.font, "§cToo much text: the book shows only 14 lines per page", px, (int) (TOP + pageH * scale) + 4, WHITE, true);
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
