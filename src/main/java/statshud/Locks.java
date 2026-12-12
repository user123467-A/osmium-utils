package statshud;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

/**
 * Item locks. A lock belongs to an item (its type, name, enchantments and lore),
 * not to a slot, so the item can be moved around freely inside your inventory and
 * stays locked wherever it goes. Locked items can't be dropped or put into a chest
 * or any other container. Locks are saved per server (or singleplayer world) and
 * only go away when you unlock them.
 */
public final class Locks {
	public enum Mode {
		NONE, LOCK, UNLOCK
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("statshud-locks.json");

	private static final int RED = 0xFFFF3030;
	private static final int RED_TINT = 0x55FF0000;

	/** server -> keys of locked items */
	private static Map<String, Set<String>> all = new HashMap<>();
	private static boolean loaded;
	private static Mode mode = Mode.NONE;
	private static long lastWarning;

	private Locks() {
	}

	// ---- mode (set by the Lock / Unlock buttons) ----

	public static Mode mode() {
		return mode;
	}

	public static void setMode(Mode newMode) {
		mode = mode == newMode ? Mode.NONE : newMode;
	}

	public static void resetMode() {
		mode = Mode.NONE;
	}

	// ---- queries ----

	/**
	 * What makes two items "the same item" for locking: type, displayed name,
	 * enchantments and lore. Durability is left out, so a sword stays locked as it wears down.
	 */
	public static String key(ItemStack stack) {
		if (stack.isEmpty()) {
			return "";
		}
		StringBuilder key = new StringBuilder();
		key.append(BuiltInRegistries.ITEM.getKey(stack.getItem())).append('|').append(stack.getHoverName().getString());
		Set<String> enchants = new TreeSet<>();
		stack.getEnchantments().entrySet().forEach(e -> enchants.add(e.getKey().getRegisteredName() + "=" + e.getIntValue()));
		key.append('|').append(String.join(",", enchants));
		ItemLore lore = stack.get(DataComponents.LORE);
		if (lore != null) {
			lore.lines().forEach(line -> key.append('|').append(line.getString()));
		}
		return key.toString();
	}

	private static Set<String> current() {
		load();
		return all.computeIfAbsent(serverKey(), k -> new TreeSet<>());
	}

	public static boolean isLocked(ItemStack stack) {
		return !stack.isEmpty() && current().contains(key(stack));
	}

	/** Is the item in the player's inventory slot {@code index} locked? */
	public static boolean isLocked(int index) {
		Player player = Minecraft.getInstance().player;
		return player != null && index >= 0 && index < player.getInventory().getContainerSize()
				&& isLocked(player.getInventory().getItem(index));
	}

	/** Is this a slot of the player's own inventory holding a locked item? */
	public static boolean isLocked(Slot slot) {
		return slot != null && isPlayerSlot(slot) && isLocked(slot.getItem());
	}

	/** Slots that belong to the player's inventory (including armor and offhand), not a chest or crafting grid. */
	public static boolean isPlayerSlot(Slot slot) {
		return slot.container instanceof Inventory;
	}

	// ---- changes ----

	/** Lock or unlock the item in a clicked slot, depending on the current mode. */
	public static void applyMode(Slot slot) {
		if (slot == null || !isPlayerSlot(slot) || slot.getItem().isEmpty() || mode == Mode.NONE) {
			return;
		}
		if (mode == Mode.LOCK) {
			current().add(key(slot.getItem()));
		} else {
			current().remove(key(slot.getItem()));
		}
		save();
	}

	public static void warn() {
		Minecraft mc = Minecraft.getInstance();
		long now = System.currentTimeMillis();
		if (mc.player != null && now - lastWarning > 500) {
			lastWarning = now;
			mc.player.sendOverlayMessage(Component.literal("§cThat item is locked"));
		}
	}

	// ---- drawing ----

	/** Red tint, border and a small padlock over a slot at (x, y). */
	public static void drawLocked(GuiGraphicsExtractor graphics, int x, int y) {
		graphics.fill(x, y, x + 16, y + 16, RED_TINT);
		graphics.fill(x, y, x + 16, y + 1, RED);
		graphics.fill(x, y + 15, x + 16, y + 16, RED);
		graphics.fill(x, y, x + 1, y + 16, RED);
		graphics.fill(x + 15, y, x + 16, y + 16, RED);
		// Padlock in the top-right corner: shackle then body.
		int px = x + 10;
		int py = y + 1;
		graphics.fill(px + 1, py, px + 4, py + 1, RED);
		graphics.fill(px, py + 1, px + 1, py + 3, RED);
		graphics.fill(px + 4, py + 1, px + 5, py + 3, RED);
		graphics.fill(px - 1, py + 3, px + 6, py + 7, RED);
	}

	/** Marks locked items on the hotbar. */
	public static void drawHotbar(GuiGraphicsExtractor graphics, Minecraft mc) {
		if (mc.gui.screen() != null) {
			return;
		}
		int left = graphics.guiWidth() / 2 - 90;
		int y = graphics.guiHeight() - 19;
		for (int i = 0; i < 9; i++) {
			if (isLocked(i)) {
				drawLocked(graphics, left + i * 20 + 2, y);
			}
		}
	}

	// ---- storage ----

	private static String serverKey() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.getCurrentServer() != null) {
			return "server:" + mc.getCurrentServer().ip;
		}
		if (mc.getSingleplayerServer() != null) {
			return "world:" + mc.getSingleplayerServer().getWorldData().getLevelName();
		}
		return "unknown";
	}

	private static void load() {
		if (loaded) {
			return;
		}
		loaded = true;
		if (!Files.exists(FILE)) {
			return;
		}
		try (Reader reader = Files.newBufferedReader(FILE)) {
			JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
			for (Map.Entry<String, JsonElement> server : root.entrySet()) {
				Set<String> keys = new TreeSet<>();
				JsonElement value = server.getValue();
				if (value.isJsonArray()) {
					value.getAsJsonArray().forEach(k -> keys.add(k.getAsString()));
				}
				// (Older versions saved slot -> item objects; those can't be turned into item keys, so they are dropped.)
				all.put(server.getKey(), keys);
			}
		} catch (IOException | RuntimeException e) {
			all = new HashMap<>();
		}
	}

	private static void save() {
		try (Writer writer = Files.newBufferedWriter(FILE)) {
			GSON.toJson(all, writer);
		} catch (IOException e) {
			// Locks still work for this session; they just won't be remembered.
		}
	}
}
