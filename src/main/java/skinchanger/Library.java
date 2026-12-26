package skinchanger;

import platform.Platform;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

/** Your saved skins: the PNG files in config/skinchanger. */
public final class Library {
	public static final Path FOLDER = Platform.configDir().resolve("skinchanger");
	static final int FRONT_W = 16;
	static final int FRONT_H = 32;

	/** A saved skin. {@code front} is what it looks like from the front, FRONT_W x FRONT_H pixels, 0 = see-through. */
	public record Skin(Path file, boolean slim, boolean old, int[] front) {
		public String name() {
			String name = file.getFileName().toString();
			return name.substring(0, name.length() - 4);
		}
	}

	private Library() {
	}

	/** Every skin in the folder, by name. Files that aren't skins are left out. */
	public static List<Skin> list() {
		List<Skin> out = new ArrayList<>();
		if (!Files.isDirectory(FOLDER)) {
			return out;
		}
		try (Stream<Path> files = Files.list(FOLDER)) {
			for (Path file : files.filter(f -> f.toString().toLowerCase(Locale.ROOT).endsWith(".png")).sorted().toList()) {
				try {
					out.add(read(file));
				} catch (IOException e) {
					System.err.println("[skinchanger] " + file + ": " + e.getMessage());
				}
			}
		} catch (IOException e) {
			System.err.println("[skinchanger] could not list " + FOLDER + ": " + e);
		}
		return out;
	}

	/** Copies a skin file into the folder. The message of the exception says what's wrong with it. */
	public static Skin add(Path from) throws IOException {
		read(from);
		String name = from.getFileName().toString();
		name = name.substring(0, name.length() - 4);
		Files.createDirectories(FOLDER);
		Path to = FOLDER.resolve(name + ".png");
		for (int i = 2; Files.exists(to); i++) {
			to = FOLDER.resolve(name + " " + i + ".png");
		}
		Files.copy(from, to);
		return read(to);
	}

	public static void remove(Skin skin) throws IOException {
		Files.deleteIfExists(skin.file());
		if (Settings.get().slim.remove(skin.file().getFileName().toString()) != null) {
			Settings.get().save();
		}
	}

	private static Skin read(Path file) throws IOException {
		if (!file.toString().toLowerCase(Locale.ROOT).endsWith(".png")) {
			throw new IOException("A skin has to be a PNG file");
		}
		BufferedImage image = ImageIO.read(file.toFile());
		if (image == null || image.getWidth() != 64 || image.getHeight() != 64 && image.getHeight() != 32) {
			throw new IOException("Not a skin: it has to be 64x64 pixels");
		}
		boolean old = image.getHeight() == 32;
		// Slim arms are 3 pixels wide, so the fourth column of the arm's texture is empty.
		boolean slim = !old && Settings.get().slim.getOrDefault(file.getFileName().toString(), image.getRGB(54, 24) >>> 24 == 0);
		return new Skin(file, slim, old, front(image, slim, old));
	}

	private static int[] front(BufferedImage image, boolean slim, boolean old) {
		int[] out = new int[FRONT_W * FRONT_H];
		int arm = slim ? 3 : 4;
		part(out, image, 8, 8, 8, 8, 4, 0, false, false);
		part(out, image, 20, 20, 8, 12, 4, 8, false, false);
		part(out, image, 44, 20, arm, 12, 4 - arm, 8, false, false);
		part(out, image, 4, 20, 4, 12, 4, 20, false, false);
		// Old skins have one arm and leg, used for both sides.
		part(out, image, old ? 44 : 36, old ? 20 : 52, arm, 12, 12, 8, old, false);
		part(out, image, old ? 4 : 20, old ? 20 : 52, 4, 12, 8, 20, old, false);
		part(out, image, 40, 8, 8, 8, 4, 0, false, true);
		if (!old) {
			part(out, image, 20, 36, 8, 12, 4, 8, false, true);
			part(out, image, 44, 36, arm, 12, 4 - arm, 8, false, true);
			part(out, image, 4, 36, 4, 12, 4, 20, false, true);
			part(out, image, 52, 52, arm, 12, 12, 8, false, true);
			part(out, image, 4, 52, 4, 12, 8, 20, false, true);
		}
		return out;
	}

	private static void part(int[] out, BufferedImage image, int sx, int sy, int w, int h, int x, int y, boolean mirror, boolean outer) {
		for (int j = 0; j < h; j++) {
			for (int i = 0; i < w; i++) {
				int argb = image.getRGB(sx + (mirror ? w - 1 - i : i), sy + j);
				if (!outer || argb >>> 24 > 127) {
					out[(y + j) * FRONT_W + x + i] = argb | 0xFF000000;
				}
			}
		}
	}
}
