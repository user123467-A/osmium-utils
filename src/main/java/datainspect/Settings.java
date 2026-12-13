package datainspect;

import platform.Platform;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

/** Data Inspector options, saved to config/datainspect.json. Colors can be any "#RRGGBB" there. */
public final class Settings {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = Platform.configDir().resolve("datainspect.json");

	/** What Ctrl+Shift+C puts on the clipboard. */
	public enum CopyAs {
		SNBT("SNBT"), GIVE("/give command"), ITEM("Item + components");

		public final String label;

		CopyAs(String label) {
			this.label = label;
		}
	}

	/** What part of the item the tooltip shows. */
	public enum Show {
		FULL("Everything"), COMPONENTS("Changed components");

		public final String label;

		Show(String label) {
			this.label = label;
		}
	}

	/** Ready-made color sets for the settings screen. */
	public enum Theme {
		DEFAULT("Default", "#7FD7FF", "#A8E07A", "#FFC66D", "#CC88FF", "#9A9A9A", "#FF9E64"),
		PASTEL("Pastel", "#B5D8FF", "#C8F0B0", "#FFE0A8", "#E3C2FF", "#B0B0B0", "#FFC8A8"),
		VIVID("Vivid", "#55FFFF", "#55FF55", "#FFFF55", "#FF55FF", "#AAAAAA", "#FFAA00"),
		MONO("Plain", "#FFFFFF", "#DDDDDD", "#DDDDDD", "#DDDDDD", "#888888", "#DDDDDD");

		public final String label;
		final String key, string, number, bool, punct, id;

		Theme(String label, String key, String string, String number, String bool, String punct, String id) {
			this.label = label;
			this.key = key;
			this.string = string;
			this.number = number;
			this.bool = bool;
			this.punct = punct;
			this.id = id;
		}
	}

	public static final int[] MAX_LINES = {15, 30, 60, 0};
	public static final int[] MAX_WIDTH = {40, 60, 90, 0};
	public static final int[] MAX_CHARS = {1000, 3000, 10000, 0};
	public static final int[] OVERLAY_LINES = {10, 20, 40};

	// Items
	public boolean itemTooltip = true;
	public boolean shiftOnly = true;
	public boolean hint = true;
	public boolean multiLine = true;
	public int indent = 2;
	public Show show = Show.FULL;
	public int maxLines = 30;
	public int maxWidth = 60;
	public int maxChars = 3000;

	// Copy
	public boolean copy = true;
	public CopyAs copyAs = CopyAs.SNBT;
	public boolean copyMessage = true;
	public boolean copySound = true;

	// Entities
	public boolean entityOverlay = false;
	public int overlayLines = 20;

	// Colors
	public Theme theme = Theme.DEFAULT;
	public String keyColor = Theme.DEFAULT.key;
	public String stringColor = Theme.DEFAULT.string;
	public String numberColor = Theme.DEFAULT.number;
	public String boolColor = Theme.DEFAULT.bool;
	public String punctColor = Theme.DEFAULT.punct;
	public String idColor = Theme.DEFAULT.id;

	private static Settings current = load();

	public static Settings get() {
		return current;
	}

	/** Replaces the settings in memory, for tests. */
	public static void set(Settings settings) {
		current = settings;
	}

	public Snbt.Layout itemLayout() {
		return new Snbt.Layout(multiLine, indent, maxWidth, maxLines, maxChars);
	}

	public Snbt.Layout overlayLayout() {
		return new Snbt.Layout(true, indent, 70, overlayLines, 0);
	}

	public void useTheme(Theme t) {
		theme = t;
		keyColor = t.key;
		stringColor = t.string;
		numberColor = t.number;
		boolColor = t.bool;
		punctColor = t.punct;
		idColor = t.id;
	}

	/** RGB (no alpha) for a kind of text. */
	public int color(Snbt.Kind kind) {
		return switch (kind) {
			case KEY -> parse(keyColor, 0x7FD7FF);
			case STRING -> parse(stringColor, 0xA8E07A);
			case NUMBER -> parse(numberColor, 0xFFC66D);
			case BOOL -> parse(boolColor, 0xCC88FF);
			case PUNCT -> parse(punctColor, 0x9A9A9A);
			case ID -> parse(idColor, 0xFF9E64);
			case PLAIN -> 0xDDDDDD;
			case NOTE -> 0x888888;
		};
	}

	static int parse(String hex, int fallback) {
		if (hex == null) {
			return fallback;
		}
		String h = hex.trim().replace("#", "").replace("0x", "");
		try {
			return h.length() == 6 ? Integer.parseInt(h, 16) : fallback;
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	/** The next value after current in a list of choices (wraps around). */
	public static int next(int[] choices, int current) {
		for (int i = 0; i < choices.length; i++) {
			if (choices[i] == current) {
				return choices[(i + 1) % choices.length];
			}
		}
		return choices[0];
	}

	private static Settings load() {
		if (Files.exists(FILE)) {
			try {
				Settings s = GSON.fromJson(Files.readString(FILE), Settings.class);
				if (s != null) {
					if (s.show == null) {
						s.show = Show.FULL;
					}
					if (s.copyAs == null) {
						s.copyAs = CopyAs.SNBT;
					}
					if (s.theme == null) {
						s.theme = Theme.DEFAULT;
					}
					s.indent = Math.max(0, Math.min(8, s.indent));
					return s;
				}
			} catch (IOException | RuntimeException e) {
				System.err.println("[datainspect] could not read " + FILE + ": " + e);
			}
		}
		return new Settings();
	}

	public void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(this));
		} catch (IOException e) {
			System.err.println("[datainspect] could not save " + FILE + ": " + e);
		}
	}
}
