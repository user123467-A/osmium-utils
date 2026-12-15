package imagetext;

import platform.Platform;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.Item;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.WrittenBookContent;

/**
 * Image Text: turns a picture into colored text, as an item's tooltip (name + lore) or as
 * written book pages, and a book editor for books with colored and styled text. The result is
 * a /give command to copy, or in creative mode the item itself.
 *
 * Standalone feature: its own init, key, lang file and settings under the "imagetext"
 * namespace. It imports nothing from the rest of the mod.
 */
public class ImageText {
	public static final String ID = "imagetext";
	/** Longest command a command block takes. */
	public static final int COMMAND_BLOCK_LIMIT = 32767;
	/** Longest command you can type in chat. */
	public static final int CHAT_LIMIT = 256;

	private static Screen pending;

	public void onInitializeClient() {
		KeyMapping open = key("open");
		Platform.command(ID, () -> pending = new ImageTextScreen(null));
		Platform.command("bookeditor", () -> pending = new BookEditorScreen(null));
		Platform.onTick(mc -> {
			while (open.consumeClick()) {
				mc.gui.setScreen(new ImageTextScreen(null));
			}
			if (pending != null) {
				// After the chat screen that ran the command has closed.
				mc.gui.setScreen(pending);
				pending = null;
			}
		});
	}

	private static KeyMapping key(String name) {
		KeyMapping.Category category = KeyCategory.get();
		return Platform.key(new KeyMapping("key." + ID + "." + name, InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category, 1));
	}

	// ---- Items ----

	private static Component plainName(String text) {
		return Component.literal(text).withStyle(Style.EMPTY.withItalic(false));
	}

	/** Paper whose tooltip is the picture: the name on top, then one lore line per row. */
	public static ItemStack tooltipItem(Pixels.Grid grid, Settings s) {
		Item item = item(s.item);
		ItemStack stack = new ItemStack(item == null ? Items.PAPER : item);
		if (!s.name.isBlank()) {
			stack.set(DataComponents.CUSTOM_NAME, plainName(s.name));
		}
		stack.set(DataComponents.LORE, new ItemLore(Pixels.tooltipRows(grid, s.shadow)));
		return stack;
	}

	/** The item with this id ("paper", "minecraft:diamond_sword"...), or null if there is none. */
	public static Item item(String id) {
		Identifier key = Identifier.tryParse(id == null ? "" : id.trim().toLowerCase(java.util.Locale.ROOT));
		if (key == null) {
			return null;
		}
		Item item = BuiltInRegistries.ITEM.getOptional(key).orElse(null);
		return item == null || item == Items.AIR ? null : item;
	}

	/** A signed book with these pages. */
	public static ItemStack book(String title, String author, List<Component> pages) {
		ItemStack stack = new ItemStack(Items.WRITTEN_BOOK);
		List<Filterable<Component>> filterable = new ArrayList<>();
		for (Component page : pages) {
			filterable.add(Filterable.passThrough(page));
		}
		String t = title.isBlank() ? "Book" : title;
		if (t.length() > 32) {
			t = t.substring(0, 32);
		}
		stack.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough(t), author, 0, filterable, true));
		return stack;
	}

	public static String playerName() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player == null ? "" : mc.player.getName().getString();
	}

	// ---- Output ----

	/** "/give @s minecraft:paper[...]" that makes this exact item, or null outside a world. */
	public static String giveCommand(ItemStack stack) {
		Minecraft mc = Minecraft.getInstance();
		if (stack == null || stack.isEmpty() || mc.level == null) {
			return null;
		}
		Tag tag;
		try {
			tag = ItemStack.CODEC.encodeStart(mc.level.registryAccess().createSerializationContext(NbtOps.INSTANCE), stack)
					.result().orElse(null);
		} catch (RuntimeException e) {
			return null;
		}
		if (!(tag instanceof CompoundTag compound)) {
			return null;
		}
		StringBuilder sb = new StringBuilder("/give @s ").append(BuiltInRegistries.ITEM.getKey(stack.getItem()));
		if (compound.get("components") instanceof CompoundTag components) {
			//? if >=1.21.5 {
			Set<String> keys = components.keySet();
			//?} else {
			/*Set<String> keys = components.getAllKeys();
			*///?}
			List<String> parts = new ArrayList<>();
			for (String key : keys) {
				parts.add(key + "=" + components.get(key));
			}
			if (!parts.isEmpty()) {
				sb.append('[').append(String.join(",", parts)).append(']');
			}
		}
		return sb.toString();
	}

	/** Copies the /give command; tells {@code status} what happened. */
	public static void copy(ItemStack stack, Consumer<String> status) {
		String command = giveCommand(stack);
		if (command == null) {
			status.accept("§cJoin a world first (the command is made from the game's item data)");
			return;
		}
		Minecraft.getInstance().keyboardHandler.setClipboard(command);
		if (command.length() > COMMAND_BLOCK_LIMIT) {
			status.accept("§eCopied, but it's " + command.length() + " characters: too long even for a command block (max "
					+ COMMAND_BLOCK_LIMIT + "). Make it smaller or use Give in creative.");
		} else if (command.length() > CHAT_LIMIT) {
			status.accept("§aCopied " + command.length() + " characters. Too long for chat: paste it into a command block.");
		} else {
			status.accept("§aCopied " + command.length() + " characters.");
		}
	}

	/** In creative mode, puts the item in the first free slot of your inventory. */
	public static void give(ItemStack stack, Consumer<String> status) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.gameMode == null) {
			status.accept("§cJoin a world first");
			return;
		}
		if (!mc.player.isCreative()) {
			status.accept("§cGive only works in creative mode. Copy the command instead (needs op).");
			return;
		}
		int slot = mc.player.getInventory().getFreeSlot();
		if (slot < 0 || slot > 35) {
			status.accept("§cYour inventory is full");
			return;
		}
		mc.player.getInventory().setItem(slot, stack.copy());
		// Inventory slots 0-8 are the hotbar, which is slots 36-44 of the inventory screen.
		mc.gameMode.handleCreativeModeItemAdd(stack.copy(), slot < 9 ? 36 + slot : slot);
		status.accept("§aGave you the item (slot " + (slot + 1) + ")");
	}
}
