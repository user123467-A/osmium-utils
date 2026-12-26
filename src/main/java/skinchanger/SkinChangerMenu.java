package skinchanger;

import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;

/** Buttons for the Osmium Utils main menu ("myutils_menu" entrypoint). */
public class SkinChangerMenu implements Consumer<BiConsumer<Supplier<String>, Runnable>> {
	@Override
	public void accept(BiConsumer<Supplier<String>, Runnable> add) {
		add.accept(() -> "Skin Changer|Open", () -> {
			Minecraft mc = Minecraft.getInstance();
			mc.gui.setScreen(new SkinsScreen(mc.gui.screen()));
		});
	}

	/** Commands for the Osmium Utils commands list ("myutils_commands" entrypoint). */
	public static class Commands implements Supplier<Map<String, String>> {
		@Override
		public Map<String, String> get() {
			return Map.of("Skin Changer|/skinchanger", "Change your skin without restarting the game");
		}
	}
}
