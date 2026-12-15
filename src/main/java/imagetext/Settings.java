package imagetext;

import platform.Platform;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

/** Image Text options and the book editor's draft, saved to config/imagetext.json. */
public final class Settings {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = Platform.configDir().resolve("imagetext.json");

	/** Where the picture goes. */
	public enum Mode {
		TOOLTIP("Item tooltip"), BOOK("Book page");

		public final String label;

		Mode(String label) {
			this.label = label;
		}
	}

	/** Characters that can be a pixel. */
	public static final String[] PIXELS = {"█", "▌", "■", "|", "#"};
	/** Levels per color channel (0 = every color). */
	public static final int[] LEVELS = {0, 8, 6, 4, 3, 2};

	public String imagePath = "";
	public Mode mode = Mode.TOOLTIP;
	/** Pixels per row in tooltip mode. */
	public int width = 48;
	/** Pixels per row in book mode (the page fits at most a certain number). */
	public int bookWidth = 0;
	/** Book mode: the picture spans this many pages, top to bottom. */
	public int bookPages = 1;
	public int pixel = 0;
	public int levels = 2;
	public boolean shadow = false;
	/** Tooltip mode: keep the picture small enough that its tooltip fits your screen. */
	public boolean fit = true;
	/** Scale down any tooltip bigger than the screen (only on your screen). */
	public boolean shrinkTooltips = true;
	/** Tooltip mode: the item the picture goes on. */
	public String item = "minecraft:paper";
	public String name = "Picture";

	/** Book editor draft. */
	public String bookTitle = "My Book";
	public String bookAuthor = "";
	public List<String> bookPagesText = new ArrayList<>(List.of(""));

	private static Settings current = load();

	public static Settings get() {
		return current;
	}

	/** For tests: use these settings instead of the saved ones (not saved until save() is called). */
	public static void set(Settings settings) {
		current = settings;
	}

	public String pixelChar() {
		return PIXELS[Math.floorMod(pixel, PIXELS.length)];
	}

	public int levels() {
		return LEVELS[Math.floorMod(levels, LEVELS.length)];
	}

	private static Settings load() {
		if (Files.exists(FILE)) {
			try {
				Settings s = GSON.fromJson(Files.readString(FILE), Settings.class);
				if (s != null) {
					if (s.mode == null) {
						s.mode = Mode.TOOLTIP;
					}
					if (s.imagePath == null) {
						s.imagePath = "";
					}
					if (s.item == null || s.item.isBlank()) {
						s.item = "minecraft:paper";
					}
					if (s.name == null) {
						s.name = "";
					}
					if (s.bookTitle == null) {
						s.bookTitle = "";
					}
					if (s.bookAuthor == null) {
						s.bookAuthor = "";
					}
					if (s.bookPagesText == null || s.bookPagesText.isEmpty()) {
						s.bookPagesText = new ArrayList<>(List.of(""));
					}
					s.width = Math.max(4, Math.min(Pixels.MAX_WIDTH, s.width));
					s.bookPages = Math.max(1, Math.min(Pixels.MAX_BOOK_PAGES, s.bookPages));
					return s;
				}
			} catch (IOException | RuntimeException e) {
				System.err.println("[imagetext] could not read " + FILE + ": " + e);
			}
		}
		return new Settings();
	}

	public void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(this));
		} catch (IOException e) {
			System.err.println("[imagetext] could not save " + FILE + ": " + e);
		}
	}
}
