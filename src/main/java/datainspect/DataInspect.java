package datainspect;

import platform.Platform;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
//? if >=1.21.6 {
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueOutput;
//?}

/**
 * Data Inspector: shows the data (SNBT) of the item under your mouse in its tooltip, copies it
 * with Ctrl+Shift+C (as SNBT, a /give command or item + components), and shows the data the
 * client has for the entity you look at, in an overlay or a scrollable viewer.
 *
 * Standalone feature: its own init, keys, lang file and settings under the "datainspect"
 * namespace. It imports nothing from the rest of the mod.
 */
public class DataInspect {
	public static final String ID = "datainspect";
	private static final int GREEN = 0x55FF55;
	private static final int GRAY = 0x888888;

	private static boolean cWasDown;
	private static long copiedAt;
	private static ItemStack copiedStack = ItemStack.EMPTY;
	private static String copiedLabel = "";
	private static Entity locked;
	private static boolean openSettings;
	private static boolean copyHeld;
	private static List<Snbt.Line> overlay = List.of();
	private static String overlayTitle = "";

	private static String cachedSnbt;
	private static Snbt.Layout cachedLayout;
	private static List<Snbt.Line> cachedLines = List.of();

	public void onInitializeClient() {
		KeyMapping toggleKey = key("toggle");
		KeyMapping overlayKey = key("overlay");
		KeyMapping lockKey = key("lock");
		KeyMapping viewerKey = key("viewer");
		KeyMapping settingsKey = key("settings");

		Platform.onTooltip(DataInspect::tooltip);
		Platform.command(ID, () -> openSettings = true);
		Platform.command("copyitemdata", () -> copyHeld = true);
		Platform.hud(Identifier.fromNamespaceAndPath(ID, "overlay"), DataInspect::drawOverlay);

		Platform.onTick(mc -> {
			Settings s = Settings.get();
			while (toggleKey.consumeClick()) {
				s.itemTooltip = !s.itemTooltip;
				s.save();
				message(mc, "Item data in tooltips: " + (s.itemTooltip ? "§aON" : "§cOFF"));
			}
			while (overlayKey.consumeClick()) {
				s.entityOverlay = !s.entityOverlay;
				s.save();
				message(mc, "Entity data overlay: " + (s.entityOverlay ? "§aON" : "§cOFF"));
			}
			while (lockKey.consumeClick()) {
				toggleLock(mc);
			}
			while (viewerKey.consumeClick()) {
				openViewer(mc);
			}
			while (settingsKey.consumeClick()) {
				openSettings = true;
			}
			if (openSettings) {
				openSettings = false;
				mc.gui.setScreen(new SettingsScreen(null));
			}
			if (copyHeld) {
				copyHeld = false;
				if (mc.player != null) {
					ItemStack held = mc.player.getMainHandItem();
					if (held.isEmpty()) {
						message(mc, "§cHold an item to copy its data");
					} else {
						copy(held, s.copyAs);
					}
				}
			}
			if (mc.level == null) {
				locked = null;
			}
			if (mc.player != null && mc.player.tickCount % 4 == 0) {
				updateOverlay(mc);
			}
		});
	}

	private static KeyMapping key(String name) {
		KeyMapping.Category category = KeyCategory.get();
		return Platform.key(new KeyMapping("key." + ID + "." + name, InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category, 1));
	}

	// ---- Items ----

	/** The item's data as SNBT: everything (id, count, components) or only its changed components. Null if there is none. */
	public static String itemSnbt(ItemStack stack, Settings.Show show) {
		CompoundTag tag = itemTag(stack);
		if (tag == null) {
			return null;
		}
		if (show == Settings.Show.COMPONENTS) {
			Tag components = tag.get("components");
			return components == null ? "{}" : components.toString();
		}
		return tag.toString();
	}

	/** The item encoded the way the game saves it: {id, count, components}. */
	public static CompoundTag itemTag(ItemStack stack) {
		Minecraft mc = Minecraft.getInstance();
		if (stack == null || stack.isEmpty() || mc.level == null) {
			return null;
		}
		try {
			Tag tag = ItemStack.CODEC.encodeStart(mc.level.registryAccess().createSerializationContext(NbtOps.INSTANCE), stack)
					.result().orElse(null);
			return tag instanceof CompoundTag compound ? compound : null;
		} catch (RuntimeException e) {
			return null;
		}
	}

	/** "minecraft:stone[minecraft:custom_name=...,!minecraft:food]": the item argument of /give, /item and /clear. */
	public static String itemArgument(ItemStack stack) {
		CompoundTag tag = itemTag(stack);
		if (tag == null) {
			return null;
		}
		StringBuilder sb = new StringBuilder(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
		if (tag.get("components") instanceof CompoundTag components) {
			//? if >=1.21.5 {
			Set<String> keys = components.keySet();
			//?} else {
			/*Set<String> keys = components.getAllKeys();
			*///?}
			List<String> parts = new ArrayList<>();
			for (String key : keys) {
				parts.add(key.startsWith("!") ? key : key + "=" + components.get(key));
			}
			if (!parts.isEmpty()) {
				sb.append('[').append(String.join(",", parts)).append(']');
			}
		}
		return sb.toString();
	}

	/** A command that gives you this exact item. */
	public static String giveCommand(ItemStack stack) {
		String item = itemArgument(stack);
		if (item == null) {
			return null;
		}
		return "/give @s " + item + (stack.getCount() != 1 ? " " + stack.getCount() : "");
	}

	public static String copyText(ItemStack stack, Settings.CopyAs as) {
		return switch (as) {
			case SNBT -> itemSnbt(stack, Settings.Show.FULL);
			case GIVE -> giveCommand(stack);
			case ITEM -> itemArgument(stack);
		};
	}

	/** Puts the item's data on the clipboard; returns what was copied, or null. */
	public static String copy(ItemStack stack, Settings.CopyAs as) {
		String text = copyText(stack, as);
		if (text == null) {
			return null;
		}
		Minecraft mc = Minecraft.getInstance();
		mc.keyboardHandler.setClipboard(text);
		feedback(mc, as.label, text);
		copiedStack = stack.copy();
		return text;
	}

	static void feedback(Minecraft mc, String label, String text) {
		Settings s = Settings.get();
		copiedAt = System.currentTimeMillis();
		copiedLabel = label;
		if (s.copyMessage) {
			message(mc, "§aCopied " + label + " §7(" + text.length() + " characters)");
		}
		if (s.copySound) {
			//? if >=26.4 {
			/*mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.6F, 0.5F));
			*///?} else {
			mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.6F));
			//?}
		}
	}

	/** Called whenever an item tooltip is built: adds the data rows and handles Ctrl+Shift+C on the hovered item. */
	static void tooltip(ItemStack stack, List<Component> lines) {
		Minecraft mc = Minecraft.getInstance();
		if (stack.isEmpty() || mc.level == null || mc.gui.screen() == null) {
			return;
		}
		Settings s = Settings.get();
		boolean shift = shiftDown();
		boolean cDown = InputConstants.isKeyDown(InputConstants.KEY_C);
		if (s.copy && cDown && !cWasDown && shift && ctrlDown()) {
			copy(stack, s.copyAs);
		}
		cWasDown = cDown;
		if (s.copyMessage && System.currentTimeMillis() - copiedAt < 2000 && ItemStack.isSameItemSameComponents(stack, copiedStack)) {
			lines.add(Component.literal("Copied " + copiedLabel + "!").withColor(GREEN));
		}
		if (!s.itemTooltip) {
			return;
		}
		if (s.shiftOnly && !shift) {
			if (s.hint) {
				lines.add(Component.literal("Shift: item data" + (s.copy ? "  Ctrl+Shift+C: copy" : "")).withColor(GRAY));
			}
			return;
		}
		String snbt = itemSnbt(stack, s.show);
		if (snbt == null) {
			return;
		}
		for (Snbt.Line line : format(snbt, s.itemLayout())) {
			lines.add(component(line, s));
		}
	}

	/** Formats with a one-entry cache, since tooltips are rebuilt every frame. */
	static List<Snbt.Line> format(String snbt, Snbt.Layout layout) {
		if (!snbt.equals(cachedSnbt) || !layout.equals(cachedLayout)) {
			cachedLines = Snbt.format(snbt, layout);
			cachedSnbt = snbt;
			cachedLayout = layout;
		}
		return cachedLines;
	}

	public static Component component(Snbt.Line line, Settings s) {
		MutableComponent out = Component.empty();
		for (Snbt.Seg seg : line.segs()) {
			out.append(Component.literal(seg.text()).withColor(s.color(seg.kind())));
		}
		return out;
	}

	static boolean shiftDown() {
		return InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
	}

	static boolean ctrlDown() {
		return InputConstants.isKeyDown(InputConstants.KEY_LCONTROL) || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL);
	}

	// ---- Entities ----

	/** What the client knows about this entity, as the game would save it. Null if it can't be read. */
	public static CompoundTag entityTag(Entity entity) {
		try {
			//? if >=1.21.6 {
			TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, entity.level().registryAccess());
			entity.saveWithoutId(out);
			CompoundTag tag = out.buildResult();
			//?} else {
			/*CompoundTag tag = entity.saveWithoutId(new CompoundTag());
			*///?}
			tag.putString("id", EntityType.getKey(entity.getType()).toString());
			return tag;
		} catch (RuntimeException e) {
			System.err.println("[datainspect] could not read " + entity + ": " + e);
			e.printStackTrace();
			return null;
		}
	}

	/** The locked entity if it's still around, else the one under the crosshair. */
	public static Entity target(Minecraft mc) {
		if (locked != null && (locked.isRemoved() || locked.level() != mc.level)) {
			locked = null;
		}
		return locked != null ? locked : mc.crosshairPickEntity;
	}

	public static Entity locked() {
		return locked;
	}

	public static void lock(Entity entity) {
		locked = entity;
	}

	static void toggleLock(Minecraft mc) {
		if (locked != null) {
			locked = null;
			message(mc, "Entity data: unlocked");
			return;
		}
		Entity e = mc.crosshairPickEntity;
		if (e == null) {
			message(mc, "§cLook at an entity to lock it");
			return;
		}
		locked = e;
		message(mc, "Entity data: locked on §e" + e.getName().getString());
	}

	/** Opens the viewer for the locked / looked-at entity, else the held item. */
	static void openViewer(Minecraft mc) {
		Entity e = target(mc);
		if (e != null) {
			CompoundTag tag = entityTag(e);
			if (tag != null) {
				mc.gui.setScreen(new ViewerScreen(null, e.getName().getString(), tag.toString(), null));
				return;
			}
		}
		if (mc.player != null && !mc.player.getMainHandItem().isEmpty()) {
			ItemStack held = mc.player.getMainHandItem();
			mc.gui.setScreen(new ViewerScreen(null, held.getHoverName().getString(), itemSnbt(held, Settings.Show.FULL), held.copy()));
			return;
		}
		message(mc, "§cLook at an entity or hold an item");
	}

	static void updateOverlay(Minecraft mc) {
		Settings s = Settings.get();
		Entity e = s.entityOverlay ? target(mc) : null;
		CompoundTag tag = e == null ? null : entityTag(e);
		if (tag == null) {
			overlay = List.of();
			return;
		}
		overlayTitle = (locked != null ? "[Locked] " : "") + e.getName().getString() + " (" + EntityType.getKey(e.getType()) + ")";
		overlay = Snbt.format(tag.toString(), s.overlayLayout());
	}

	/** The overlay's heading: name and entity type (tests). */
	public static String overlayTitle() {
		return overlayTitle;
	}

	/** The overlay rows right now (tests). */
	public static List<Snbt.Line> overlay() {
		return overlay;
	}

	static void drawOverlay(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (overlay.isEmpty() || !Settings.get().entityOverlay || mc.gui.hud.isHidden()) {
			return;
		}
		Settings s = Settings.get();
		var font = mc.font;
		int w = font.width(overlayTitle);
		for (Snbt.Line line : overlay) {
			w = Math.max(w, font.width(line.text()));
		}
		int x = g.guiWidth() - w - 8;
		int y = 30;
		int h = (overlay.size() + 1) * 10 + 4;
		g.fill(x - 4, y - 4, x + w + 4, y + h, 0xA0000000);
		g.text(font, overlayTitle, x, y, 0xFFFFAA00, true);
		y += 12;
		for (Snbt.Line line : overlay) {
			int lx = x;
			for (Snbt.Seg seg : line.segs()) {
				g.text(font, seg.text(), lx, y, 0xFF000000 | s.color(seg.kind()), true);
				lx += font.width(seg.text());
			}
			y += 10;
		}
	}

	static void message(Minecraft mc, String text) {
		if (mc.player != null) {
			mc.player.sendOverlayMessage(Component.literal(text));
		}
	}
}
