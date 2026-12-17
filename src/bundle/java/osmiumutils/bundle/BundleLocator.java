package osmiumutils.bundle;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;

import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.VersionInfo;
import net.neoforged.neoforgespi.language.IModInfo;
import net.neoforged.neoforgespi.locating.IDependencyLocator;
import net.neoforged.neoforgespi.locating.IDiscoveryPipeline;
import net.neoforged.neoforgespi.locating.IModFile;
import net.neoforged.neoforgespi.locating.IncompatibleFileReporting;
import net.neoforged.neoforgespi.locating.ModFileDiscoveryAttributes;

/**
 * Only in the NeoForge files that cover several Minecraft versions (bundle.gradle.kts): hands NeoForge the one jar inside
 * that was built for the running version. Compiled once against the oldest NeoForge and used on all of them, so it may
 * only call what every version has. The jar is copied to .cache/osmiumutils in the game folder, since it has to be a real file.
 */
public final class BundleLocator implements IDependencyLocator {
	private static final String DIR = "/META-INF/bundle/osmiumutils/";

	@Override
	public void scanMods(List<IModFile> loadedMods, IDiscoveryPipeline pipeline) {
		try {
			String jar = pick(new String(read("index.txt"), StandardCharsets.UTF_8), minecraftVersion(loadedMods));
			pipeline.addPath(unpack(jar), ModFileDiscoveryAttributes.DEFAULT, IncompatibleFileReporting.ERROR);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** The newest jar that isn't newer than the game. If it doesn't support this version, NeoForge tells the player so. */
	static String pick(String index, String minecraft) {
		String best = null;
		for (String line : index.lines().toList()) {
			String[] parts = line.split(" ", 2);
			if (best == null || Arrays.compare(numbers(parts[0]), numbers(minecraft)) <= 0) {
				best = parts[1];
			}
		}
		return best;
	}

	private static int[] numbers(String version) {
		// "26.4-rc-1" counts as 26.4
		return Arrays.stream(version.split("[^0-9.]", 2)[0].split("\\.")).mapToInt(Integer::parseInt).toArray();
	}

	/**
	 * Minecraft itself is one of the mods found before this runs (why this is a dependency locator). If it isn't listed, ask
	 * the loader: FMLLoader.versionInfo() up to 1.21.8, FMLLoader.getCurrent().getVersionInfo() after (null there at times).
	 */
	private static String minecraftVersion(List<IModFile> loadedMods) {
		for (IModFile file : loadedMods) {
			for (IModInfo mod : file.getModInfos()) {
				if (mod.getModId().equals("minecraft")) {
					return mod.getVersion().toString();
				}
			}
		}
		try {
			Object info;
			try {
				info = FMLLoader.class.getMethod("versionInfo").invoke(null);
			} catch (NoSuchMethodException e) {
				info = FMLLoader.class.getMethod("getVersionInfo").invoke(FMLLoader.class.getMethod("getCurrent").invoke(null));
			}
			return ((VersionInfo) info).mcVersion();
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Can't read the Minecraft version", e);
		}
	}

	private static Path unpack(String jar) throws IOException {
		Path dir = FMLPaths.GAMEDIR.get().resolve(".cache").resolve("osmiumutils");
		Path file = dir.resolve(jar);
		byte[] data = read(jar);
		if (Files.isRegularFile(file) && Arrays.equals(Files.readAllBytes(file), data)) {
			return file; // also when a second game is using it
		}
		Files.createDirectories(dir);
		// Clear out the jars of older versions of the mod.
		try (var old = Files.newDirectoryStream(dir, "*.jar")) {
			for (Path p : old) {
				try {
					Files.deleteIfExists(p);
				} catch (IOException e) {
					// in use by another running game
				}
			}
		}
		Path temp = Files.createTempFile(dir, "unpack", ".tmp");
		Files.write(temp, data);
		Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
		return file;
	}

	private static byte[] read(String name) throws IOException {
		try (InputStream in = BundleLocator.class.getResourceAsStream(DIR + name)) {
			if (in == null) {
				throw new IOException("Missing " + DIR + name);
			}
			return in.readAllBytes();
		}
	}

	@Override
	public String toString() {
		return "osmiumutils bundle";
	}
}
