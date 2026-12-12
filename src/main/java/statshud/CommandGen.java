package statshud;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;

/**
 * The choices made in the command generator, and the commands they turn into.
 * Kept in static fields so the generator remembers what you picked while the
 * game is running.
 */
public final class CommandGen {
	public enum Tab {
		GIVE("Give item"), SUMMON("Summon mob"), EFFECT("Effect"), ATTRIBUTE("Attribute");

		public final String title;

		Tab(String title) {
			this.title = title;
		}
	}

	public static final String[] OPERATIONS = {"add_value", "add_multiplied_base", "add_multiplied_total"};
	public static final String[] OPERATION_NAMES = {"+ amount", "+ % of base", "x (1 + amount)"};
	public static final String[] SLOTS = {"mainhand", "offhand", "hand", "head", "chest", "legs", "feet", "armor", "body",
			"any"};

	public record Enchant(String id, int level) {
	}

	public record Modifier(String attribute, double amount, int operation, int slot) {
	}

	public static Tab tab = Tab.GIVE;

	// ---- Give ----
	public static String giveTarget = "@p";
	public static String item = "minecraft:diamond_sword";
	public static String count = "1";
	public static String itemName = "";
	public static final TextStyle ITEM_NAME_STYLE = new TextStyle("white");
	public static String lore = "";
	public static final TextStyle LORE_STYLE = new TextStyle("gray");
	public static boolean unbreakable;
	public static final List<Enchant> ENCHANTS = new ArrayList<>();
	public static final List<Modifier> MODIFIERS = new ArrayList<>();
	public static String newEnchant = "minecraft:sharpness";
	public static String newEnchantLevel = "5";
	public static String newModAttribute = "minecraft:attack_damage";
	public static String newModAmount = "5";
	public static int newModOperation = 0;
	public static int newModSlot = 0;

	// ---- Summon ----
	public static String mob = "minecraft:zombie";
	public static String position = "~ ~ ~";
	public static String mobName = "";
	public static final TextStyle MOB_NAME_STYLE = new TextStyle("white");
	public static boolean showName = true;
	public static String health = "";
	public static String mainhand = "";
	public static boolean noAi;
	public static boolean glowing;
	public static boolean persistent;
	public static boolean silent;
	public static boolean invulnerable;

	// ---- Effect ----
	public static String effectTarget = "@p";
	public static String effect = "minecraft:speed";
	public static String seconds = "30";
	public static boolean infinite;
	public static String effectLevel = "1";
	public static boolean hideParticles;
	public static boolean clearEffect;

	// ---- Attribute ----
	public static String attributeTarget = "@p";
	public static String attribute = "minecraft:luck";
	public static int attributeMode = 0;
	public static String attributeValue = "1";

	private CommandGen() {
	}

	/** The command for the current tab, without the leading slash. */
	public static String build() {
		return switch (tab) {
			case GIVE -> buildGive();
			case SUMMON -> buildSummon();
			case EFFECT -> buildEffect();
			case ATTRIBUTE -> buildAttribute();
		};
	}

	public static void addEnchant() {
		ENCHANTS.removeIf(e -> e.id().equals(newEnchant));
		ENCHANTS.add(new Enchant(newEnchant, clampInt(newEnchantLevel, 1, 1, 255)));
	}

	public static void addModifier() {
		MODIFIERS.add(new Modifier(newModAttribute, parseDouble(newModAmount, 1), newModOperation, newModSlot));
	}

	public static String buildGive() {
		List<String> parts = new ArrayList<>();
		if (!itemName.isBlank()) {
			parts.add("custom_name=" + ITEM_NAME_STYLE.snbt(itemName));
		}
		if (!lore.isBlank()) {
			StringJoiner lines = new StringJoiner(",", "[", "]");
			for (String line : lore.split("\\|")) {
				lines.add(LORE_STYLE.snbt(line.strip()));
			}
			parts.add("lore=" + lines);
		}
		if (!ENCHANTS.isEmpty()) {
			StringJoiner list = new StringJoiner(",", "{", "}");
			for (Enchant e : ENCHANTS) {
				list.add(quote(e.id()) + ":" + e.level());
			}
			parts.add("enchantments=" + list);
		}
		if (!MODIFIERS.isEmpty()) {
			StringJoiner list = new StringJoiner(",", "[", "]");
			for (int i = 0; i < MODIFIERS.size(); i++) {
				Modifier m = MODIFIERS.get(i);
				list.add("{type:" + quote(m.attribute()) + ",amount:" + number(m.amount()) + ",operation:"
						+ quote(OPERATIONS[m.operation()]) + ",id:" + quote("statshud:modifier_" + (i + 1)) + ",slot:"
						+ quote(SLOTS[m.slot()]) + "}");
			}
			parts.add("attribute_modifiers=" + list);
		}
		if (unbreakable) {
			parts.add("unbreakable={}");
		}
		String components = parts.isEmpty() ? "" : "[" + String.join(",", parts) + "]";
		return "give " + target(giveTarget) + " " + item + components + " " + clampInt(count, 1, 1, 6400);
	}

	public static String buildSummon() {
		List<String> tags = new ArrayList<>();
		if (!mobName.isBlank()) {
			tags.add("CustomName:" + MOB_NAME_STYLE.snbt(mobName));
			if (showName) {
				tags.add("CustomNameVisible:1b");
			}
		}
		if (!health.isBlank()) {
			double hp = Math.max(1, parseDouble(health, 20));
			tags.add("attributes:[{id:\"minecraft:max_health\",base:" + number(hp) + "}]");
			tags.add("Health:" + number(hp) + "f");
		}
		if (!mainhand.isBlank()) {
			tags.add("equipment:{mainhand:{id:" + quote(mainhand) + ",count:1}}");
		}
		if (noAi) {
			tags.add("NoAI:1b");
		}
		if (glowing) {
			tags.add("Glowing:1b");
		}
		if (persistent) {
			tags.add("PersistenceRequired:1b");
		}
		if (silent) {
			tags.add("Silent:1b");
		}
		if (invulnerable) {
			tags.add("Invulnerable:1b");
		}
		String pos = position.isBlank() ? "~ ~ ~" : position.strip();
		return "summon " + mob + " " + pos + (tags.isEmpty() ? "" : " {" + String.join(",", tags) + "}");
	}

	public static String buildEffect() {
		if (clearEffect) {
			return "effect clear " + target(effectTarget) + " " + effect;
		}
		String duration = infinite ? "infinite" : String.valueOf(clampInt(seconds, 30, 1, 1000000));
		int amplifier = clampInt(effectLevel, 1, 1, 256) - 1;
		return "effect give " + target(effectTarget) + " " + effect + " " + duration + " " + amplifier + " "
				+ hideParticles;
	}

	public static String buildAttribute() {
		String base = "attribute " + target(attributeTarget) + " " + attribute + " ";
		return switch (attributeMode) {
			case 0 -> base + "base set " + number(parseDouble(attributeValue, 1));
			case 1 -> base + "base get";
			case 2 -> base + "base reset";
			default -> base + "get";
		};
	}

	// ---- helpers ----

	private static String quote(String value) {
		return TextStyle.quote(value);
	}

	private static String target(String value) {
		return value.isBlank() ? "@p" : value.strip();
	}

	private static String number(double value) {
		if (value == Math.rint(value) && Math.abs(value) < 1e9) {
			return String.valueOf((long) value) + ".0";
		}
		return String.format(Locale.ROOT, "%s", value);
	}

	public static double parseDouble(String value, double fallback) {
		try {
			return Double.parseDouble(value.strip());
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	public static int clampInt(String value, int fallback, int min, int max) {
		try {
			return Math.clamp(Integer.parseInt(value.strip()), min, max);
		} catch (NumberFormatException e) {
			return fallback;
		}
	}
}
