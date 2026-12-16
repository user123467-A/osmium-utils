package statshud;

import java.awt.Color;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import statshud.PackMixer.Img;
import statshud.Ui.Btn;
import statshud.Ui.Control;
import statshud.Ui.Label;

/**
 * Create: pick any texture and draw on it pixel by pixel. Saved textures go on top
 * of every pack when you press Apply.
 */
public class TextureEditorScreen extends Screen {
	private static final int SIDEBAR_W = 110;
	private static final int RIGHT_W = 124;
	private static final int TOP = Ui.HEADER + Ui.GAP;
	private static final int BOTTOM = Ui.FOOTER + Ui.GAP;

	// Colors on the left, the picture in the middle, your textures on the right.

	private static int colorX() {
		return Ui.GAP + 6;
	}

	private static int midLeft() {
		return Ui.GAP + RIGHT_W + Ui.GAP + 6;
	}

	private int midRight() {
		return this.width - Ui.GAP - SIDEBAR_W - Ui.GAP - 6;
	}

	private int listX() {
		return this.width - Ui.GAP - SIDEBAR_W + 4;
	}

	public enum Tool {
		PEN("Pen"), ERASE("Erase"), FILL("Fill"), PICK("Pick"), LINE("Line");

		final String title;

		Tool(String title) {
			this.title = title;
		}
	}

	private enum Category {
		ALL("All types"), ITEMS("Items"), BLOCKS("Blocks"), ARMOR("Armor"), GUI("HUD & GUI"), PARTICLES("Particles"), MOBS("Mobs"),
		OTHER("Other");

		final String title;

		Category(String title) {
			this.title = title;
		}

		boolean has(String texture) {
			String folder = PackMixer.folder(texture);
			boolean armor = texture.contains("/equipment/") || texture.contains("/trims/");
			return switch (this) {
				case ALL -> true;
				case ITEMS -> folder.equals("item");
				case BLOCKS -> folder.equals("block");
				case ARMOR -> armor;
				case GUI -> folder.equals("gui");
				case PARTICLES -> folder.equals("particle");
				case MOBS -> folder.equals("entity") && !armor;
				case OTHER -> !armor && !List.of("item", "block", "gui", "particle", "entity").contains(folder);
			};
		}
	}

	// ---- editor state (static so it survives switching tabs) ----
	private static String texture;
	private static String fromSource = PackMixer.VANILLA;
	private static List<Img> frames = new ArrayList<>();
	private static int frame;
	private static int frameTime = 2;
	private static boolean dirty;
	private static final Deque<List<Img>> UNDO = new ArrayDeque<>();
	private static final Deque<List<Img>> REDO = new ArrayDeque<>();
	public static Tool tool = Tool.PEN;
	private static boolean mirror;
	private static boolean grid = true;
	private static int color = 0xFFFFFFFF;
	private static final Set<Integer> RECENT = new LinkedHashSet<>();
	private static Category category = Category.ALL;
	private static String lastSearch = "";
	private static boolean browsing;
	private int toolRows = 1;
	private EditBox nameBox;

	private final List<Control> controls = new ArrayList<>();
	private EditBox search;
	private EditBox hexBox;
	private List<String> browseShown = List.of();
	private int browseScroll;
	private int listScroll;
	private String status = "";
	private int statusColor = Ui.GRAY;
	private boolean settingHex;

	// mouse state
	private boolean painting;
	private boolean strokeErase;
	private int lineX0 = -1;
	private int lineY0 = -1;
	private int hoverX = -1;
	private int hoverY = -1;
	private int dragging; // 1 = colour square, 2 = hue bar, 3 = opacity bar

	public TextureEditorScreen() {
		super(Component.literal("Create"));
	}

	/** Closing the window builds pack changes made in the other tabs. */
	@Override
	public void onClose() {
		if (PackMixer.unapplied()) {
			PackMixer.apply();
		}
		super.onClose();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// ------------------------------------------------------------------ opening textures

	/** Starts editing a texture, from the given pack's version of it. */
	public void openTexture(String path, String sourceId) {
		Img img = PackMixer.imageNow(sourceId, path);
		if (img == null) {
			img = PackMixer.imageNow(PackMixer.VANILLA, path);
			sourceId = PackMixer.VANILLA;
		}
		if (img == null) {
			status = "Could not read that texture";
			return;
		}
		texture = path;
		fromSource = sourceId;
		byte[] meta = PackMixer.meta(sourceId, path);
		int fh = PackMixer.frameHeight(img, meta);
		frameTime = PackMixer.frameTime(meta);
		frames = new ArrayList<>();
		for (int y = 0; y + fh <= img.h; y += fh) {
			Img f = new Img(img.w, fh);
			System.arraycopy(img.argb, y * img.w, f.argb, 0, img.w * fh);
			frames.add(f);
		}
		frame = 0;
		UNDO.clear();
		REDO.clear();
		dirty = false;
		browsing = false;
	}

	/** Your own version if you made one, else what you use now (your pick, or vanilla). */
	private void openFromBrowser(String path) {
		openTexture(path, PackMixer.own().contains(path) ? PackMixer.OWN : PackMixer.pick(path));
		rebuildWidgets();
	}

	public static Img current() {
		return frames.isEmpty() ? null : frames.get(frame);
	}

	public static String editing() {
		return texture;
	}

	// ------------------------------------------------------------------ layout

	@Override
	protected void init() {
		controls.clear();
		Ui.lastTab = Ui.Tab.CREATE;
		Ui.tabs(controls, this.width, Ui.Tab.CREATE);

		// Side bar: your textures
		controls.add(new Btn(listX(), TOP + 4, SIDEBAR_W - 8, 14, () -> "+ New texture", () -> browsing, () -> {
			browsing = true;
			rebuildWidgets();
		}));
		int y = TOP + 36;
		List<String> own = new ArrayList<>(PackMixer.own());
		for (int i = listScroll; i < own.size() && y < this.height - BOTTOM - 14; i++) {
			String path = own.get(i);
			controls.add(new OwnRow(listX(), y, SIDEBAR_W - 8, path));
			y += 13;
		}

		int by = this.height - Ui.FOOTER + 2;
		controls.add(new Btn(this.width - Ui.GAP - 60, by, 60, 14, () -> "Apply", PackMixer::unapplied, () -> {
			setStatus("Applying...", Ui.WARN);
			PackMixer.apply().whenComplete((v, e) -> setStatus(PackMixer.lastMessage(), Ui.OK));
		}));

		hexBox = null;
		search = null;
		if (browsing || texture == null) {
			layoutBrowser();
		} else {
			layoutEditor();
		}
	}

	private final class OwnRow extends Control {
		final String path;

		OwnRow(int x, int y, int w, String path) {
			super(x, y, w, 12);
			this.path = path;
		}

		@Override
		public void draw(GuiGraphicsExtractor g, boolean hovered) {
			boolean on = path.equals(texture) && !browsing;
			if (on) {
				Ui.box(g, x, y, w, h, Ui.BUTTON_ACTIVE);
			} else if (hovered) {
				Ui.box(g, x, y, w, h, Ui.CELL_BG);
			}
			String named = PackMixer.get().names.get(path);
			g.text(font, Ui.fit(named != null ? named : PackMixer.prettyName(path), w - 12), x + 2, y + 2,
					PackMixer.pick(path).equals(PackMixer.OWN) ? Ui.WHITE : Ui.GRAY, false);
			g.text(font, "x", x + w - 6, y + 2, hovered ? Ui.RED : Ui.DARK_GRAY, false);
		}

		@Override
		public void click(double mx, double my, int button) {
			if (mx >= x + w - 9) {
				try {
					PackMixer.deleteOwn(path);
					setStatus("Deleted. Apply to remove it from the game.", Ui.WARN);
				} catch (IOException e) {
					setStatus("Could not delete: " + e.getMessage(), Ui.RED);
				}
				if (path.equals(texture)) {
					texture = null;
				}
			} else {
				openTexture(path, PackMixer.OWN);
			}
			rebuildWidgets();
		}
	}

	// ---- browser ----

	private void layoutBrowser() {
		int left = midLeft();
		int right = midRight();
		controls.add(new Label(left, TOP + 5, "New texture", Ui.WHITE));
		int typeW = 70;
		search = new EditBox(font, left, TOP + 17, right - left - typeW - 4, 13, Component.literal("Search"));
		search.setHint(Component.literal("Search, e.g. sword").withStyle(s -> s.withColor(Ui.DARK_GRAY & 0xFFFFFF)));
		search.setValue(lastSearch);
		search.setResponder(v -> {
			lastSearch = v;
			browseScroll = 0;
			filterBrowser();
		});
		addRenderableWidget(search);
		setFocused(search);
		controls.add(new Btn(right - typeW, TOP + 17, typeW, 13, () -> category.title + " \u25b8", () -> false, () -> {
			category = Category.values()[(category.ordinal() + 1) % Category.values().length];
			browseScroll = 0;
			filterBrowser();
		}));
		browseTop = TOP + 34;
		filterBrowser();
		if (texture != null) {
			controls.add(new Btn(colorX(), TOP + 4, RIGHT_W - 12, 14, "Back to editor", () -> {
				browsing = false;
				rebuildWidgets();
			}));
		}
	}

	private int browseTop;

	/** Nothing is listed until you type at least 2 letters, so only what you look for gets loaded. */
	private static final int MIN_SEARCH = 2;
	private static final int MAX_RESULTS = 60;
	private boolean tooMany;

	private void filterBrowser() {
		String query = search == null ? "" : search.getValue().toLowerCase(Locale.ROOT).strip().replace(' ', '_');
		List<String> out = new ArrayList<>();
		tooMany = false;
		PackMixer.Source vanilla = PackMixer.source(PackMixer.VANILLA);
		if (vanilla != null && query.length() >= MIN_SEARCH) {
			for (String t : vanilla.textures()) {
				String name = t.substring(t.lastIndexOf('/') + 1);
				if (name.contains(query) && category.has(t)) {
					if (out.size() >= MAX_RESULTS) {
						tooMany = true;
						break;
					}
					out.add(t);
				}
			}
			// Names that start with the search first, then shortest names.
			out.sort(java.util.Comparator.comparing((String t) -> !t.substring(t.lastIndexOf('/') + 1).startsWith(query))
					.thenComparingInt(String::length));
		}
		browseShown = out;
		browseScroll = Math.clamp(browseScroll, 0, Math.max(0, out.size() - browseRows()));
	}

	private static final int BROWSE_ROW = 18;

	private int browseRows() {
		return Math.max(1, (this.height - BOTTOM - 4 - browseTop) / BROWSE_ROW);
	}

	// ---- editor ----

	private void layoutEditor() {
		int left = midLeft();
		int y = TOP + 4;
		controls.add(new Btn(left, y, 34, 13, "Back", () -> {
			browsing = true;
			rebuildWidgets();
		}));
		int nameW = midRight() - (left + 38);
		// Name box: call your texture what you like. The grey hint says which texture it replaces.
		nameBox = new EditBox(font, left + 38, y, nameW, 13, Component.literal("Name"));
		nameBox.setMaxLength(40);
		nameBox.setHint(Component.literal("Name: " + PackMixer.prettyName(texture)).withStyle(st -> st.withColor(Ui.DARK_GRAY & 0xFFFFFF)));
		nameBox.setValue(PackMixer.get().names.getOrDefault(texture, ""));
		nameBox.moveCursorToStart(false);
		nameBox.setResponder(v -> PackMixer.setOwnName(texture, v));
		addRenderableWidget(nameBox);
		y += 16;
		int x = left;
		for (Tool t : Tool.values()) {
			int w = font.width(t.title) + 8;
			controls.add(new Btn(x, y, w, 13, () -> t.title, () -> tool == t, () -> tool = t));
			x += w + 2;
		}
		// Mirror, Grid, Undo and Redo go on the same row if they fit, else under the tools.
		int limit = midRight();
		int need = font.width("Mirror") + font.width("Grid") + font.width("Undo") + font.width("Redo") + 42;
		if (x + 4 + need > limit) {
			x = left;
			y += 15;
			toolRows = 2;
		} else {
			x += 4;
			toolRows = 1;
		}
		controls.add(new Btn(x, y, font.width("Mirror") + 8, 13, () -> "Mirror", () -> mirror, () -> mirror = !mirror));
		x += font.width("Mirror") + 10;
		controls.add(new Btn(x, y, font.width("Grid") + 8, 13, () -> "Grid", () -> grid, () -> grid = !grid));
		x += font.width("Grid") + 14;
		controls.add(new Btn(x, y, font.width("Undo") + 8, 13, "Undo", this::undo));
		x += font.width("Undo") + 10;
		controls.add(new Btn(x, y, font.width("Redo") + 8, 13, "Redo", this::redo));

		// Frames under the canvas
		int fy = this.height - BOTTOM - 28;
		controls.add(new Btn(left, fy, 14, 14, "+", this::addFrame));
		controls.add(new Btn(left + 16, fy, 14, 14, "-", this::removeFrame));
		controls.add(new Btn(left + 34, fy, 50, 14, () -> "Speed " + frameTime, () -> false, () -> {
			frameTime = frameTime >= 20 ? 1 : frameTime + 1;
			dirty = true;
		}));

		// Colour panel
		int rx = colorX();
		int ry = TOP + 4;
		hexBox = new EditBox(font, rx + 22, ry + 12, RIGHT_W - 34, 13, Component.literal("hex"));
		hexBox.setMaxLength(9);
		hexBox.setResponder(v -> {
			if (settingHex) {
				return;
			}
			String hex = v.startsWith("#") ? v.substring(1) : v;
			try {
				if (hex.length() == 6) {
					setColor(0xFF000000 | Integer.parseInt(hex, 16), false);
				} else if (hex.length() == 8) {
					setColor((int) Long.parseLong(hex, 16), false);
				}
			} catch (NumberFormatException e) {
				// not a colour yet
			}
		});
		addRenderableWidget(hexBox);
		updateHex();
		int half = (RIGHT_W - 16) / 2;
		controls.add(new Btn(rx, this.height - BOTTOM - 20, half, 14, () -> dirty ? "Save" : "Saved", () -> dirty,
				this::saveTexture));
		controls.add(new Btn(rx + half + 4, this.height - BOTTOM - 20, half, 14, "Close", () -> {
			texture = null;
			browsing = true;
			rebuildWidgets();
		}));
	}

	// ------------------------------------------------------------------ canvas geometry

	/** x, y, cell size of the canvas. */
	private int[] canvas() {
		Img img = current();
		int left = midLeft();
		int top = TOP + 38 + (toolRows - 1) * 15;
		int w = midRight() - left;
		int h = this.height - BOTTOM - 33 - top;
		int cell = Math.max(1, Math.min(w / img.w, h / img.h));
		int cx = left + (w - cell * img.w) / 2;
		return new int[] {cx, top, cell};
	}

	public int[] canvasForTests() {
		return canvas();
	}

	private int[] pixelAt(double mx, double my) {
		Img img = current();
		if (img == null || browsing) {
			return null;
		}
		int[] c = canvas();
		int px = (int) Math.floor((mx - c[0]) / c[2]);
		int py = (int) Math.floor((my - c[1]) / c[2]);
		if (px < 0 || py < 0 || px >= img.w || py >= img.h) {
			return null;
		}
		return new int[] {px, py};
	}

	// ------------------------------------------------------------------ drawing on the picture

	private void remember() {
		List<Img> copy = new ArrayList<>();
		for (Img f : frames) {
			copy.add(f.copy());
		}
		UNDO.push(copy);
		while (UNDO.size() > 100) {
			UNDO.removeLast();
		}
		REDO.clear();
		dirty = true;
	}

	private void undo() {
		if (UNDO.isEmpty()) {
			return;
		}
		REDO.push(frames);
		frames = UNDO.pop();
		frame = Math.min(frame, frames.size() - 1);
		dirty = true;
	}

	private void redo() {
		if (REDO.isEmpty()) {
			return;
		}
		UNDO.push(frames);
		frames = REDO.pop();
		frame = Math.min(frame, frames.size() - 1);
		dirty = true;
	}

	/** Paints one pixel (and its mirror image when Mirror is on). */
	public static void plot(int x, int y, int argb) {
		Img img = current();
		if (img == null || x < 0 || y < 0 || x >= img.w || y >= img.h) {
			return;
		}
		img.set(x, y, argb);
		if (mirror) {
			img.set(img.w - 1 - x, y, argb);
		}
	}

	private static void line(int x0, int y0, int x1, int y1, int argb) {
		int dx = Math.abs(x1 - x0);
		int dy = -Math.abs(y1 - y0);
		int sx = x0 < x1 ? 1 : -1;
		int sy = y0 < y1 ? 1 : -1;
		int err = dx + dy;
		while (true) {
			plot(x0, y0, argb);
			if (x0 == x1 && y0 == y1) {
				return;
			}
			int e2 = 2 * err;
			if (e2 >= dy) {
				err += dy;
				x0 += sx;
			}
			if (e2 <= dx) {
				err += dx;
				y0 += sy;
			}
		}
	}

	private static void fill(int x, int y, int argb) {
		Img img = current();
		int target = img.get(x, y);
		if (target == argb) {
			return;
		}
		Deque<int[]> todo = new ArrayDeque<>();
		todo.push(new int[] {x, y});
		while (!todo.isEmpty()) {
			int[] p = todo.pop();
			if (p[0] < 0 || p[1] < 0 || p[0] >= img.w || p[1] >= img.h || img.get(p[0], p[1]) != target) {
				continue;
			}
			img.set(p[0], p[1], argb);
			todo.push(new int[] {p[0] + 1, p[1]});
			todo.push(new int[] {p[0] - 1, p[1]});
			todo.push(new int[] {p[0], p[1] + 1});
			todo.push(new int[] {p[0], p[1] - 1});
		}
	}

	/** Uses the current tool at a pixel, as a click would. Public so tests can draw. */
	public void useTool(int px, int py, boolean erase) {
		switch (tool) {
			case PEN -> {
				remember();
				plot(px, py, erase ? 0 : color);
			}
			case ERASE -> {
				remember();
				plot(px, py, 0);
			}
			case FILL -> {
				remember();
				fill(px, py, erase ? 0 : color);
			}
			case PICK -> setColor(current().get(px, py), true);
			case LINE -> {
				lineX0 = px;
				lineY0 = py;
			}
		}
	}

	public void addFrame() {
		remember();
		frames.add(frame + 1, current().copy());
		frame++;
	}

	private void removeFrame() {
		if (frames.size() <= 1) {
			return;
		}
		remember();
		frames.remove(frame);
		frame = Math.min(frame, frames.size() - 1);
	}

	public void saveTexture() {
		try {
			PackMixer.saveOwn(texture, frames, frameTime);
			dirty = false;
			setStatus("Saved. Press Apply to see it in the game.", Ui.OK);
			rebuildWidgets();
		} catch (IOException e) {
			setStatus("Could not save: " + e.getMessage(), Ui.RED);
		}
	}

	// ------------------------------------------------------------------ colour

	private static float[] hsv() {
		return Color.RGBtoHSB((color >> 16) & 0xFF, (color >> 8) & 0xFF, color & 0xFF, null);
	}

	private static float hue = 0f;
	private static float sat = 0f;
	private static float val = 1f;

	private void setColor(int argb, boolean updateBox) {
		color = argb;
		float[] h = hsv();
		if (h[1] > 0 && h[2] > 0) {
			hue = h[0];
		}
		sat = h[1];
		val = h[2];
		if (updateBox) {
			updateHex();
		}
	}

	private void setFromHsv(int alpha) {
		color = (alpha << 24) | (Color.HSBtoRGB(hue, sat, val) & 0xFFFFFF);
		updateHex();
	}

	private void updateHex() {
		if (hexBox != null) {
			settingHex = true;
			int a = color >>> 24;
			hexBox.setValue(a == 255 ? String.format(Locale.ROOT, "#%06X", color & 0xFFFFFF)
					: String.format(Locale.ROOT, "#%08X", color));
			settingHex = false;
		}
	}

	private void useColor() {
		RECENT.remove(color);
		RECENT.add(color);
		while (RECENT.size() > 12) {
			RECENT.remove(RECENT.iterator().next());
		}
	}

	/** x, y, w, h of the saturation/brightness square, the hue bar and the opacity bar. */
	private int[][] pickerAreas() {
		int rx = colorX();
		int w = RIGHT_W - 12;
		int y = TOP + 30;
		return new int[][] {{rx, y, w, 50}, {rx, y + 54, w, 7}, {rx, y + 64, w, 7}};
	}

	private void pickAt(int area, double mx, double my) {
		int[] a = pickerAreas()[area - 1];
		float fx = (float) Math.clamp((mx - a[0]) / (a[2] - 1), 0, 1);
		float fy = (float) Math.clamp((my - a[1]) / (a[3] - 1), 0, 1);
		int alpha = color >>> 24;
		switch (area) {
			case 1 -> {
				sat = fx;
				val = 1 - fy;
			}
			case 2 -> hue = fx;
			default -> alpha = Math.round(fx * 255);
		}
		setFromHsv(alpha);
	}

	// ------------------------------------------------------------------ input

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x();
		double my = event.y();
		for (Control control : List.copyOf(controls)) {
			if (control.contains(mx, my)) {
				setFocused(null);
				control.click(mx, my, event.button());
				return true;
			}
		}
		if (browsing || texture == null) {
			int left = midLeft();
			int right = midRight();
			if (mx >= left && mx < right && my >= browseTop) {
				int index = browseScroll + (int) ((my - browseTop) / BROWSE_ROW);
				if ((my - browseTop) / BROWSE_ROW < browseRows() && index < browseShown.size()) {
					openFromBrowser(browseShown.get(index));
					return true;
				}
			}
			return super.mouseClicked(event, doubleClick);
		}
		// Colour picker
		int[][] areas = pickerAreas();
		for (int i = 0; i < areas.length; i++) {
			int[] a = areas[i];
			if (mx >= a[0] && mx < a[0] + a[2] && my >= a[1] && my < a[1] + a[3]) {
				dragging = i + 1;
				pickAt(dragging, mx, my);
				setFocused(null);
				return true;
			}
		}
		// Recent colours and the colours in this texture
		Integer swatch = swatchAt(mx, my);
		if (swatch != null) {
			setColor(swatch, true);
			return true;
		}
		// Frames
		int fx = midLeft() + 90;
		int fy = this.height - BOTTOM - 28;
		if (my >= fy && my < fy + 16 && mx >= fx) {
			int index = (int) ((mx - fx) / 18);
			if (index < frames.size()) {
				frame = index;
				return true;
			}
		}
		// Canvas
		int[] p = pixelAt(mx, my);
		if (p != null) {
			setFocused(null);
			boolean erase = event.button() == 1;
			painting = true;
			strokeErase = erase;
			if (tool != Tool.PICK) {
				useColor();
			}
			useTool(p[0], p[1], erase);
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (dragging > 0) {
			pickAt(dragging, event.x(), event.y());
			return true;
		}
		if (painting && (tool == Tool.PEN || tool == Tool.ERASE)) {
			int[] p = pixelAt(event.x(), event.y());
			if (p != null) {
				plot(p[0], p[1], tool == Tool.ERASE || strokeErase ? 0 : color);
			}
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (tool == Tool.LINE && lineX0 >= 0) {
			int[] p = pixelAt(event.x(), event.y());
			if (p != null) {
				remember();
				line(lineX0, lineY0, p[0], p[1], strokeErase ? 0 : color);
			}
			lineX0 = -1;
		}
		painting = false;
		dragging = 0;
		return super.mouseReleased(event);
	}

	@Override
	public void mouseMoved(double mx, double my) {
		int[] p = pixelAt(mx, my);
		hoverX = p == null ? -1 : p[0];
		hoverY = p == null ? -1 : p[1];
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		if (mx > midRight() + 6) {
			listScroll = Math.clamp(listScroll - (int) Math.signum(sy), 0, Math.max(0, PackMixer.own().size() - 1));
			rebuildWidgets();
		} else if (browsing || texture == null) {
			browseScroll = Math.clamp(browseScroll - (int) Math.signum(sy) * 3, 0, Math.max(0, browseShown.size() - browseRows()));
		}
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (!browsing && texture != null && (event.hasControlDownWithQuirk() || ctrlHeld())) { // Ctrl (Cmd on Mac)
			if (event.key() == InputConstants.KEY_Z) {
				undo();
				return true;
			}
			if (event.key() == InputConstants.KEY_Y) {
				redo();
				return true;
			}
			if (event.key() == InputConstants.KEY_S) {
				saveTexture();
				return true;
			}
		}
		return super.keyPressed(event);
	}

	private static boolean ctrlHeld() {
		return InputConstants.isKeyDown(InputConstants.KEY_LCONTROL) || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL);
	}

	private void setStatus(String text, int c) {
		status = text;
		statusColor = c;
	}

	// ------------------------------------------------------------------ drawing

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		g.fill(0, 0, this.width, this.height, Ui.BACK);
		g.fill(0, 0, this.width, Ui.HEADER, Ui.PANEL);
		int h = this.height - BOTTOM - TOP;
		Ui.panel(g, Ui.GAP, TOP, RIGHT_W, h);
		Ui.panel(g, midLeft() - 6, TOP, midRight() - midLeft() + 12, h);
		Ui.panel(g, listX() - 4, TOP, SIDEBAR_W, h);

		Ui.heading(g, "My textures", listX(), TOP + 24);
		if (PackMixer.own().isEmpty()) {
			g.text(font, "None yet. What you", listX(), TOP + 38, Ui.DARK_GRAY, false);
			g.text(font, "save shows up here.", listX(), TOP + 48, Ui.DARK_GRAY, false);
		}

		if (browsing || texture == null) {
			drawBrowser(g, mouseX, mouseY);
			drawCreateHelp(g);
		} else {
			drawEditor(g, mouseX, mouseY);
		}
		for (Control control : controls) {
			control.draw(g, control.contains(mouseX, mouseY));
		}
		if (!status.isEmpty()) {
			g.text(font, Ui.fit(status, this.width - 80), Ui.GAP + 2, this.height - Ui.FOOTER + 5, statusColor, false);
		}
	}

	private void drawCreateHelp(GuiGraphicsExtractor g) {
		int x = colorX();
		int y = texture != null ? TOP + 26 : TOP + 8;
		Ui.heading(g, "Draw your own", x, y);
		String[] lines = {"Search a texture and", "draw over it. Or pick", "one in Gear and press", "Edit texture.", "",
				"Yours go on top of", "every pack once you", "press Apply."};
		for (int i = 0; i < lines.length; i++) {
			g.text(font, lines[i], x, y + 13 + i * 10, Ui.DARK_GRAY, false);
		}
	}

	private void drawBrowser(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int left = midLeft();
		int right = midRight();
		String query = search == null ? "" : search.getValue().strip();
		if (query.length() < MIN_SEARCH) {
			String[] lines = {"Type what you want to make,", "like sword, stone, zombie", "or heart.", "",
					"Only what you search for", "is loaded, so it stays fast."};
			for (int i = 0; i < lines.length; i++) {
				g.text(font, lines[i], left, browseTop + 4 + i * 10, Ui.DARK_GRAY, false);
			}
			return;
		}
		for (int i = 0; i < browseRows() && browseScroll + i < browseShown.size(); i++) {
			String t = browseShown.get(browseScroll + i);
			int y = browseTop + i * BROWSE_ROW;
			if (mouseX >= left && mouseX < right && mouseY >= y && mouseY < y + BROWSE_ROW) {
				Ui.box(g, left - 2, y, right - left + 2, BROWSE_ROW, Ui.CELL_BG);
			}
			String source = PackMixer.own().contains(t) ? PackMixer.OWN : PackMixer.pick(t);
			Img img = PackMixer.image(source, t);
			Ui.picture(g, img, PackMixer.frameHeight(source, t, img), left, y + 1, 16);
			g.text(font, Ui.fit(PackMixer.prettyName(t), right - left - 60), left + 21, y + 5, Ui.WHITE, false);
			String where = PackMixer.folder(t);
			g.text(font, where, right - font.width(where) - 2, y + 5, Ui.DARK_GRAY, false);
		}
		if (browseShown.isEmpty()) {
			g.text(font, "Nothing matches", left, browseTop + 4, Ui.DARK_GRAY, false);
		} else {
			String count = tooMany ? "First " + MAX_RESULTS + ", type more" : browseShown.size() + " found";
			g.text(font, count, right - font.width(count), TOP + 5, Ui.DARK_GRAY, false);
		}
	}

	private void drawEditor(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		Img img = current();
		int[] c = canvas();
		int cw = c[2] * img.w;
		int ch = c[2] * img.h;
		g.fill(c[0] - 1, c[1] - 1, c[0] + cw + 1, c[1] + ch + 1, Ui.BORDER);
		Ui.checker(g, c[0], c[1], cw, ch, Math.max(2, c[2] / 2));
		for (int y = 0; y < img.h; y++) {
			for (int x = 0; x < img.w; x++) {
				int col = img.get(x, y);
				if ((col >>> 24) != 0) {
					g.fill(c[0] + x * c[2], c[1] + y * c[2], c[0] + (x + 1) * c[2], c[1] + (y + 1) * c[2], col);
				}
			}
		}
		if (grid && c[2] >= 6) {
			for (int x = 1; x < img.w; x++) {
				g.fill(c[0] + x * c[2], c[1], c[0] + x * c[2] + 1, c[1] + ch, 0x30000000);
			}
			for (int y = 1; y < img.h; y++) {
				g.fill(c[0], c[1] + y * c[2], c[0] + cw, c[1] + y * c[2] + 1, 0x30000000);
			}
		}
		if (mirror) {
			g.fill(c[0] + cw / 2, c[1], c[0] + cw / 2 + 1, c[1] + ch, 0x807CC7F2);
		}
		// Line preview
		if (tool == Tool.LINE && lineX0 >= 0 && hoverX >= 0) {
			g.fill(c[0] + lineX0 * c[2], c[1] + lineY0 * c[2], c[0] + (lineX0 + 1) * c[2], c[1] + (lineY0 + 1) * c[2], 0x80FFFFFF);
			g.fill(c[0] + hoverX * c[2], c[1] + hoverY * c[2], c[0] + (hoverX + 1) * c[2], c[1] + (hoverY + 1) * c[2], 0x80FFFFFF);
		}
		if (hoverX >= 0) {
			g.outline(c[0] + hoverX * c[2], c[1] + hoverY * c[2], c[2], c[2], 0xFFFFFFFF);
			g.text(font, hoverX + "," + hoverY, c[0] + cw + 4, c[1], Ui.DARK_GRAY, false);
		}

		// Frames
		int fx = midLeft() + 90;
		int fy = this.height - BOTTOM - 28;
		for (int i = 0; i < frames.size() && fx + i * 18 + 16 < midRight(); i++) {
			int x = fx + i * 18;
			Ui.box(g, x, fy, 16, 16, i == frame ? Ui.BUTTON_ACTIVE : Ui.CELL_BG);
			Ui.picture(g, frames.get(i), 0, x + 1, fy + 1, 14);
		}
		g.text(font, Ui.fit(frames.size() == 1 ? "+ adds a frame to animate"
				: "Frame " + (frame + 1) + " of " + frames.size() + ", speed in ticks", midRight() - midLeft()),
				midLeft(), fy + 17, Ui.DARK_GRAY, false);

		drawColorPanel(g);
	}

	private void drawColorPanel(GuiGraphicsExtractor g) {
		int rx = colorX();
		int w = RIGHT_W - 12;
		Ui.heading(g, "Color", rx, TOP + 4);
		Ui.checker(g, rx, TOP + 13, 18, 11, 3);
		g.fill(rx, TOP + 13, rx + 18, TOP + 24, color);

		int[][] a = pickerAreas();
		// Saturation (left to right) and brightness (top to bottom) for the current hue.
		int[] sq = a[0];
		int steps = 24;
		for (int i = 0; i < steps; i++) {
			for (int j = 0; j < 10; j++) {
				int col = 0xFF000000 | Color.HSBtoRGB(hue, i / (float) (steps - 1), 1 - j / 9f);
				g.fill(sq[0] + i * sq[2] / steps, sq[1] + j * sq[3] / 10, sq[0] + (i + 1) * sq[2] / steps,
						sq[1] + (j + 1) * sq[3] / 10, col);
			}
		}
		int kx = sq[0] + Math.round(sat * (sq[2] - 1));
		int ky = sq[1] + Math.round((1 - val) * (sq[3] - 1));
		g.outline(kx - 2, ky - 2, 5, 5, val > 0.5f ? 0xFF000000 : 0xFFFFFFFF);
		int[] hb = a[1];
		for (int i = 0; i < hb[2]; i++) {
			g.fill(hb[0] + i, hb[1], hb[0] + i + 1, hb[1] + hb[3], 0xFF000000 | Color.HSBtoRGB(i / (float) hb[2], 1, 1));
		}
		int hx = hb[0] + Math.round(hue * (hb[2] - 1));
		g.fill(hx - 1, hb[1] - 1, hx + 2, hb[1] + hb[3] + 1, 0xFFFFFFFF);
		int[] ab = a[2];
		Ui.checker(g, ab[0], ab[1], ab[2], ab[3], 3);
		for (int i = 0; i < ab[2]; i++) {
			int alpha = Math.round(i * 255f / (ab[2] - 1));
			g.fill(ab[0] + i, ab[1], ab[0] + i + 1, ab[1] + ab[3], (alpha << 24) | (color & 0xFFFFFF));
		}
		int ax = ab[0] + Math.round((color >>> 24) / 255f * (ab[2] - 1));
		g.fill(ax - 1, ab[1] - 1, ax + 2, ab[1] + ab[3] + 1, 0xFFFFFFFF);
		g.text(font, "Opacity " + Math.round((color >>> 24) * 100 / 255f) + "%", rx, ab[1] + 10, Ui.DARK_GRAY, false);

		int y = ab[1] + 22;
		g.text(font, "Recent", rx, y, Ui.DARK_GRAY, false);
		drawSwatches(g, new ArrayList<>(RECENT).reversed(), rx, y + 9, w);
		y += 24;
		g.text(font, "In this texture", rx, y, Ui.DARK_GRAY, false);
		drawSwatches(g, palette(), rx, y + 9, w);

		// Preview, when there is room above the Save button
		y += 40;
		if (y + 44 > this.height - BOTTOM - 22) {
			return;
		}
		Ui.heading(g, "Preview", rx, y);
		Img img = current();
		int big = Math.min(32, Math.max(img.w, img.h) * 2);
		Ui.checker(g, rx, y + 10, big, big, 4);
		Ui.picture(g, img, 0, rx, y + 10, big);
		g.text(font, img.w + "x" + img.h, rx + big + 6, y + 12, Ui.DARK_GRAY, false);
		g.text(font, PackMixer.source(fromSource) == null ? fromSource : Ui.fit(PackMixer.source(fromSource).name(), w - big - 6),
				rx + big + 6, y + 22, Ui.DARK_GRAY, false);
	}

	private List<Integer> palette() {
		Set<Integer> colors = new LinkedHashSet<>();
		for (int c : current().argb) {
			if ((c >>> 24) != 0) {
				colors.add(c);
				if (colors.size() >= 14) {
					break;
				}
			}
		}
		return new ArrayList<>(colors);
	}

	private void drawSwatches(GuiGraphicsExtractor g, List<Integer> colors, int x, int y, int w) {
		int per = w / 8;
		for (int i = 0; i < colors.size() && i < 14; i++) {
			int sx = x + (i % 7) * (per + 1);
			int sy = y + (i / 7) * 8;
			g.fill(sx, sy, sx + per - 1, sy + 7, colors.get(i) | 0xFF000000);
		}
	}

	private Integer swatchAt(double mx, double my) {
		int rx = colorX();
		int w = RIGHT_W - 12;
		int per = w / 8;
		int ab = pickerAreas()[2][1];
		int[] rowYs = {ab + 31, ab + 55};
		List<List<Integer>> lists = List.of(new ArrayList<>(RECENT).reversed(), palette());
		for (int r = 0; r < 2; r++) {
			List<Integer> colors = lists.get(r);
			for (int i = 0; i < colors.size() && i < 14; i++) {
				int sx = rx + (i % 7) * (per + 1);
				int sy = rowYs[r] + (i / 7) * 8;
				if (mx >= sx && mx < sx + per - 1 && my >= sy && my < sy + 7) {
					return colors.get(i);
				}
			}
		}
		return null;
	}

	public List<String> browseResultsForTests() {
		return browseShown;
	}

	public EditBox nameBoxForTests() {
		return nameBox;
	}

	public int browseTopForTests() {
		return browseTop;
	}

	/** Test hook: set the drawing colour. */
	public static void setColorForTests(int argb) {
		color = argb;
	}

	public static void resetForTests() {
		texture = null;
		frames = new ArrayList<>();
		browsing = false;
		tool = Tool.PEN;
		mirror = false;
	}
}
