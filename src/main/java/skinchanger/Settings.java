package skinchanger;

import platform.Platform;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

/** Skin Changer settings, saved to config/skinchanger.json. */
public final class Settings {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = Platform.configDir().resolve("skinchanger.json");

	/** Leave and join the server again after changing skin, since others only see it then. */
	public boolean rejoin = true;
	/** File name of a skin -> slim arms, where that was changed by hand. */
	public Map<String, Boolean> slim = new HashMap<>();

	private static Settings current = load();

	public static Settings get() {
		return current;
	}

	private static Settings load() {
		if (Files.exists(FILE)) {
			try {
				Settings s = GSON.fromJson(Files.readString(FILE), Settings.class);
				if (s != null) {
					if (s.slim == null) {
						s.slim = new HashMap<>();
					}
					return s;
				}
			} catch (IOException | RuntimeException e) {
				System.err.println("[skinchanger] could not read " + FILE + ": " + e);
			}
		}
		return new Settings();
	}

	public void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(this));
		} catch (IOException e) {
			System.err.println("[skinchanger] could not save " + FILE + ": " + e);
		}
	}
}
