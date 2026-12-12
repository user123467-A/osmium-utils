package damagepreview;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;

/** Buttons for the Osmium Utils main menu ("myutils_menu" entrypoint); JDK types only, so no dependency on it. */
public class DamagePreviewMenu implements Consumer<BiConsumer<Supplier<String>, Runnable>> {
	@Override
	public void accept(BiConsumer<Supplier<String>, Runnable> add) {
		add.accept(() -> "Damage Preview|" + (Settings.get().enabled ? "ON" : "OFF"), () -> {
			Settings st = Settings.get();
			st.enabled = !st.enabled;
			st.save();
		});
		add.accept(() -> "Damage Preview|Settings", () -> {
			Minecraft mc = Minecraft.getInstance();
			mc.gui.setScreen(new SettingsScreen(mc.gui.screen()));
		});
	}

	/**
	 * Commands for the Osmium Utils commands list ("myutils_commands" entrypoint): "Section|/command" to what it does.
	 * JDK types only, so no dependency on the menu.
	 */
	public static class Commands implements Supplier<Map<String, String>> {
		@Override
		public Map<String, String> get() {
			Map<String, String> m = new LinkedHashMap<>();
			m.put("Damage Preview|/damagepreview", "Open damage preview settings");
			return m;
		}
	}
}
