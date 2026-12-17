package osmiumutils.common;

import java.lang.reflect.Field;
import java.util.List;

import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

/**
 * The "Osmium Utils" heading in Controls that all keys are under.
 * Installed together, the Osmium mods share it: whichever loads first registers it and the others reuse that
 * same instance, since Controls groups keys by the exact category object.
 */
public final class KeyCategory {
	public static final Identifier ID = Identifier.fromNamespaceAndPath("myutils", "main");

	private KeyCategory() {
	}

	//? if >=1.21.9 {
	private static final String SHARED = "myutils.keycategory";

	@SuppressWarnings("unchecked")
	public static KeyMapping.Category get() {
		// Whichever feature comes first registers it and leaves it here for the others.
		if (System.getProperties().get(SHARED) instanceof KeyMapping.Category shared) {
			return shared;
		}
		KeyMapping.Category category;
		try {
			category = KeyMapping.Category.register(ID);
		} catch (IllegalArgumentException alreadyRegistered) {
			category = find();
		}
		System.getProperties().put(SHARED, category);
		return category;
	}

	// Registered by a mod that doesn't use the shared property (e.g. Osmium Utils Extras).
	@SuppressWarnings("unchecked")
	private static KeyMapping.Category find() {
		try {
			Field f = KeyMapping.Category.class.getDeclaredField("SORT_ORDER");
			f.setAccessible(true);
			for (KeyMapping.Category c : (List<KeyMapping.Category>) f.get(null)) {
				if (c.id().equals(ID)) {
					return c;
				}
			}
		} catch (ReflectiveOperationException e) {
			// fall through
		}
		return new KeyMapping.Category(ID);
	}
	//?} else {
	/*public static String get() {
		// Before 1.21.9 categories were just their translation key.
		return "key.category.myutils.main";
	}
	*///?}
}
