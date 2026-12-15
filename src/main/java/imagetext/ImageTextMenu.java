package imagetext;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;

/** Buttons for the Osmium Utils main menu ("myutils_menu" entrypoint); JDK types only, so no dependency on it. */
public class ImageTextMenu implements Consumer<BiConsumer<Supplier<String>, Runnable>> {
	@Override
	public void accept(BiConsumer<Supplier<String>, Runnable> add) {
		add.accept(() -> "Image Text|Open", () -> {
			Minecraft mc = Minecraft.getInstance();
			mc.gui.setScreen(new ImageTextScreen(mc.gui.screen()));
		});
	}

	/** Commands for the Osmium Utils commands list ("myutils_commands" entrypoint). */
	public static class Commands implements Supplier<Map<String, String>> {
		@Override
		public Map<String, String> get() {
			Map<String, String> m = new LinkedHashMap<>();
			m.put("Image Text|/imagetext", "Turn a picture into an item tooltip or book page");
			m.put("Image Text|/bookeditor", "Write a book with colored and styled text");
			return m;
		}
	}
}
