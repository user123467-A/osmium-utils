package imagetext;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

/**
 * Turns a picture into rows of colored text characters: each character is one "pixel".
 * Neighbors with the same color share one piece of text, and see-through pixels become
 * spaces (normal and bold spaces, 4 and 5 pixels wide, add up to the pixel width).
 */
public final class Pixels {
	public static final int MAX_WIDTH = 200;
	/** Lore holds at most 256 lines. */
	public static final int MAX_ROWS = 256;
	public static final int MAX_BOOK_PAGES = 20;
	/** A book page is 114 pixels wide and 14 lines tall. */
	public static final int PAGE_WIDTH = 114;
	public static final int PAGE_LINES = 14;
	/** Tooltip rows are 10 pixels apart, book lines 9. */
	public static final int TOOLTIP_LINE = 10;
	public static final int BOOK_LINE = 9;
	public static final int CLEAR = -1;
	/** Used for see-through pixels when no mix of spaces is exactly as wide as them. */
	private static final int TOOLTIP_BACKGROUND = 0x100010;

	private Pixels() {
	}

	/** The picture as a grid of 0xRRGGBB colors, or {@link #CLEAR}. */
	public record Grid(int[][] colors, int cols, int rows, String pixel, int advance) {
	}

	public static BufferedImage load(Path path) throws IOException {
		BufferedImage image;
		try (InputStream in = Files.newInputStream(path)) {
			image = ImageIO.read(in);
		}
		if (image == null) {
			throw new IOException("Not a picture this can read (use PNG, JPG, GIF or BMP)");
		}
		return shrink(image);
	}

	/** Biggest side kept from a picture: far more than any grid uses, and small enough to make grids fast. */
	private static final int MAX_SIDE = 1024;

	/** Big photos are averaged down once here, so changing the size or colors doesn't read every original pixel. */
	private static BufferedImage shrink(BufferedImage image) {
		int w = image.getWidth();
		int h = image.getHeight();
		double f = Math.min(1.0, (double) MAX_SIDE / Math.max(w, h));
		int nw = Math.max(1, (int) Math.round(w * f));
		int nh = Math.max(1, (int) Math.round(h * f));
		BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
		java.awt.Graphics2D g = out.createGraphics();
		try {
			java.awt.Image source = f < 1.0 ? image.getScaledInstance(nw, nh, java.awt.Image.SCALE_AREA_AVERAGING) : image;
			g.drawImage(source, 0, 0, null);
		} finally {
			g.dispose();
		}
		return out;
	}

	/** Pixel width of one character in the game font. */
	public static int advance(String pixel) {
		return Math.max(1, Minecraft.getInstance().font.width(pixel));
	}

	/** The grid for tooltip mode: {@code cols} wide, as many rows as keep the picture's shape. */
	public static Grid tooltipGrid(BufferedImage image, Settings s) {
		String pixel = s.pixelChar();
		int adv = advance(pixel);
		int cols = Math.max(1, Math.min(MAX_WIDTH, s.width));
		int maxRows = MAX_ROWS;
		if (s.fit) {
			cols = Math.min(cols, fitCols(adv));
			maxRows = Math.min(maxRows, fitRows());
		}
		int rows = rowsFor(image, cols, adv, TOOLTIP_LINE);
		if (rows > maxRows) {
			rows = maxRows;
			cols = Math.min(cols, colsFor(image, rows, adv, TOOLTIP_LINE));
		}
		return grid(image, cols, rows, pixel, adv, s.levels());
	}

	/** Most pixels per row whose tooltip still fits your screen's width at your GUI scale. */
	public static int fitCols(int adv) {
		int screenW = Minecraft.getInstance().getWindow().getGuiScaledWidth();
		return Math.max(4, (screenW - 16) / adv);
	}

	/** Most rows whose tooltip (plus the item name line) still fits your screen's height. */
	public static int fitRows() {
		int screenH = Minecraft.getInstance().getWindow().getGuiScaledHeight();
		return Math.max(4, (screenH - 28) / TOOLTIP_LINE);
	}

	/** The grid for book mode: fits the page width, and at most 14 lines per page. */
	public static Grid bookGrid(BufferedImage image, Settings s) {
		String pixel = s.pixelChar();
		int adv = advance(pixel);
		int maxCols = maxBookCols(adv);
		int cols = s.bookWidth <= 0 ? maxCols : Math.min(s.bookWidth, maxCols);
		int maxRows = PAGE_LINES * Math.max(1, s.bookPages);
		int rows = rowsFor(image, cols, adv, BOOK_LINE);
		if (rows > maxRows) {
			rows = maxRows;
			cols = Math.min(cols, colsFor(image, rows, adv, BOOK_LINE));
		}
		return grid(image, cols, rows, pixel, adv, s.levels());
	}

	public static int maxBookCols(int advance) {
		return Math.max(1, PAGE_WIDTH / advance);
	}

	private static int rowsFor(BufferedImage image, int cols, int adv, int lineHeight) {
		double rows = (double) cols * image.getHeight() / image.getWidth() * adv / lineHeight;
		return Math.max(1, (int) Math.round(rows));
	}

	private static int colsFor(BufferedImage image, int rows, int adv, int lineHeight) {
		double cols = (double) rows * image.getWidth() / image.getHeight() * lineHeight / adv;
		return Math.max(1, (int) Math.round(cols));
	}

	/** Averages the picture into cols x rows cells; mostly see-through cells are CLEAR. */
	public static Grid grid(BufferedImage image, int cols, int rows, String pixel, int adv, int levels) {
		int w = image.getWidth();
		int h = image.getHeight();
		int[][] out = new int[rows][cols];
		int[] argbs = image.getRGB(0, 0, w, h, null, 0, w); // one read instead of one call per pixel
		for (int cy = 0; cy < rows; cy++) {
			int y0 = (int) Math.floor((double) cy * h / rows);
			int y1 = Math.max(y0 + 1, (int) Math.ceil((double) (cy + 1) * h / rows));
			for (int cx = 0; cx < cols; cx++) {
				int x0 = (int) Math.floor((double) cx * w / cols);
				int x1 = Math.max(x0 + 1, (int) Math.ceil((double) (cx + 1) * w / cols));
				long r = 0, g = 0, b = 0, a = 0;
				int n = 0;
				for (int y = y0; y < Math.min(y1, h); y++) {
					for (int x = x0; x < Math.min(x1, w); x++) {
						int argb = argbs[y * w + x];
						int alpha = argb >>> 24;
						r += (long) ((argb >> 16) & 0xFF) * alpha;
						g += (long) ((argb >> 8) & 0xFF) * alpha;
						b += (long) (argb & 0xFF) * alpha;
						a += alpha;
						n++;
					}
				}
				if (n == 0 || a / n < 128) {
					out[cy][cx] = CLEAR;
				} else {
					out[cy][cx] = quantize((int) (r / a), levels) << 16 | quantize((int) (g / a), levels) << 8 | quantize((int) (b / a), levels);
				}
			}
		}
		return new Grid(out, cols, rows, pixel, adv);
	}

	private static int quantize(int v, int levels) {
		if (levels < 2) {
			return v;
		}
		int step = (int) Math.round(v * (levels - 1) / 255.0);
		return (int) Math.round(step * 255.0 / (levels - 1));
	}

	/** Distinct colors in the grid. */
	public static int colorCount(Grid grid) {
		java.util.Set<Integer> seen = new java.util.HashSet<>();
		for (int[] row : grid.colors()) {
			for (int c : row) {
				if (c != CLEAR) {
					seen.add(c);
				}
			}
		}
		return seen.size();
	}

	// ---- Text ----

	/** A run of same-colored pixels in one row. */
	public record Run(int color, int count) {
	}

	public static List<Run> runs(int[] row) {
		List<Run> out = new ArrayList<>();
		int end = row.length;
		while (end > 0 && row[end - 1] == CLEAR) {
			end--; // nothing to draw after the last pixel
		}
		int i = 0;
		while (i < end) {
			int j = i;
			while (j < end && row[j] == row[i]) {
				j++;
			}
			out.add(new Run(row[i], j - i));
			i = j;
		}
		return out;
	}

	/** Normal and bold spaces that add up to {@code width} pixels, or null if none do. */
	public static int[] spaces(int width) {
		Font font = Minecraft.getInstance().font;
		int normal = font.width(" ");
		int bold = font.width(Component.literal(" ").withStyle(ChatFormatting.BOLD));
		for (int b = 0; b * bold <= width; b++) {
			int rest = width - b * bold;
			if (normal > 0 && rest % normal == 0) {
				return new int[] {rest / normal, b};
			}
		}
		return null;
	}

	/** One tooltip row: italic off (lore is italic by default) and, unless wanted, no shadow. */
	public static MutableComponent tooltipRow(Grid grid, int y, boolean shadow) {
		Style root = Style.EMPTY.withItalic(false).withColor(ChatFormatting.WHITE);
		//? if >=1.21.4 {
		if (!shadow) {
			root = root.withShadowColor(0);
		}
		//?}
		MutableComponent line = Component.empty().withStyle(root);
		appendRow(line, grid, y, TOOLTIP_BACKGROUND);
		return line;
	}

	public static List<Component> tooltipRows(Grid grid, boolean shadow) {
		List<Component> out = new ArrayList<>();
		for (int y = 0; y < grid.rows(); y++) {
			out.add(tooltipRow(grid, y, shadow));
		}
		return out;
	}

	/** The pages of the picture: 14 rows each, joined with line breaks. */
	public static List<Component> bookPages(Grid grid) {
		List<Component> pages = new ArrayList<>();
		for (int start = 0; start < grid.rows(); start += PAGE_LINES) {
			MutableComponent page = Component.empty();
			int end = Math.min(grid.rows(), start + PAGE_LINES);
			for (int y = start; y < end; y++) {
				appendRow(page, grid, y, 0xF3EBD5);
				if (y < end - 1) {
					page.append(Component.literal("\n"));
				}
			}
			pages.add(page);
		}
		return pages;
	}

	private static void appendRow(MutableComponent line, Grid grid, int y, int background) {
		for (Run run : runs(grid.colors()[y])) {
			if (run.color() == CLEAR) {
				int[] sp = spaces(run.count() * grid.advance());
				if (sp != null) {
					if (sp[0] > 0) {
						line.append(Component.literal(" ".repeat(sp[0])));
					}
					if (sp[1] > 0) {
						line.append(Component.literal(" ".repeat(sp[1])).withStyle(ChatFormatting.BOLD));
					}
					continue;
				}
				line.append(Component.literal(grid.pixel().repeat(run.count())).withStyle(Style.EMPTY.withColor(TextColor.fromRgb(background))));
				continue;
			}
			line.append(Component.literal(grid.pixel().repeat(run.count())).withStyle(Style.EMPTY.withColor(TextColor.fromRgb(run.color()))));
		}
	}

	/** The picture as book editor text (& codes), one page per entry. */
	public static List<String> bookCodes(Grid grid) {
		List<String> pages = new ArrayList<>();
		for (int start = 0; start < grid.rows(); start += PAGE_LINES) {
			StringBuilder sb = new StringBuilder();
			int end = Math.min(grid.rows(), start + PAGE_LINES);
			for (int y = start; y < end; y++) {
				for (Run run : runs(grid.colors()[y])) {
					int[] sp = run.color() == CLEAR ? spaces(run.count() * grid.advance()) : null;
					if (sp != null) {
						sb.append("&r").append(" ".repeat(sp[0]));
						if (sp[1] > 0) {
							sb.append("&l").append(" ".repeat(sp[1])).append("&r");
						}
					} else {
						int color = run.color() == CLEAR ? 0xF3EBD5 : run.color();
						sb.append(String.format("&#%06X", color)).append(grid.pixel().repeat(run.count()));
					}
				}
				if (y < end - 1) {
					sb.append('\n');
				}
			}
			pages.add(sb.toString());
		}
		return pages;
	}
}
