package statshud;

import platform.Platform;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
//? if >=1.21.9 {
import net.minecraft.server.packs.metadata.pack.PackFormat;
//?}
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.resources.IoSupplier;

/**
 * Pack mixing: scans your resource packs, remembers which pack you picked for each
 * texture, and builds one pack ("Stats HUD Mix") from those picks plus the textures
 * you drew yourself. That pack is put on top of your other packs.
 */
public final class PackMixer {
	public static final String VANILLA = "vanilla";
	public static final String OWN = "own";
	public static final String MIX_FOLDER = "statshud-mix";
	public static final String MIX_ID = "file/" + MIX_FOLDER;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path CONFIG = Platform.configDir();
	private static final Path FILE = CONFIG.resolve("statshud-packmixer.json");
	/** Textures you drew, as minecraft/textures/... png files (and .mcmeta for animations). */
	public static final Path OWN_DIR = CONFIG.resolve("statshud-textures");

	/** A pack that was scanned. */
	public record Source(String id, String name, PackResources resources, Set<String> textures) {
	}

	/** A picture: width, height and ARGB pixels; frames are stacked from top to bottom. */
	public static final class Img {
		public final int w;
		public final int h;
		public final int[] argb;

		public Img(int w, int h) {
			this(w, h, new int[w * h]);
		}

		public Img(int w, int h, int[] argb) {
			this.w = w;
			this.h = h;
			this.argb = argb;
		}

		public int get(int x, int y) {
			return argb[y * w + x];
		}

		public void set(int x, int y, int color) {
			argb[y * w + x] = color;
		}

		public Img copy() {
			return new Img(w, h, argb.clone());
		}
	}

	/** What is saved. */
	public static final class Saved {
		/** texture path (e.g. minecraft:textures/item/diamond_sword.png) -> pack id */
		public Map<String, String> picks = new TreeMap<>();
		public Map<String, Map<String, String>> presets = new TreeMap<>();
		/** texture path -> the name you gave your own version of it */
		public Map<String, String> names = new TreeMap<>();
	}

	private static final List<Source> SOURCES = new ArrayList<>();
	/** Decoded pictures; Optional.empty() = missing or unreadable. */
	private static final Map<String, java.util.Optional<Img>> IMAGES = new java.util.concurrent.ConcurrentHashMap<>();
	/** .mcmeta files, read once; Optional.empty() = none. */
	private static final Map<String, java.util.Optional<byte[]>> METAS = new java.util.concurrent.ConcurrentHashMap<>();
	private static final Set<String> LOADING = java.util.concurrent.ConcurrentHashMap.newKeySet();
	/** One background thread reads and decodes pictures so the game never waits on them. */
	private static final java.util.concurrent.ExecutorService LOADER = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "statshud-texture-loader");
		t.setDaemon(true);
		t.setPriority(Thread.MIN_PRIORITY);
		return t;
	});
	/** Bumped on rescan so pictures still loading from old packs are thrown away. */
	private static volatile int generation;
	private static Saved saved = new Saved();
	private static boolean loaded;
	private static boolean scanned;
	private static String lastMessage = "";

	private PackMixer() {
	}

	// ------------------------------------------------------------------ scanning

	public static List<Source> sources() {
		if (!scanned) {
			rescan();
		}
		return SOURCES;
	}

	/** Reads the texture list of vanilla, every pack in your resourcepacks folder, and your own textures. */
	public static void rescan() {
		generation++;
		ACTIVE.clear();
		closeSources();
		IMAGES.clear();
		METAS.clear();
		LOADING.clear();
		scanned = true;
		Minecraft mc = Minecraft.getInstance();
		PackResources vanilla = mc.getVanillaPackResources().fullResources();
		SOURCES.add(new Source(VANILLA, "Vanilla", vanilla, list(vanilla)));

		PackRepository repo = mc.getResourcePackRepository();
		repo.reload();
		List<Pack> packs = new ArrayList<>(repo.getAvailablePacks());
		packs.sort(Comparator.comparing(p -> p.getTitle().getString().toLowerCase(Locale.ROOT)));
		for (Pack pack : packs) {
			if (!pack.getId().startsWith("file/") || pack.getId().equals(MIX_ID)) {
				continue; // only your own packs, not mods, built-ins or our own mix
			}
			try {
				PackResources resources = pack.open().findFirst().orElse(null);
				if (resources == null) {
					continue;
				}
				Set<String> textures = list(resources);
				if (textures.isEmpty()) {
					resources.close();
					continue;
				}
				SOURCES.add(new Source(pack.getId(), pack.getTitle().getString(), resources, textures));
			} catch (RuntimeException e) {
				System.err.println("[statshud] Could not open pack " + pack.getId() + ": " + e);
			}
		}
		SOURCES.add(new Source(OWN, "My textures", null, ownTextures()));
	}

	private static Set<String> list(PackResources resources) {
		Set<String> out = new TreeSet<>();
		for (String namespace : resources.getNamespaces(PackType.CLIENT_RESOURCES)) {
			resources.listResources(PackType.CLIENT_RESOURCES, namespace, "textures", (id, supplier) -> {
				if (id.getPath().endsWith(".png")) {
					out.add(id.toString());
				}
			});
		}
		return out;
	}

	private static Set<String> ownTextures() {
		Set<String> out = new TreeSet<>();
		if (!Files.isDirectory(OWN_DIR)) {
			return out;
		}
		try (Stream<Path> files = Files.walk(OWN_DIR)) {
			files.filter(p -> p.toString().endsWith(".png")).forEach(p -> {
				Path rel = OWN_DIR.relativize(p);
				if (rel.getNameCount() >= 2) {
					String namespace = rel.getName(0).toString();
					String path = rel.subpath(1, rel.getNameCount()).toString().replace('\\', '/');
					out.add(namespace + ":" + path);
				}
			});
		} catch (IOException e) {
			System.err.println("[statshud] Could not list " + OWN_DIR + ": " + e);
		}
		return out;
	}

	private static void closeSources() {
		for (Source source : SOURCES) {
			if (source.resources() != null && !source.id().equals(VANILLA)) {
				try {
					source.resources().close();
				} catch (RuntimeException e) {
					// already closed
				}
			}
		}
		SOURCES.clear();
	}

	public static Source source(String id) {
		for (Source source : sources()) {
			if (source.id().equals(id)) {
				return source;
			}
		}
		return null;
	}

	/** The packs that have this texture, vanilla first and your own last. */
	public static List<Source> sourcesFor(String texture) {
		List<Source> out = new ArrayList<>();
		for (Source source : sources()) {
			if (source.textures().contains(texture)) {
				out.add(source);
			}
		}
		return out;
	}

	/** Packs other than vanilla (the ones you can mix from). */
	public static int packCount() {
		return (int) sources().stream().filter(s -> !s.id().equals(VANILLA) && !s.id().equals(OWN)).count();
	}

	// ------------------------------------------------------------------ reading files

	public static byte[] bytes(String sourceId, String texture) {
		Identifier id = Identifier.tryParse(texture);
		if (id == null) {
			return null;
		}
		if (sourceId.equals(OWN)) {
			Path file = ownFile(texture);
			try {
				return Files.exists(file) ? Files.readAllBytes(file) : null;
			} catch (IOException e) {
				return null;
			}
		}
		Source source = source(sourceId);
		if (source == null) {
			return null;
		}
		IoSupplier<InputStream> supplier = source.resources().getResource(PackType.CLIENT_RESOURCES, id);
		if (supplier == null) {
			return null;
		}
		try (InputStream in = supplier.get()) {
			return in.readAllBytes();
		} catch (IOException e) {
			return null;
		}
	}

	/** The .mcmeta next to a texture (animation), or null. Read once, then remembered. */
	public static byte[] meta(String sourceId, String texture) {
		return METAS.computeIfAbsent(sourceId + "|" + texture,
				k -> java.util.Optional.ofNullable(bytes(sourceId, texture + ".mcmeta"))).orElse(null);
	}

	/**
	 * The picture of a texture for drawing on screen. Returns null while it is still
	 * loading in the background (or if it can't be read); it shows up a frame or two later.
	 */
	public static Img image(String sourceId, String texture) {
		String key = sourceId + "|" + texture;
		java.util.Optional<Img> cached = IMAGES.get(key);
		if (cached != null) {
			return cached.orElse(null);
		}
		if (LOADING.add(key)) {
			int gen = generation;
			LOADER.execute(() -> {
				try {
					if (gen != generation) {
						return;
					}
					Img img = decode(bytes(sourceId, texture));
					meta(sourceId, texture); // read the animation info too, off the game thread
					if (gen == generation) {
						IMAGES.put(key, java.util.Optional.ofNullable(img));
					}
				} catch (RuntimeException e) {
					IMAGES.put(key, java.util.Optional.empty());
				} finally {
					LOADING.remove(key);
				}
			});
		}
		return null;
	}

	/** Whether a picture is still being loaded in the background. */
	public static boolean loading(String sourceId, String texture) {
		return LOADING.contains(sourceId + "|" + texture);
	}

	/** The picture right now, read on this thread if needed (for opening it in the editor). */
	public static Img imageNow(String sourceId, String texture) {
		String key = sourceId + "|" + texture;
		java.util.Optional<Img> cached = IMAGES.get(key);
		if (cached != null) {
			return cached.orElse(null);
		}
		Img img = decode(bytes(sourceId, texture));
		IMAGES.put(key, java.util.Optional.ofNullable(img));
		return img;
	}

	/** Frame height of a pack's texture, using the remembered .mcmeta. */
	public static int frameHeight(String sourceId, String texture, Img img) {
		return frameHeight(img, meta(sourceId, texture));
	}

	public static Img decode(byte[] data) {
		if (data == null) {
			return null;
		}
		try {
			BufferedImage image = ImageIO.read(new ByteArrayInputStream(data));
			if (image == null) {
				return null;
			}
			int w = image.getWidth();
			int h = image.getHeight();
			return new Img(w, h, image.getRGB(0, 0, w, h, null, 0, w));
		} catch (IOException | RuntimeException e) {
			return null;
		}
	}

	public static void writePng(Img img, Path file) throws IOException {
		BufferedImage image = new BufferedImage(img.w, img.h, BufferedImage.TYPE_INT_ARGB);
		image.setRGB(0, 0, img.w, img.h, img.argb, 0, img.w);
		Files.createDirectories(file.getParent());
		ImageIO.write(image, "png", file.toFile());
	}

	/** Frame height from an animation .mcmeta: square frames unless it says otherwise. */
	public static int frameHeight(Img img, byte[] meta) {
		if (img == null) {
			return 0;
		}
		if (meta == null || img.h <= img.w) {
			return img.h;
		}
		try {
			JsonObject animation = JsonParser.parseString(new String(meta, StandardCharsets.UTF_8)).getAsJsonObject()
					.getAsJsonObject("animation");
			if (animation == null) {
				return img.h;
			}
			int h = animation.has("height") ? animation.get("height").getAsInt() : img.w;
			return h > 0 && img.h % h == 0 ? h : img.h;
		} catch (RuntimeException e) {
			return img.h;
		}
	}

	public static int frameTime(byte[] meta) {
		if (meta == null) {
			return 1;
		}
		try {
			JsonObject animation = JsonParser.parseString(new String(meta, StandardCharsets.UTF_8)).getAsJsonObject()
					.getAsJsonObject("animation");
			return animation != null && animation.has("frametime") ? Math.max(1, animation.get("frametime").getAsInt()) : 1;
		} catch (RuntimeException e) {
			return 1;
		}
	}

	// ------------------------------------------------------------------ your own textures

	public static Path ownFile(String texture) {
		Identifier id = Identifier.parse(texture);
		return OWN_DIR.resolve(id.getNamespace()).resolve(id.getPath());
	}

	/** Saves a texture you drew. More than one frame becomes an animation. */
	public static void saveOwn(String texture, List<Img> frames, int frameTime) throws IOException {
		Img first = frames.get(0);
		Img strip = new Img(first.w, first.h * frames.size());
		for (int f = 0; f < frames.size(); f++) {
			System.arraycopy(frames.get(f).argb, 0, strip.argb, f * first.w * first.h, first.w * first.h);
		}
		Path file = ownFile(texture);
		writePng(strip, file);
		Path meta = Path.of(file + ".mcmeta");
		if (frames.size() > 1) {
			JsonObject animation = new JsonObject();
			animation.addProperty("frametime", Math.max(1, frameTime));
			JsonObject root = new JsonObject();
			root.add("animation", animation);
			Files.writeString(meta, GSON.toJson(root));
		} else {
			Files.deleteIfExists(meta);
		}
		refreshOwn();
		setPick(texture, OWN); // what you just made is what you'll see
	}

	public static void deleteOwn(String texture) throws IOException {
		Path file = ownFile(texture);
		Files.deleteIfExists(file);
		Files.deleteIfExists(Path.of(file + ".mcmeta"));
		unapplied = true;
		if (OWN.equals(get().picks.get(texture))) {
			get().picks.remove(texture);
		}
		get().names.remove(texture);
		save();
		refreshOwn();
	}

	public static Set<String> own() {
		Source source = source(OWN);
		return source == null ? Set.of() : source.textures();
	}

	private static void refreshOwn() {
		if (!scanned) {
			return;
		}
		SOURCES.removeIf(s -> s.id().equals(OWN));
		SOURCES.add(new Source(OWN, "My textures", null, ownTextures()));
		IMAGES.keySet().removeIf(k -> k.startsWith(OWN + "|"));
		METAS.keySet().removeIf(k -> k.startsWith(OWN + "|"));
	}

	// ------------------------------------------------------------------ picks and presets

	public static Saved get() {
		if (!loaded) {
			load();
		}
		return saved;
	}

	/** What the game shows now for a texture with no pick: which pack it comes from. Cached. */
	private static final Map<String, String> ACTIVE = new java.util.concurrent.ConcurrentHashMap<>();
	private static boolean unapplied;

	/**
	 * The pack a texture comes from: your pick if you made one, otherwise the pack the
	 * game is using for it now (one of your enabled packs, or vanilla).
	 */
	public static String pick(String texture) {
		String explicit = get().picks.get(texture);
		if (explicit != null) {
			return explicit;
		}
		return own().contains(texture) ? OWN : active(texture);
	}

	/** The name of your own version of a texture, or "My texture" if you didn't name it. */
	public static String ownName(String texture) {
		String name = get().names.get(texture);
		return name == null || name.isBlank() ? "My texture" : name;
	}

	public static void setOwnName(String texture, String name) {
		if (name == null || name.isBlank()) {
			get().names.remove(texture);
		} else {
			get().names.put(texture, name.strip());
		}
		save();
	}

	/** How a pack is called for one texture; your own textures use the name you gave them. */
	public static String sourceName(String sourceId, String texture) {
		if (sourceId.equals(OWN)) {
			return ownName(texture);
		}
		Source source = source(sourceId);
		return source == null ? sourceId : source.name();
	}

	/** Your pick for a texture, or null if you didn't pick one. */
	public static String explicitPick(String texture) {
		return get().picks.get(texture);
	}

	/** The scanned pack the game loads this texture from now, ignoring our own mix. */
	public static String active(String texture) {
		return ACTIVE.computeIfAbsent(texture, t -> {
			Identifier id = Identifier.tryParse(t);
			if (id == null) {
				return VANILLA;
			}
			for (var resource : Minecraft.getInstance().getResourceManager().getResourceStack(id).reversed()) {
				String packId = resource.sourcePackId();
				if (packId.equals(MIX_ID)) {
					continue; // our mix only holds picks; look at what is under it
				}
				return source(packId) != null ? packId : VANILLA;
			}
			return VANILLA;
		});
	}

	/** Picking vanilla is kept too, so it wins over your other enabled packs. */
	public static void setPick(String texture, String sourceId) {
		get().picks.put(texture, sourceId);
		unapplied = true;
		save();
	}

	/** Forget which pack each texture comes from, after your packs changed or reloaded. */
	public static void forgetActive() {
		ACTIVE.clear();
	}

	/** Whether there are picks or saved textures that Apply hasn't built yet. */
	public static boolean unapplied() {
		return unapplied;
	}

	public static void markUnapplied() {
		unapplied = true;
	}

	public static void savePreset(String name) {
		get().presets.put(name, new TreeMap<>(get().picks));
		save();
	}

	public static void loadPreset(String name) {
		Map<String, String> preset = get().presets.get(name);
		if (preset != null) {
			get().picks.clear();
			get().picks.putAll(preset);
			unapplied = true;
			save();
		}
	}

	public static void deletePreset(String name) {
		get().presets.remove(name);
		save();
	}

	public static void load() {
		loaded = true;
		if (!Files.exists(FILE)) {
			return;
		}
		try (Reader reader = Files.newBufferedReader(FILE)) {
			Saved read = GSON.fromJson(reader, Saved.class);
			if (read != null) {
				saved.picks = read.picks == null ? new TreeMap<>() : new TreeMap<>(read.picks);
				saved.presets = read.presets == null ? new TreeMap<>() : new TreeMap<>(read.presets);
				saved.names = read.names == null ? new TreeMap<>() : new TreeMap<>(read.names);
			}
		} catch (IOException | RuntimeException e) {
			System.err.println("[statshud] Could not read " + FILE + ": " + e);
		}
	}

	public static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			try (Writer writer = Files.newBufferedWriter(FILE)) {
				GSON.toJson(get(), writer);
			}
		} catch (IOException e) {
			System.err.println("[statshud] Could not save " + FILE + ": " + e);
		}
	}

	// ------------------------------------------------------------------ building the mix

	public static String lastMessage() {
		return lastMessage;
	}

	/** Writes the mix pack, puts it on top of your packs and reloads them. */
	public static CompletableFuture<Void> apply() {
		Minecraft mc = Minecraft.getInstance();
		Path folder = mc.getResourcePackDirectory().resolve(MIX_FOLDER);
		int files = 0;
		try {
			deleteFolder(folder);
			Files.createDirectories(folder);
			Files.writeString(folder.resolve("pack.mcmeta"), packMeta());
			for (Map.Entry<String, String> pick : get().picks.entrySet()) {
				if (!pick.getValue().equals(OWN) && writeTexture(folder, pick.getValue(), pick.getKey())) {
					files++;
				}
			}
			// Your own textures, unless you picked another pack (or vanilla) for that texture.
			for (String texture : own()) {
				if (pick(texture).equals(OWN) && writeTexture(folder, OWN, texture)) {
					files++;
				}
			}
		} catch (IOException e) {
			lastMessage = "Could not write the pack: " + e.getMessage();
			return CompletableFuture.completedFuture(null);
		}
		lastMessage = "Applied: " + files + " file" + (files == 1 ? "" : "s");
		unapplied = false;

		PackRepository repo = mc.getResourcePackRepository();
		repo.reload();
		List<String> selected = new ArrayList<>(repo.getSelectedIds());
		selected.remove(MIX_ID);
		if (repo.isAvailable(MIX_ID)) {
			selected.add(MIX_ID); // last = on top
		}
		List<String> before = List.copyOf(mc.options.resourcePacks);
		repo.setSelected(selected);
		mc.options.updateResourcePacks(repo);
		CompletableFuture<Void> done = before.equals(mc.options.resourcePacks)
				? mc.reloadResourcePacks() // same packs, new files: reload anyway
				: CompletableFuture.completedFuture(null);
		return done.whenComplete((v, e) -> ACTIVE.clear());
	}

	private static boolean writeTexture(Path folder, String sourceId, String texture) throws IOException {
		byte[] data = bytes(sourceId, texture);
		if (data == null) {
			return false;
		}
		Identifier id = Identifier.parse(texture);
		Path file = folder.resolve("assets").resolve(id.getNamespace()).resolve(id.getPath());
		Files.createDirectories(file.getParent());
		Files.write(file, data);
		Path metaFile = Path.of(file + ".mcmeta");
		byte[] meta = meta(sourceId, texture);
		if (meta != null) {
			Files.write(metaFile, meta);
		} else {
			Files.deleteIfExists(metaFile);
		}
		return true;
	}

	private static String packMeta() {
		JsonObject pack = new JsonObject();
		pack.addProperty("description", "Mixed with Stats HUD");
		//? if >=1.21.9 {
		PackFormat format = SharedConstants.getCurrentVersion().packVersion(PackType.CLIENT_RESOURCES);
		pack.add("min_format", formatJson(format));
		pack.add("max_format", formatJson(format));
		//?} else {
		/*pack.addProperty("pack_format", SharedConstants.getCurrentVersion().packVersion(PackType.CLIENT_RESOURCES));
		*///?}
		JsonObject root = new JsonObject();
		root.add("pack", pack);
		return GSON.toJson(root);
	}

//? if >=1.21.9 {
	private static JsonElement formatJson(PackFormat format) {
		var array = new com.google.gson.JsonArray();
		array.add(format.major());
		array.add(format.minor());
		return array;
	}
//?}

	private static void deleteFolder(Path folder) throws IOException {
		if (!Files.exists(folder)) {
			return;
		}
		try (Stream<Path> walk = Files.walk(folder)) {
			for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
				Files.delete(p);
			}
		}
	}

	// ------------------------------------------------------------------ names

	/** "minecraft:textures/item/diamond_sword.png" -> "Diamond Sword" */
	public static String prettyName(String texture) {
		String path = texture.substring(texture.lastIndexOf('/') + 1).replace(".png", "");
		StringBuilder out = new StringBuilder();
		for (String word : path.split("_")) {
			if (!word.isEmpty()) {
				out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1)).append(' ');
			}
		}
		return out.toString().strip();
	}

	/** "minecraft:textures/item/diamond_sword.png" -> "item" */
	public static String folder(String texture) {
		String path = Identifier.parse(texture).getPath();
		String rest = path.startsWith("textures/") ? path.substring(9) : path;
		int slash = rest.indexOf('/');
		return slash < 0 ? "" : rest.substring(0, slash);
	}

	public static String item(String name) {
		return "minecraft:textures/item/" + name + ".png";
	}

	/** A short list of the picks, for the status line. */
	public static Map<String, String> picks() {
		return new LinkedHashMap<>(get().picks);
	}
}
