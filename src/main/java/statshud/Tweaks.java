package statshud;

import platform.Platform;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.item.equipment.trim.TrimMaterial;
import net.minecraft.world.item.equipment.trim.TrimPattern;

/**
 * Client-side look tweaks: held item size and position, shield height, swing speed,
 * fire overlay, particles, totem pop, crosshair, hearts and armor trims. They only change what you see,
 * take effect immediately, and are saved to config/statshud-tweaks.json.
 */
public final class Tweaks {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = Platform.configDir().resolve("statshud-tweaks.json");

	public static final int GRID = 15;

	/** Size, position and turn of a held item. Position is in screen space; X is mirrored for the left hand. */
	public static final class Held {
		public float size = 1f;
		public float x;
		public float y;
		public float z;
		public float rotX;
		public float rotY;
		public float rotZ;

		public boolean isDefault() {
			return size == 1f && x == 0f && y == 0f && z == 0f && rotX == 0f && rotY == 0f && rotZ == 0f;
		}

		public void reset() {
			copyFrom(new Held());
		}

		public void copyFrom(Held other) {
			size = other.size;
			x = other.x;
			y = other.y;
			z = other.z;
			rotX = other.rotX;
			rotY = other.rotY;
			rotZ = other.rotZ;
		}
	}

	public enum Particle {
		CRIT("Hide crit hits"), SHARPNESS("Hide sharpness hits"), EATING("Hide eating crumbs"),
		BLOCK_BREAKING("Hide block breaking"), TOTEM("Hide totem particles"), EXPLOSIONS("Hide explosions"),
		POTION("Hide potion swirls"), SWEEP("Hide sweep attacks"), DAMAGE("Hide damage hearts"),
		MACE_WIND("Hide mace & wind bursts");

		public final String label;

		Particle(String label) {
			this.label = label;
		}
	}

	public enum Crosshair {
		VANILLA("Vanilla"), HIDDEN("Hidden"), DOT("Dot"), PLUS("Plus"), SMALL_PLUS("Small plus"), GAP_PLUS("Gap plus"),
		X("X"), CIRCLE("Circle"), CUSTOM("My own");

		public final String label;

		Crosshair(String label) {
			this.label = label;
		}
	}

	/** The trim shown on one armor piece instead of its real one. */
	public static final class Trim {
		/** Trim pattern id, REAL_TRIM or NO_TRIM. */
		public String pattern = REAL_TRIM;
		/** Trim material id. */
		public String material = "minecraft:gold";
	}

	/** A heart color setting that leaves the heart as your resource packs have it. */
	public static final int REAL_COLOR = -1;
	public static final String REAL_TRIM = "";
	public static final String NO_TRIM = "none";
	public static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
			EquipmentSlot.FEET);

	/** Everything that is saved. Field names are the JSON keys. */
	public static final class Settings {
		public Held mainHand = new Held();
		public Held offHand = new Held();
		/** item id -> its own settings, used instead of the hand's */
		public Map<String, Held> items = new LinkedHashMap<>();

		/** 0 = normal, 1 = 60% of the screen lower. */
		public float shieldLower;
		public boolean sideShield;

		public float fireLower;
		public boolean hideFire;

		public Map<String, Boolean> particles = new LinkedHashMap<>();
		/** Size of every particle, 1 = normal. */
		public float particleSize = 1f;
		/** Particle name -> its own size on top of that; not listed = 1. */
		public Map<String, Float> particleSizes = new LinkedHashMap<>();
		/** 0 hides the big totem on screen, 1 is normal. */
		public float totemSize = 1f;

		public String crosshair = Crosshair.VANILLA.name();
		public int crosshairColor = 0xFFFFFF;
		/** GRID*GRID characters, '1' = painted */
		public String customCrosshair = "";

		public boolean hardcoreHearts;
		/** RGB, or REAL_COLOR. */
		public int heartColor = REAL_COLOR;
		public int absorptionColor = REAL_COLOR;

		/** Visual swing speed in percent (100 = normal). */
		public int swingSpeed = 100;

		/** Armor slot name -> the trim shown on it; not listed = its real trim. */
		public Map<String, Trim> trims = new LinkedHashMap<>();
	}

	private static Settings settings = new Settings();
	private static boolean loaded;

	private Tweaks() {
	}

	public static Settings get() {
		if (!loaded) {
			load();
		}
		return settings;
	}

	// Osmium Utils and Osmium PvP Utils both have these tweaks and share their config file. Only one of them
	// applies them (the one whose Tweaks window was opened last), or every change would happen twice.
	private static final String OWNER = "osmium.tweaks.owner";
	private static final String ME = "statshud";
	private static final Settings OFF = new Settings();
	private static boolean wasActive = true;

	/** True if this mod applies the tweaks. Reloads the file when it takes over from the other mod. */
	public static boolean active() {
		Object owner = System.getProperties().putIfAbsent(OWNER, ME);
		boolean on = owner == null || ME.equals(owner);
		if (on && !wasActive) {
			load();
		}
		wasActive = on;
		return on;
	}

	/** Makes this mod the one that applies the tweaks (its Tweaks window was opened). */
	public static void claim() {
		System.getProperties().put(OWNER, ME);
		active();
	}

	/** The settings for the mixins: untouched defaults while the other mod applies the tweaks. */
	public static Settings view() {
		return active() ? get() : OFF;
	}

	// ------------------------------------------------------------------ held items

	/** The settings that apply to this stack in this hand: its own override if it has one. */
	public static Held held(InteractionHand hand, ItemStack stack) {
		Settings s = get();
		if (!stack.isEmpty()) {
			Held own = s.items.get(itemId(stack));
			if (own != null) {
				return own;
			}
		}
		return hand == InteractionHand.MAIN_HAND ? s.mainHand : s.offHand;
	}

	public static String itemId(ItemStack stack) {
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
	}

	/** +1 for an item drawn on the right side of the screen, -1 for the left. */
	public static float side(InteractionHand hand) {
		HumanoidArm main = Minecraft.getInstance().options.mainHand().get();
		HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? main : main.getOpposite();
		return arm == HumanoidArm.RIGHT ? 1f : -1f;
	}

	// ------------------------------------------------------------------ fire preview

	private static long firePreviewUntil;

	/** Shows the fire overlay for a few seconds, only on screen. */
	public static void previewFire() {
		firePreviewUntil = System.currentTimeMillis() + 3000;
	}

	public static boolean firePreview() {
		return System.currentTimeMillis() < firePreviewUntil;
	}

	// ------------------------------------------------------------------ swing

	public static int swingDuration(int vanilla) {
		int speed = get().swingSpeed;
		if (speed == 100 || speed <= 0) {
			return vanilla;
		}
		return Math.max(1, Math.round(vanilla * 100f / speed));
	}

	// ------------------------------------------------------------------ armor trims

	/** The picked trim of an armor slot, to change it. */
	public static Trim trim(EquipmentSlot slot) {
		return get().trims.computeIfAbsent(slot.getName(), name -> new Trim());
	}

	/** Every trim pattern or material of the world you're in, including those of a server's data packs. */
	public static <T> List<Holder.Reference<T>> trimParts(ResourceKey<Registry<T>> registry) {
		Minecraft mc = Minecraft.getInstance();
		return mc.level == null ? List.of()
				: mc.level.registryAccess().lookup(registry).map(all -> all.listElements().toList()).orElse(List.of());
	}

	private static <T> Holder<T> trimPart(ResourceKey<Registry<T>> registry, String id) {
		for (Holder.Reference<T> part : trimParts(registry)) {
			if (part.getRegisteredName().equals(id)) {
				return part;
			}
		}
		return null;
	}

	/** The armor to draw: your own gets its picked trim, on a copy, so the real item (and what others see) stays as it is. */
	public static ItemStack withTrim(LivingEntity wearer, EquipmentSlot slot, ItemStack stack) {
		if (wearer != Minecraft.getInstance().player || !active() || !stack.is(ItemTags.TRIMMABLE_ARMOR)) {
			return stack;
		}
		Trim trim = get().trims.get(slot.getName());
		if (trim == null || REAL_TRIM.equals(trim.pattern)) {
			return stack;
		}
		ItemStack shown = stack.copy();
		if (NO_TRIM.equals(trim.pattern)) {
			shown.remove(DataComponents.TRIM);
			return shown;
		}
		Holder<TrimPattern> pattern = trimPart(Registries.TRIM_PATTERN, trim.pattern);
		Holder<TrimMaterial> material = trimPart(Registries.TRIM_MATERIAL, trim.material);
		if (pattern == null || material == null) {
			return stack; // this server or version doesn't have it
		}
		shown.set(DataComponents.TRIM, new ArmorTrim(material, pattern));
		return shown;
	}

	// ------------------------------------------------------------------ particles

	public static boolean hidden(Particle particle) {
		return get().particles.getOrDefault(particle.name(), false);
	}

	public static void setHidden(Particle particle, boolean hide) {
		get().particles.put(particle.name(), hide);
		save();
	}

	public static boolean anyParticleHidden() {
		return get().particles.containsValue(true);
	}

	/** Whether a particle of this kind should be dropped. */
	public static boolean hides(ParticleOptions options) {
		Particle kind = kind(options);
		return kind != null && hidden(kind);
	}

	/** This kind's own size, 1 = normal. */
	public static float size(Particle particle) {
		return get().particleSizes.getOrDefault(particle.name(), 1f);
	}

	public static void setSize(Particle particle, float size) {
		if (size == 1f) {
			get().particleSizes.remove(particle.name());
		} else {
			get().particleSizes.put(particle.name(), size);
		}
	}

	/** How much bigger a particle is drawn: the size of all particles times its kind's own size (null = no kind). */
	public static float particleScale(Particle particle) {
		return get().particleSize * (particle == null ? 1f : size(particle));
	}

	/** The kind a particle belongs to, or null if it has none. */
	public static Particle kind(ParticleOptions options) {
		ParticleType<?> type = options.getType();
		if (type == ParticleTypes.CRIT) {
			return Particle.CRIT;
		}
		if (type == ParticleTypes.ENCHANTED_HIT) {
			return Particle.SHARPNESS;
		}
		if (type == ParticleTypes.ITEM) {
			return Particle.EATING;
		}
		if (type == ParticleTypes.TOTEM_OF_UNDYING) {
			return Particle.TOTEM;
		}
		if (type == ParticleTypes.EXPLOSION || type == ParticleTypes.EXPLOSION_EMITTER) {
			return Particle.EXPLOSIONS;
		}
		if (type == ParticleTypes.ENTITY_EFFECT) {
			return Particle.POTION;
		}
		if (type == ParticleTypes.SWEEP_ATTACK) {
			return Particle.SWEEP;
		}
		if (type == ParticleTypes.DAMAGE_INDICATOR) {
			return Particle.DAMAGE;
		}
		if (type == ParticleTypes.GUST || type == ParticleTypes.SMALL_GUST || type == ParticleTypes.GUST_EMITTER_LARGE
				|| type == ParticleTypes.GUST_EMITTER_SMALL || type == ParticleTypes.DUST_PILLAR) {
			return Particle.MACE_WIND;
		}
		return null;
	}

	// ------------------------------------------------------------------ crosshair

	public static Crosshair crosshair() {
		try {
			return Crosshair.valueOf(get().crosshair);
		} catch (IllegalArgumentException e) {
			return Crosshair.VANILLA;
		}
	}

	/** The pixels of a crosshair shape, GRID x GRID, row by row. */
	public static boolean[] pixels(Crosshair shape) {
		boolean[] p = new boolean[GRID * GRID];
		int c = GRID / 2;
		switch (shape) {
			case DOT -> {
				set(p, c, c);
				set(p, c - 1, c);
				set(p, c, c - 1);
				set(p, c - 1, c - 1);
			}
			case PLUS -> {
				for (int i = 2; i < GRID - 2; i++) {
					set(p, i, c);
					set(p, c, i);
				}
			}
			case SMALL_PLUS -> {
				for (int i = c - 3; i <= c + 3; i++) {
					set(p, i, c);
					set(p, c, i);
				}
			}
			case GAP_PLUS -> {
				for (int i = 2; i < GRID - 2; i++) {
					if (Math.abs(i - c) >= 3) {
						set(p, i, c);
						set(p, c, i);
					}
				}
				set(p, c, c);
			}
			case X -> {
				for (int i = 3; i < GRID - 3; i++) {
					set(p, i, i);
					set(p, GRID - 1 - i, i);
				}
			}
			case CIRCLE -> {
				for (int y = 0; y < GRID; y++) {
					for (int x = 0; x < GRID; x++) {
						double d = Math.hypot(x - c, y - c);
						if (d > 4.4 && d < 5.5) {
							set(p, x, y);
						}
					}
				}
				set(p, c, c);
			}
			case CUSTOM -> {
				String s = get().customCrosshair;
				for (int i = 0; i < p.length && i < s.length(); i++) {
					p[i] = s.charAt(i) == '1';
				}
			}
			default -> {
			}
		}
		return p;
	}

	private static void set(boolean[] p, int x, int y) {
		p[y * GRID + x] = true;
	}

	public static void setCustom(boolean[] pixels) {
		StringBuilder s = new StringBuilder(pixels.length);
		for (boolean b : pixels) {
			s.append(b ? '1' : '0');
		}
		get().customCrosshair = s.toString();
		save();
	}

	// ------------------------------------------------------------------ saving

	public static void resetAll() {
		settings = new Settings();
		loaded = true;
		save();
	}

	public static void load() {
		loaded = true;
		if (!Files.exists(FILE)) {
			return;
		}
		try (Reader reader = Files.newBufferedReader(FILE)) {
			Settings read = GSON.fromJson(reader, Settings.class);
			if (read != null) {
				if (read.mainHand == null) {
					read.mainHand = new Held();
				}
				if (read.offHand == null) {
					read.offHand = new Held();
				}
				if (read.items == null) {
					read.items = new LinkedHashMap<>();
				}
				if (read.particles == null) {
					read.particles = new LinkedHashMap<>();
				}
				if (read.particleSizes == null) {
					read.particleSizes = new LinkedHashMap<>();
				}
				if (read.trims == null) {
					read.trims = new LinkedHashMap<>();
				}
				if (read.customCrosshair == null) {
					read.customCrosshair = "";
				}
				settings = read;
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
}
