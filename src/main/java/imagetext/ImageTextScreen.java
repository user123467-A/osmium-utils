package imagetext;

import osmiumutils.common.FilePicker;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

/**
 * Pick a picture (Browse, type a path, or drop a file on the window), choose tooltip or book,
 * size, pixel character and colors, see a preview, then Give (creative) or Copy the /give command.
 */
public class ImageTextScreen extends Screen {
	private static final int GOLD = 0xFFFFAA00;
	private static final int GRAY = 0xFFAAAAAA;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int PANEL_W = 200;
	private static final int ROW = 22;
	private static final int TOP = 24;

	private final Screen parent;
	private EditBox pathBox;
	private EditBox nameBox;
	private EditBox widthBox;
	private EditBox itemBox;
	/** When typing stopped, or -1: the picture is made again a moment after the last key, not on every key. */
	private long dirtyAt = -1;
	private List<FormattedCharSequence> previewLines = List.of();
	private int previewW;

	private BufferedImage image;
	private String imageFor = "";
	private String imageError = "";
	private Pixels.Grid grid;
	private ItemStack result = ItemStack.EMPTY;
	private List<Component> pages = List.of();
	private int commandLength;
	private int colors;
	private int page;
	private String status = "";
	private int widthRowY = -1;
	private int pagesRowY = -1;
	private int infoY;

	public ImageTextScreen(Screen parent) {
		super(Component.literal("Image Text"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		Settings s = Settings.get();
		int x = 10;
		int y = TOP;

		addRenderableWidget(Button.builder(Component.literal("Browse..."), b -> browse()).bounds(x, y, 60, 20)
				.tooltip(Tooltip.create(Component.literal("Pick a PNG, JPG, GIF or BMP. You can also drop a file on this window."))).build());
		pathBox = new EditBox(this.font, x + 64, y + 2, PANEL_W - 64, 16, Component.literal("Picture file"));
		pathBox.setMaxLength(1000);
		pathBox.setValue(s.imagePath);
		pathBox.setHint(Component.literal("path to a picture, or drop one here"));
		pathBox.setResponder(v -> {
			Settings.get().imagePath = v.trim().replace("\"", "");
			markDirty();
		});
		addRenderableWidget(pathBox);

		y += ROW + 2;
		button(x, y, PANEL_W, "Put it in: " + s.mode.label, "Item tooltip: the picture shows when you hover the item. Book page: inside a written book.",
				() -> s.mode = s.mode == Settings.Mode.TOOLTIP ? Settings.Mode.BOOK : Settings.Mode.TOOLTIP);

		y += ROW;
		widthRowY = y;
		pagesRowY = -1;
		// Type the width, or step it with - / + (Shift: 10 at a time).
		widthBox = new EditBox(this.font, x + 28 + 50, y + 2, PANEL_W - 56 - 50, 16, Component.literal("Width"));
		widthBox.setMaxLength(3);
		if (s.mode == Settings.Mode.TOOLTIP) {
			widthBox.setValue(String.valueOf(s.width));
			widthBox.setHint(Component.literal("4-" + Pixels.MAX_WIDTH));
		} else {
			widthBox.setValue(s.bookWidth <= 0 ? "" : String.valueOf(s.bookWidth));
			widthBox.setHint(Component.literal("page (" + maxBookCols() + ")"));
		}
		widthBox.setTooltip(Tooltip.create(Component.literal(s.mode == Settings.Mode.TOOLTIP
				? "Pixels per row. Rows follow the picture's shape."
				: "Pixels per row, up to " + maxBookCols() + ". Empty: the whole page width.")));
		widthBox.setResponder(this::typedWidth);
		addRenderableWidget(widthBox);
		addRenderableWidget(Button.builder(Component.literal("-"), b -> stepWidth(-step())).bounds(x, y, 24, 20)
				.tooltip(Tooltip.create(Component.literal("Fewer pixels per row (Shift: 10 at a time)"))).build());
		addRenderableWidget(Button.builder(Component.literal("+"), b -> stepWidth(step())).bounds(x + PANEL_W - 24, y, 24, 20)
				.tooltip(Tooltip.create(Component.literal("More pixels per row (Shift: 10 at a time)"))).build());

		if (s.mode == Settings.Mode.BOOK) {
			y += ROW;
			pagesRowY = y;
			button(x, y, 24, "-", "Fewer pages", () -> s.bookPages = Math.max(1, s.bookPages - 1));
			button(x + PANEL_W - 24, y, 24, "+", "Spread the picture over more pages, top to bottom",
					() -> s.bookPages = Math.min(Pixels.MAX_BOOK_PAGES, s.bookPages + 1));
		}

		y += ROW;
		button(x, y, PANEL_W / 2 - 2, "Pixel: " + s.pixelChar(), "The character each pixel is made of", () -> s.pixel = (s.pixel + 1) % Settings.PIXELS.length);
		button(x + PANEL_W / 2 + 2, y, PANEL_W / 2 - 2, "Colors: " + colorsLabel(s.levels()),
				"Fewer colors make a shorter command (neighbors of the same color share one piece of text)",
				() -> s.levels = (s.levels + 1) % Settings.LEVELS.length);

		if (s.mode == Settings.Mode.TOOLTIP) {
			y += ROW;
			int third = (PANEL_W - 8) / 3;
			int bx = x;
			//? if >=1.21.4 {
			button(bx, y, third, "Shadow: " + (s.shadow ? "ON" : "OFF"), "Tooltip text normally has a dark shadow; off keeps the colors clean",
					() -> s.shadow = !s.shadow);
			bx += third + 4;
			//?}
			button(bx, y, third, "Fit: " + (s.fit ? "ON" : "OFF"),
					"Keep the picture small enough that its tooltip fits your screen (at your GUI scale)", () -> s.fit = !s.fit);
			bx += third + 4;
			button(bx, y, x + PANEL_W - bx, "Shrink: " + (s.shrinkTooltips ? "ON" : "OFF"),
					"Scale down any tooltip that is bigger than your screen, so you see all of it (only on your screen)",
					() -> s.shrinkTooltips = !s.shrinkTooltips);
		}

		y += ROW + 4;
		int nameX = x;
		int nameW = PANEL_W;
		if (s.mode == Settings.Mode.TOOLTIP) {
			itemBox = new EditBox(this.font, x, y, PANEL_W / 2 - 2, 16, Component.literal("Item"));
			itemBox.setMaxLength(100);
			itemBox.setValue(s.item.startsWith("minecraft:") ? s.item.substring(10) : s.item);
			itemBox.setHint(Component.literal("item, e.g. paper"));
			itemBox.setTooltip(Tooltip.create(Component.literal("The item the picture goes on: an item id like paper, diamond_sword or minecraft:map")));
			itemBox.setResponder(v -> {
				boolean known = ImageText.item(v) != null;
				itemBox.setTextColor(known ? 0xFFE0E0E0 : 0xFFFF5555);
				if (known) {
					Settings.get().item = v.trim().toLowerCase(java.util.Locale.ROOT);
					markDirty();
				}
			});
			itemBox.setTextColor(ImageText.item(itemBox.getValue()) != null ? 0xFFE0E0E0 : 0xFFFF5555);
			addRenderableWidget(itemBox);
			nameX = x + PANEL_W / 2 + 2;
			nameW = PANEL_W / 2 - 2;
		}
		nameBox = new EditBox(this.font, nameX, y, nameW, 16, Component.literal(s.mode == Settings.Mode.BOOK ? "Book title" : "Item name"));
		nameBox.setMaxLength(s.mode == Settings.Mode.BOOK ? 32 : 200);
		nameBox.setValue(s.name);
		nameBox.setHint(Component.literal(s.mode == Settings.Mode.BOOK ? "book title" : "item name (empty: Paper)"));
		nameBox.setResponder(v -> {
			Settings.get().name = v;
			markDirty();
		});
		addRenderableWidget(nameBox);

		y += ROW;
		addRenderableWidget(Button.builder(Component.literal("Give to me"), b -> ImageText.give(result, this::setStatus)).bounds(x, y, PANEL_W / 2 - 2, 20)
				.tooltip(Tooltip.create(Component.literal("Creative mode: puts the item in your inventory"))).build());
		addRenderableWidget(Button.builder(Component.literal("Copy /give"), b -> ImageText.copy(result, this::setStatus))
				.bounds(x + PANEL_W / 2 + 2, y, PANEL_W / 2 - 2, 20)
				.tooltip(Tooltip.create(Component.literal("Copies a /give command for the item (paste into a command block if it's long)"))).build());

		y += ROW;
		addRenderableWidget(Button.builder(Component.literal(s.mode == Settings.Mode.BOOK ? "Edit in book editor" : "Book editor"), b -> openEditor())
				.bounds(x, y, PANEL_W / 2 - 2, 20)
				.tooltip(Tooltip.create(Component.literal(s.mode == Settings.Mode.BOOK
						? "Adds the picture's pages to the book editor, where you can add text pages too"
						: "Write a book with colored and styled text"))).build());
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(x + PANEL_W / 2 + 2, y, PANEL_W / 2 - 2, 20).build());
		infoY = y + 26;

		if (s.mode == Settings.Mode.BOOK) {
			int px = previewX();
			addRenderableWidget(Button.builder(Component.literal("<"), b -> page = Math.max(0, page - 1)).bounds(px, this.height - 26, 20, 20).build());
			addRenderableWidget(Button.builder(Component.literal(">"), b -> page = Math.min(pages.size() - 1, page + 1)).bounds(px + 150, this.height - 26, 20, 20).build());
		}
		update();
	}

	private static int step() {
		return InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT) ? 10 : 1;
	}

	private void markDirty() {
		dirtyAt = System.currentTimeMillis();
	}

	@Override
	public void tick() {
		super.tick();
		if (dirtyAt >= 0 && System.currentTimeMillis() - dirtyAt >= 200) {
			dirtyAt = -1;
			update();
		}
	}

	private void typedWidth(String value) {
		String digits = value.replaceAll("[^0-9]", "");
		if (!digits.equals(value)) {
			widthBox.setValue(digits); // numbers only; this calls typedWidth again
			return;
		}
		Settings s = Settings.get();
		if (s.mode == Settings.Mode.TOOLTIP) {
			if (value.isEmpty()) {
				return; // still typing
			}
			s.width = Math.max(4, Math.min(Pixels.MAX_WIDTH, Integer.parseInt(value)));
		} else {
			int w = value.isEmpty() ? 0 : Integer.parseInt(value);
			s.bookWidth = w <= 0 || w >= maxBookCols() ? 0 : Math.max(2, w);
		}
		markDirty();
	}

	private void stepWidth(int by) {
		Settings s = Settings.get();
		if (s.mode == Settings.Mode.TOOLTIP) {
			widthBox.setValue(String.valueOf(Math.max(4, Math.min(Pixels.MAX_WIDTH, s.width + by))));
		} else {
			int now = s.bookWidth <= 0 ? maxBookCols() : s.bookWidth;
			int w = Math.max(2, now + by);
			widthBox.setValue(w >= maxBookCols() ? "" : String.valueOf(w));
		}
		dirtyAt = -1;
		update();
	}

	private static String colorsLabel(int levels) {
		return levels < 2 ? "all" : String.valueOf(levels * levels * levels);
	}

	private int maxBookCols() {
		return Pixels.maxBookCols(Pixels.advance(Settings.get().pixelChar()));
	}

	private void button(int x, int y, int w, String label, String tip, Runnable change) {
		addRenderableWidget(Button.builder(Component.literal(label), b -> {
			change.run();
			Settings.get().save();
			rebuildWidgets();
		}).bounds(x, y, w, 20).tooltip(Tooltip.create(Component.literal(tip))).build());
	}

	private void setStatus(String text) {
		status = text;
	}

	public String status() {
		return status;
	}

	public Pixels.Grid grid() {
		return grid;
	}

	public ItemStack result() {
		return result;
	}

	public int commandLength() {
		return commandLength;
	}

	/** Loads the picture (if the path changed) and makes the grid, item and command again. */
	public void update() {
		Settings s = Settings.get();
		if (!s.imagePath.equals(imageFor)) {
			imageFor = s.imagePath;
			image = null;
			imageError = "";
			if (!s.imagePath.isBlank()) {
				try {
					Path path = Path.of(s.imagePath);
					if (Files.isRegularFile(path)) {
						image = Pixels.load(path);
					} else {
						imageError = "No file there";
					}
				} catch (Exception e) {
					imageError = e.getMessage() == null ? e.toString() : e.getMessage();
				}
			}
		}
		grid = null;
		result = ItemStack.EMPTY;
		pages = List.of();
		previewLines = List.of();
		previewW = 0;
		commandLength = 0;
		if (image == null) {
			return;
		}
		if (s.mode == Settings.Mode.TOOLTIP) {
			grid = Pixels.tooltipGrid(image, s);
			result = ImageText.tooltipItem(grid, s);
			// Laid out once here; drawing them every frame is then cheap.
			List<FormattedCharSequence> lines = new java.util.ArrayList<>();
			lines.add(net.minecraft.locale.Language.getInstance().getVisualOrder(result.getHoverName()));
			for (Component row : Pixels.tooltipRows(grid, s.shadow)) {
				lines.add(net.minecraft.locale.Language.getInstance().getVisualOrder(row));
			}
			for (FormattedCharSequence line : lines) {
				previewW = Math.max(previewW, this.font.width(line));
			}
			previewLines = lines;
		} else {
			grid = Pixels.bookGrid(image, s);
			pages = Pixels.bookPages(grid);
			String author = ImageText.playerName();
			result = ImageText.book(s.name, author, pages);
			page = Math.min(page, pages.size() - 1);
		}
		colors = Pixels.colorCount(grid);
		String command = ImageText.giveCommand(result);
		commandLength = command == null ? 0 : command.length();
		Settings.get().save();
	}

	private void openEditor() {
		Settings s = Settings.get();
		if (s.mode == Settings.Mode.BOOK && grid != null) {
			List<String> codes = Pixels.bookCodes(grid);
			List<String> draft = s.bookPagesText;
			if (draft.size() == 1 && draft.get(0).isBlank()) {
				draft.clear();
			}
			draft.addAll(codes);
			if (!s.name.isBlank()) {
				s.bookTitle = s.name;
			}
			s.save();
		}
		this.minecraft.gui.setScreen(new BookEditorScreen(this));
	}

	private void browse() {
		Thread thread = new Thread(() -> {
			String picked = FilePicker.open("Pick a picture", Settings.get().imagePath);
			if (picked != null) {
				Minecraft.getInstance().execute(() -> {
					if (pathBox != null) {
						pathBox.setValue(picked);
						dirtyAt = -1;
						update();
					}
				});
			}
		}, "Image Text file picker");
		thread.setDaemon(true);
		thread.start();
	}

	@Override
	public void onFilesDrop(List<Path> paths) {
		if (!paths.isEmpty() && pathBox != null) {
			pathBox.setValue(paths.get(0).toString());
			dirtyAt = -1;
			update();
		}
	}

	private int previewX() {
		return 10 + PANEL_W + 16;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		Settings s = Settings.get();
		g.centeredText(this.font, "Image Text", this.width / 2, 8, GOLD);

		int x = 10;
		if (widthRowY >= 0) {
			g.text(this.font, "Width", x + 30, widthRowY + 6, WHITE, true);
		}
		if (pagesRowY >= 0) {
			g.centeredText(this.font, "Pages: " + s.bookPages, x + PANEL_W / 2, pagesRowY + 6, WHITE);
		}
		int sy = infoY;
		for (FormattedCharSequence line : this.font.split(Component.literal(status), PANEL_W)) {
			g.text(this.font, line, x, sy, WHITE, true);
			sy += 10;
		}
		if (!imageError.isEmpty()) {
			g.text(this.font, "§c" + imageError, x, sy, WHITE, true);
		} else if (grid != null) {
			String len = commandLength > ImageText.COMMAND_BLOCK_LIMIT ? "§c" : commandLength > ImageText.CHAT_LIMIT ? "§e" : "§a";
			g.text(this.font, grid.cols() + " x " + grid.rows() + " pixels, " + colors + " colors, command " + len + commandLength,
					x, sy, GRAY, true);
			if (s.mode == Settings.Mode.TOOLTIP && s.fit && grid.cols() < s.width) {
				g.text(this.font, "§eMade smaller to fit your screen (Fit)", x, sy + 10, GRAY, true);
			}
		} else {
			g.text(this.font, "Pick a picture to start", x, sy, GRAY, true);
		}

		if (grid == null) {
			return;
		}
		int px = previewX();
		int top = TOP;
		int availW = this.width - px - 10;
		int availH = this.height - top - (s.mode == Settings.Mode.BOOK ? 32 : 8);
		if (s.mode == Settings.Mode.TOOLTIP) {
			drawTooltipPreview(g, px, top, availW, availH);
		} else {
			drawBookPreview(g, px, top, availW, availH);
		}
	}

	private void drawTooltipPreview(GuiGraphicsExtractor g, int x, int y, int availW, int availH) {
		List<FormattedCharSequence> lines = previewLines;
		int w = Math.max(1, previewW);
		int h = lines.size() * Pixels.TOOLTIP_LINE + 2;
		float scale = Math.min(1f, Math.min((float) (availW - 8) / w, (float) (availH - 8) / h));
		push(g, x, y, scale);
		g.fill(-4, -4, w + 4, h + 2, 0xF0100010);
		g.outline(-3, -3, w + 6, h + 4, 0x505000FF);
		int ly = 0;
		for (int i = 0; i < lines.size(); i++) {
			g.text(this.font, lines.get(i), 0, ly, WHITE, true);
			ly += Pixels.TOOLTIP_LINE + (i == 0 ? 2 : 0);
		}
		pop(g);
		if (scale < 1f) {
			g.text(this.font, "Preview at " + Math.round(scale * 100) + "% size", x, this.height - 10, GRAY, true);
		}
	}

	private void drawBookPreview(GuiGraphicsExtractor g, int x, int y, int availW, int availH) {
		int pageW = Pixels.PAGE_WIDTH + 16;
		int pageH = Pixels.PAGE_LINES * Pixels.BOOK_LINE + 26;
		float scale = Math.max(0.5f, Math.min(2f, Math.min((float) availW / pageW, (float) availH / pageH)));
		push(g, x, y, scale);
		g.fill(0, 0, pageW, pageH, 0xFFF3EBD5);
		g.outline(0, 0, pageW, pageH, 0xFF8B6B3D);
		String count = "Page " + (page + 1) + " of " + pages.size();
		g.text(this.font, count, pageW - 8 - this.font.width(count), 6, 0xFF000000, false);
		if (page < pages.size()) {
			int ly = 18;
			for (FormattedCharSequence line : this.font.split(pages.get(page), Pixels.PAGE_WIDTH)) {
				g.text(this.font, line, 8, ly, 0xFF000000, false);
				ly += Pixels.BOOK_LINE;
			}
		}
		pop(g);
		g.centeredText(this.font, (page + 1) + " / " + pages.size(), x + 85, this.height - 20, WHITE);
	}

	static void push(GuiGraphicsExtractor g, float x, float y, float scale) {
		//? if >=1.21.6 {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		//?} else {
		/*g.pose().pushPose();
		g.pose().translate(x, y, 0);
		g.pose().scale(scale, scale, 1);
		*///?}
	}

	static void pop(GuiGraphicsExtractor g) {
		//? if >=1.21.6 {
		g.pose().popMatrix();
		//?} else {
		/*g.pose().popPose();
		*///?}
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
