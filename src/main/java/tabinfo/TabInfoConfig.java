package tabinfo;

import platform.Platform;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;


/**
 * Which tab entry pieces are shown above heads, saved in config/tabinfo.json by
 * key (see TabInfo.Piece). Anything never turned on stays hidden, so a new kind
 * of piece (a new tab score in another world, say) starts off until you click it,
 * and once on it stays on whenever it shows up again.
 */
public final class TabInfoConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = Platform.configDir().resolve("tabinfo.json");
	/** Osmium PvP Utils saves its picks here: they are used until this mod has its own file. */
	private static final Path OTHER = Platform.configDir().resolve("osmiumpvp.tabinfo.json");

	/** Keys turned on. */
	private static Set<String> shown = new LinkedHashSet<>();
	/** Keys already listed in the screen at least once; others are marked NEW there. */
	private static Set<String> known = new LinkedHashSet<>();

	private static final class Saved {
		Set<String> shown;
		Set<String> known;
	}

	private TabInfoConfig() {
	}

	public static boolean shows(String key) {
		return shown.contains(key);
	}

	public static boolean isNew(String key) {
		return !known.contains(key);
	}

	public static void set(String key, boolean show) {
		known.add(key);
		if (show) {
			shown.add(key);
		} else {
			shown.remove(key);
		}
		save();
	}

	public static void flip(String key) {
		set(key, !shows(key));
	}

	/** Marks keys as seen in the screen, so they lose the NEW mark next time. */
	public static void markKnown(Collection<String> keys) {
		if (known.addAll(keys)) {
			save();
		}
	}

	/** Forgets every pick (tests). */
	public static void reset() {
		shown = new LinkedHashSet<>();
		known = new LinkedHashSet<>();
		save();
	}

	public static void load() {
		shown = new LinkedHashSet<>();
		known = new LinkedHashSet<>();
		Path file = Files.exists(FILE) ? FILE : OTHER;
		if (!Files.exists(file)) {
			return;
		}
		try (Reader reader = Files.newBufferedReader(file)) {
			Saved read = GSON.fromJson(reader, Saved.class);
			if (read != null) {
				if (read.shown != null) {
					shown.addAll(read.shown);
				}
				if (read.known != null) {
					known.addAll(read.known);
				}
			}
		} catch (IOException | RuntimeException e) {
			System.err.println("[tabinfo] Could not read " + file + ": " + e);
		}
	}

	static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Saved saved = new Saved();
			saved.shown = shown;
			saved.known = known;
			try (Writer writer = Files.newBufferedWriter(FILE)) {
				GSON.toJson(saved, writer);
			}
		} catch (IOException e) {
			System.err.println("[tabinfo] Could not save " + FILE + ": " + e);
		}
	}
}
