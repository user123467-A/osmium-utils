package osmiumutils.common;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Buttons that set a key right on the screen they're on: click one, press a key (Esc for none). The same keys as in
 * Controls. A feature's keys are found by their name there ("Feature: what it does"). The screen hands its clicks and
 * key presses to {@link #click} and {@link #press} first.
 */
public final class KeyButtons {
	private final Map<Button, KeyMapping> buttons = new LinkedHashMap<>();
	private final Map<Button, String> before = new LinkedHashMap<>();
	private KeyMapping waiting;

	/** Every key of this feature, the first one being its main key. */
	public static List<KeyMapping> of(String feature) {
		List<KeyMapping> out = new ArrayList<>();
		for (KeyMapping key : Minecraft.getInstance().options.keyMappings) {
			if (name(key).startsWith(feature + ": ")) {
				out.add(key);
			}
		}
		return out;
	}

	/** "Feature: what it does" */
	public static String name(KeyMapping key) {
		return Component.translatable(key.getName()).getString();
	}

	/** What the key does, like "on/off". */
	public static String does(KeyMapping key) {
		String name = name(key);
		return name.substring(name.indexOf(": ") < 0 ? 0 : name.indexOf(": ") + 2);
	}

	/** Forgets the buttons of the last layout; call it first in init(). */
	public void clear() {
		buttons.clear();
		before.clear();
		waiting = null;
	}

	/** A wide button reading "Key (on/off): H". */
	public Button add(KeyMapping key, int x, int y, int w, int h) {
		return add(key, "Key (" + does(key) + "): ", x, y, w, h);
	}

	/** A narrow button reading "On/off key: H". */
	public Button addShort(KeyMapping key, int x, int y, int w, int h) {
		String does = does(key);
		return add(key, does.substring(0, 1).toUpperCase(Locale.ROOT) + does.substring(1) + " key: ", x, y, w, h);
	}

	public Button add(KeyMapping key, String text, int x, int y, int w, int h) {
		Button button = Button.builder(Component.empty(), b -> {
			waiting = key;
			refresh();
		}).bounds(x, y, w, h).build();
		buttons.put(button, key);
		before.put(button, text);
		refresh();
		return button;
	}

	private void refresh() {
		for (Button button : buttons.keySet()) {
			KeyMapping key = buttons.get(button);
			String also = key.isUnbound() ? null : sharedWith(key);
			String now = key.isUnbound() ? (before.get(button).isEmpty() ? "Set key" : before.get(button).startsWith("Key (") ? "none" : "-") : key.getTranslatedKeyMessage().getString();
			if (key == waiting) {
				button.setMessage(Component.literal("Press a key").withStyle(s -> s.withColor(0xFFFF55)));
			} else {
				button.setMessage(Component.literal(before.get(button) + now).withStyle(s -> also == null ? s : s.withColor(0xFF7A7A)));
			}
			button.setTooltip(Tooltip.create(Component.literal((also == null ? "" : "Also used by: " + also + "\n")
					+ name(key) + "\nClick, then press a key. Esc for none.")));
		}
	}

	/** Another key bind on the same key, or null. */
	private static String sharedWith(KeyMapping key) {
		for (KeyMapping other : Minecraft.getInstance().options.keyMappings) {
			if (other != key && !other.isUnbound() && other.saveString().equals(key.saveString())) {
				return name(other);
			}
		}
		return null;
	}

	/** True if a button was waiting for this key and took it. */
	public boolean press(KeyEvent event) {
		if (waiting == null) {
			return false;
		}
		//? if >=1.21.9 {
		InputConstants.Key pressed = InputConstants.getKey(event);
		//?} else {
		/*InputConstants.Key pressed = InputConstants.getKey(event.key(), event.scancode());
		*///?}
		set(event.key() == InputConstants.KEY_ESCAPE ? InputConstants.UNKNOWN : pressed);
		return true;
	}

	/** True if a button was waiting and took this mouse button. A left click stops waiting and then works as usual. */
	public boolean click(MouseButtonEvent event) {
		if (waiting == null) {
			return false;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			waiting = null;
			refresh();
			return false;
		}
		set(InputConstants.Type.MOUSE.getOrCreate(event.button()));
		return true;
	}

	private void set(InputConstants.Key to) {
		waiting.setKey(to);
		waiting = null;
		KeyMapping.resetMapping();
		Minecraft.getInstance().options.save();
		refresh();
	}
}
