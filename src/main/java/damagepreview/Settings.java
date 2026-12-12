package damagepreview;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import net.fabricmc.loader.api.FabricLoader;

/** What the damage preview shows and how it picks a target. Saved to config/damagepreview.json. */
public final class Settings {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("damagepreview.json");

	/** How far off your crosshair someone can be and still get the preview. */
	public enum Aim {
		CROSSHAIR("Crosshair only", 0), NARROW("Narrow (10°)", 10), NORMAL("Normal (20°)", 20), WIDE("Wide (35°)", 35);

		public final String label;
		public final double degrees;

		Aim(String label, double degrees) {
			this.label = label;
			this.degrees = degrees;
		}
	}

	public enum Targets {
		ALL("Players and mobs"), PLAYERS("Players only"), MOBS("Mobs only");

		public final String label;

		Targets(String label) {
			this.label = label;
		}
	}

	public enum Size {
		SMALL("Small", 0.75f), NORMAL("Normal", 1f), LARGE("Large", 1.35f), HUGE("Huge", 1.8f);

		public final String label;
		public final float scale;

		Size(String label, float scale) {
			this.label = label;
			this.scale = scale;
		}
	}

	public static final float[] LINGER_SECONDS = {0f, 0.5f, 1f, 2f, 3f, 5f};

	public boolean enabled = true;

	public boolean showHit = true;
	public boolean showCrit = true;
	public boolean showNow = true;
	public boolean showCritReady = true;
	public boolean showHitsToKill = true;
	public boolean showRegen = true;
	public boolean showHp = true;
	public boolean showShield = true;

	public Aim aim = Aim.NORMAL;
	public Targets targets = Targets.ALL;
	public Size size = Size.NORMAL;
	public float lingerSeconds = 2f;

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
					if (s.aim == null) {
						s.aim = Aim.NORMAL;
					}
					if (s.targets == null) {
						s.targets = Targets.ALL;
					}
					if (s.size == null) {
						s.size = Size.NORMAL;
					}
					return s;
				}
			} catch (IOException | RuntimeException e) {
				System.err.println("[damagepreview] could not read " + FILE + ": " + e);
			}
		}
		return new Settings();
	}

	public void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(this));
		} catch (IOException e) {
			System.err.println("[damagepreview] could not save " + FILE + ": " + e);
		}
	}

	public Settings copy() {
		return GSON.fromJson(GSON.toJson(this), Settings.class);
	}

	public void nextLinger() {
		for (float s : LINGER_SECONDS) {
			if (s > lingerSeconds + 0.01f) {
				lingerSeconds = s;
				return;
			}
		}
		lingerSeconds = LINGER_SECONDS[0];
	}
}
