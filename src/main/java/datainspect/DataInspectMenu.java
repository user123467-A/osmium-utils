package datainspect;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;

/** Buttons for the Osmium Utils main menu ("myutils_menu" entrypoint); JDK types only, so no dependency on it. */
public class DataInspectMenu implements Consumer<BiConsumer<Supplier<String>, Runnable>> {
	@Override
	public void accept(BiConsumer<Supplier<String>, Runnable> add) {
		add.accept(() -> "Data Inspector|" + (Settings.get().itemTooltip ? "ON" : "OFF"), () -> {
			Settings st = Settings.get();
			st.itemTooltip = !st.itemTooltip;
			st.save();
		});
		add.accept(() -> "Data Inspector|Settings", () -> {
			Minecraft mc = Minecraft.getInstance();
			mc.gui.setScreen(new SettingsScreen(mc.gui.screen()));
		});
	}

	/** Commands for the Osmium Utils commands list ("myutils_commands" entrypoint). */
	public static class Commands implements Supplier<Map<String, String>> {
		@Override
		public Map<String, String> get() {
			Map<String, String> m = new LinkedHashMap<>();
			m.put("Data Inspector|/datainspect", "Open data inspector settings");
			m.put("Data Inspector|/copyitemdata", "Copy the data of the item in your hand");
			return m;
		}
	}
}
