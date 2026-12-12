package tabinfo;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;

/** Buttons for the Osmium Utils main menu ("myutils_menu" entrypoint); JDK types only, so no dependency on it. */
public class TabInfoMenu implements Consumer<BiConsumer<Supplier<String>, Runnable>> {
	@Override
	public void accept(BiConsumer<Supplier<String>, Runnable> add) {
		add.accept(() -> "Tab Info|" + (TabInfo.enabled() ? "ON" : "OFF"),
				() -> TabInfo.setEnabled(!TabInfo.enabled()));
		add.accept(() -> "Tab Info|Settings", () -> Minecraft.getInstance().gui.setScreen(new TabInfoScreen()));
	}
}
