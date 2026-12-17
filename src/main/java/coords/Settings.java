package coords;

import osmiumutils.common.Hud;

import platform.Platform;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

/** Coordinates settings, saved to config/coords.json. */
public final class Settings {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = Platform.configDir().resolve("coords.json");

	public enum Layout {
		ROW("Side by side"), COLUMN("Stacked");

		public final String label;

		Layout(String label) {
			this.label = label;
		}
	}

	public boolean enabled = false;
	public boolean decimals = false;
	public boolean direction = true;
	public boolean otherDimension = false;
	public Layout layout = Layout.COLUMN;
	public int positionColor = 0xFFFFFFFF;
	public int directionColor = 0xFFFFFFFF;
	public int otherColor = 0xFFFFFFFF;
	public boolean background = false;
	public Hud.Pos hud = new Hud.Pos();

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
					if (s.layout == null) {
						s.layout = Layout.COLUMN;
					}
					if (s.hud == null) {
						s.hud = new Hud.Pos();
					}
					return s;
				}
			} catch (IOException | RuntimeException e) {
				System.err.println("[coords] could not read " + FILE + ": " + e);
			}
		}
		return new Settings();
	}

	public void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(this));
		} catch (IOException e) {
			System.err.println("[coords] could not save " + FILE + ": " + e);
		}
	}
}
