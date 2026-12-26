package saturation;

import platform.Platform;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

/** Saturation settings, saved to config/saturation.json. */
public final class Settings {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = Platform.configDir().resolve("saturation.json");

	/** The color saturation is shown in until you pick another. */
	static final int GOLD = 0xFFFFD83E;

	public boolean enabled = true;
	public boolean hungerBar = true;
	public boolean heldFood = true;
	public boolean tooltip = true;
	/** Color of the outline and of the saturation icons in tooltips. */
	public int color = GOLD;

	private static Settings current = load();

	public static Settings get() {
		return current;
	}

	/** Replaces the settings in memory, for tests. */
	public static void set(Settings settings) {
		current = settings;
	}

	private static Settings load() {
		if (Files.exists(FILE)) {
			try {
				Settings s = GSON.fromJson(Files.readString(FILE), Settings.class);
				if (s != null) {
					return s;
				}
			} catch (IOException | RuntimeException e) {
				System.err.println("[saturation] could not read " + FILE + ": " + e);
			}
		}
		return new Settings();
	}

	public void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(this));
		} catch (IOException e) {
			System.err.println("[saturation] could not save " + FILE + ": " + e);
		}
	}
}
