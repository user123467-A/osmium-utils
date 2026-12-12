package damagepreview;

import java.lang.reflect.Field;
import java.util.List;

import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

/**
 * The shared "Osmium Utils" heading in Controls. Every feature keeps its own copy of this class
 * (no shared imports), and whichever loads first registers the category; the rest reuse that
 * same instance, since Controls groups keys by the exact category object.
 */
final class KeyCategory {
	static final Identifier ID = Identifier.fromNamespaceAndPath("myutils", "main");

	private KeyCategory() {
	}

	@SuppressWarnings("unchecked")
	static KeyMapping.Category get() {
		try {
			return KeyMapping.Category.register(ID);
		} catch (IllegalArgumentException alreadyRegistered) {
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
	}
}
